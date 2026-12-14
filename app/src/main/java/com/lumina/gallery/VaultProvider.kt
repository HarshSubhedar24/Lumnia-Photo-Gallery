package com.lumina.gallery

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.system.ErrnoException
import android.system.OsConstants
import java.io.FileNotFoundException

/** Seekable decrypted chunks live only in memory; no URI grants to other applications. */
class VaultProvider : ContentProvider() {
    override fun onCreate() = true
    override fun getType(uri: Uri): String? {
        val vault=(context!!.applicationContext as LuminaApplication).vault
        return runCatching { val h=vault.open(uri.lastPathSegment!!); h.file.use { h.metadata.getString("mime") } }.getOrNull()
    }
    override fun openFile(uri: Uri,mode: String): ParcelFileDescriptor {
        if(mode!="r") throw FileNotFoundException("Read only")
        val vault=(context!!.applicationContext as LuminaApplication).vault
        if(!vault.unlocked) throw FileNotFoundException("Locked")
        val handle=vault.open(uri.lastPathSegment ?: throw FileNotFoundException())
        val worker=HandlerThread("vault-reader").apply { start() }
        try {
            return (context!!.getSystemService(android.content.Context.STORAGE_SERVICE) as StorageManager)
                .openProxyFileDescriptor(ParcelFileDescriptor.MODE_READ_ONLY,object: ProxyFileDescriptorCallback() {
                    private var cachedIndex=-1L; private var cached=ByteArray(0)
                    override fun onGetSize(): Long = handle.size
                    override fun onRead(offset: Long,size: Int,data: ByteArray): Int {
                        if(!vault.unlocked) throw ErrnoException("locked",OsConstants.EACCES)
                        try {
                            if(offset>=handle.size) return 0
                            var position=offset; var written=0
                            while(written<size && position<handle.size) {
                                val index=position/VaultCodec.CHUNK
                                if(index!=cachedIndex) {
                                    cached.fill(0); cached=VaultCodec.readChunk(handle.file,handle.key,handle.id,handle.headerEnd,handle.size,index); cachedIndex=index
                                }
                                val start=(position%VaultCodec.CHUNK).toInt(); val count=minOf(size-written,cached.size-start)
                                cached.copyInto(data,written,start,start+count); written+=count; position+=count
                            }
                            return written
                        } catch(e: Exception) { throw ErrnoException("vault read",OsConstants.EIO,e) }
                    }
                    override fun onRelease() { cached.fill(0); handle.file.close(); worker.quitSafely() }
                },Handler(worker.looper))
        } catch(e: Exception) { handle.file.close(); worker.quitSafely(); throw e }
    }
    override fun query(uri: Uri,projection: Array<out String>?,selection: String?,selectionArgs: Array<out String>?,sortOrder: String?): Cursor? = null
    override fun insert(uri: Uri,values: ContentValues?): Uri? = null
    override fun delete(uri: Uri,selection: String?,selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri,values: ContentValues?,selection: String?,selectionArgs: Array<out String>?) = 0
}
