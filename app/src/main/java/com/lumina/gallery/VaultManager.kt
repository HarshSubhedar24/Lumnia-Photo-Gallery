package com.lumina.gallery

import android.app.KeyguardManager
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.*
import java.security.KeyStore
import java.security.MessageDigest
import java.util.UUID
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

data class VaultHandle(val file: RandomAccessFile,val key: SecretKey,val id: String,val headerEnd: Long,val size: Long,val metadata: JSONObject)

class VaultManager(private val context: Context) {
    private val directory=context.filesDir.resolve("vault").apply { mkdirs() }
    @Volatile private var authenticatedAt=0L
    val unlocked: Boolean get() = authenticatedAt>0 && SystemClock.elapsedRealtime()-authenticatedAt<60_000
    fun unlock() { authenticatedAt=SystemClock.elapsedRealtime() }
    fun lock() { authenticatedAt=0 }
    private fun requireUnlock() { check(unlocked) { "Vault locked. Authenticate again." } }
    private fun key(): SecretKey {
        val store=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey("lumina-vault-v2",null) as? SecretKey)?.let { return it }
        check((context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).isDeviceSecure) { "Set a screen lock in Android Settings first" }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder("lumina-vault-v2",KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setUserAuthenticationRequired(true).setUserAuthenticationParameters(300,KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL)
                .setRandomizedEncryptionRequired(true).build())
        }.generateKey()
    }
    private fun file(id: String): File { require(Regex("[0-9a-f-]{36}").matches(id)); return directory.resolve("$id.blob") }
    private fun openFile(blob: File,id: String): VaultHandle {
        requireUnlock(); val key=key(); val raw=RandomAccessFile(blob,"r")
        try {
            check(raw.readInt()==VaultCodec.MAGIC) { "Unknown vault format" }
            val meta=JSONObject(String(VaultCodec.readFrame(raw,key,id,0,65536),Charsets.UTF_8))
            val end=raw.filePointer; val size=meta.getLong("size")
            require(size>=0); VaultCodec.checkFooter(raw,key,id,end,size)
            return VaultHandle(raw,key,id,end,size,meta)
        } catch(e: Exception) { raw.close(); throw e }
    }
    fun open(id: String): VaultHandle = openFile(file(id),id)
    fun stream(id: String): InputStream {
        val handle=open(id)
        return VaultCodec.input(handle.file,handle.key,id,handle.headerEnd,handle.size)
    }
    suspend fun list(): List<Media> = withContext(Dispatchers.IO) {
        requireUnlock()
        directory.listFiles().orEmpty().filter { it.extension=="blob" }.map { blob ->
            val handle=openFile(blob,blob.nameWithoutExtension)
            handle.file.use {
                val json=handle.metadata
                Media(blob.nameWithoutExtension,Uri.parse("content://${context.packageName}.vault/${blob.nameWithoutExtension}"),json.getString("name"),json.getString("mime"),
                    json.getLong("date"),handle.size,json.optInt("width"),json.optInt("height"),json.optLong("duration"),vault=true)
            }
        }.sortedByDescending { it.date }
    }
    suspend fun import(media: Media,progress: (Long)->Unit): String = withContext(Dispatchers.IO) {
        requireUnlock(); val key=key(); val id=UUID.randomUUID().toString()
        val records=directory.resolve("$id.records.pending"); val pending=directory.resolve("$id.pending")
        try {
            var size=0L; var index=1L; val digest=MessageDigest.getInstance("SHA-256")
            DataOutputStream(BufferedOutputStream(records.outputStream())).use { output ->
                context.contentResolver.openInputStream(media.uri)!!.use { source ->
                    val input=BufferedInputStream(source); val buffer=ByteArray(VaultCodec.CHUNK)
                    while(true) {
                        currentCoroutineContext().ensureActive(); requireUnlock()
                        var read=0
                        while(read<buffer.size) { val n=input.read(buffer,read,buffer.size-read); if(n<0) break; read+=n }
                        if(read==0) break
                        digest.update(buffer,0,read); size+=read
                        VaultCodec.writeFrame(output,key,id,index++,buffer.copyOf(read)); progress(size)
                    }
                    buffer.fill(0)
                }
                VaultCodec.writeFrame(output,key,id,index,VaultCodec.footer(size,digest.digest()))
            }
            val meta=JSONObject().put("name",media.name).put("mime",media.mime).put("date",media.date).put("size",size)
                .put("width",media.width).put("height",media.height).put("duration",media.duration).toString().toByteArray(Charsets.UTF_8)
            FileOutputStream(pending).use { fileOutput ->
                val output=DataOutputStream(BufferedOutputStream(fileOutput))
                output.writeInt(VaultCodec.MAGIC); VaultCodec.writeFrame(output,key,id,0,meta)
                records.inputStream().use { it.copyTo(output) }; output.flush(); fileOutput.fd.sync()
            }
            val handle=openFile(pending,id)
            VaultCodec.input(handle.file,key,id,handle.headerEnd,size).use { input ->
                val buffer=ByteArray(128*1024); while(input.read(buffer)>=0) { currentCoroutineContext().ensureActive(); requireUnlock() }; buffer.fill(0)
            }
            check(pending.renameTo(file(id))) { "Vault commit failed" }
            id
        } finally { records.delete(); pending.delete() }
    }
    suspend fun export(id: String,destination: Uri) = withContext(Dispatchers.IO) {
        requireUnlock()
        MediaOperations.copyVerified(
            { stream(id) },
            { context.contentResolver.openOutputStream(destination, "wt") ?: error("Unable to write selected file") },
            { context.contentResolver.openInputStream(destination) ?: error("Unable to verify selected file") },
            { requireUnlock() }
        )
    }

    internal suspend fun recoverToGallery(id: String, progress: (Long) -> Unit = {}): Uri = withContext(Dispatchers.IO) {
        val handle = open(id)
        val metadata = handle.file.use { handle.metadata }
        val name = metadata.getString("name")
        val storedMime = metadata.getString("mime")
        val mime = if (storedMime.startsWith("image/") || storedMime.startsWith("video/")) storedMime else {
            val extension = name.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT)
            android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension).orEmpty()
        }
        require(mime.startsWith("image/") || mime.startsWith("video/")) { "Choose Export private file for this format." }
        MediaOperations.publishVerifiedOriginal(context, mime.startsWith("video/"), name, mime,
            metadata.getLong("date"), { stream(id) }) { bytes ->
            requireUnlock()
            progress(bytes)
        }
    }
    suspend fun delete(id: String) = withContext(Dispatchers.IO) { requireUnlock(); check(file(id).delete()) { "Private file could not be deleted" } }
}
