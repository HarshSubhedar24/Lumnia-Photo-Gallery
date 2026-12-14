package com.lumina.gallery

import java.io.*
import java.nio.ByteBuffer
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Versioned, independently authenticated 256 KiB records; AAD binds blob identity and record order. */
object VaultCodec {
    const val CHUNK=256*1024
    const val MAGIC=0x4C554D32
    private const val OVERHEAD=4+12+16
    fun writeFrame(out: DataOutputStream,key: SecretKey,id: String,index: Long,bytes: ByteArray) {
        val cipher=Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE,key); updateAAD(aad(id,index)) }
        val encoded=cipher.doFinal(bytes)
        out.writeInt(encoded.size); out.write(cipher.iv); out.write(encoded)
    }
    fun readFrame(input: DataInput,key: SecretKey,id: String,index: Long,max: Int): ByteArray {
        val length=input.readInt(); require(length in 16..max+16) { "Invalid encrypted record length" }
        val iv=ByteArray(12); input.readFully(iv)
        val encoded=ByteArray(length); input.readFully(encoded)
        return Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.DECRYPT_MODE,key,GCMParameterSpec(128,iv)); updateAAD(aad(id,index)); doFinal(encoded) }
    }
    fun chunks(size: Long): Long { require(size>=0); return (size+CHUNK-1)/CHUNK }
    fun offset(headerEnd: Long,index: Long): Long = headerEnd+index*(CHUNK.toLong()+OVERHEAD)
    fun footerOffset(headerEnd: Long,size: Long): Long = headerEnd+size+chunks(size)*OVERHEAD
    fun footer(size: Long,digest: ByteArray): ByteArray = ByteBuffer.allocate(40).putLong(size).put(digest).array()
    fun checkFooter(file: RandomAccessFile,key: SecretKey,id: String,headerEnd: Long,size: Long): ByteArray {
        file.seek(footerOffset(headerEnd,size))
        val footer=readFrame(file,key,id,chunks(size)+1,40)
        require(footer.size==40 && ByteBuffer.wrap(footer).long==size && file.filePointer==file.length()) { "Incomplete vault file" }
        return footer.copyOfRange(8,40)
    }
    fun readChunk(file: RandomAccessFile,key: SecretKey,id: String,headerEnd: Long,size: Long,index: Long): ByteArray {
        require(index>=0 && index<chunks(size))
        file.seek(offset(headerEnd,index))
        return readFrame(file,key,id,index+1,CHUNK).also { require(it.size==minOf(CHUNK.toLong(),size-index*CHUNK).toInt()) { "Incomplete vault record" } }
    }
    fun input(file: RandomAccessFile,key: SecretKey,id: String,headerEnd: Long,size: Long): InputStream = object: InputStream() {
        private var position=0L; private var cachedIndex=-1L; private var cached=ByteArray(0)
        private val digest=MessageDigest.getInstance("SHA-256"); private var verified=false
        override fun read(): Int { val one=ByteArray(1); return if(read(one,0,1)<0) -1 else one[0].toInt() and 255 }
        override fun read(bytes: ByteArray,off: Int,len: Int): Int {
            if(len==0) return 0
            if(position==size) {
                if(!verified) { check(MessageDigest.isEqual(digest.digest(),checkFooter(file,key,id,headerEnd,size))) { "Vault digest mismatch" }; verified=true }
                return -1
            }
            val index=position/CHUNK
            if(index!=cachedIndex) { cached.fill(0); cached=readChunk(file,key,id,headerEnd,size,index); cachedIndex=index }
            val start=(position%CHUNK).toInt(); val count=minOf(len,cached.size-start)
            cached.copyInto(bytes,off,start,start+count); digest.update(bytes,off,count); position+=count
            return count
        }
        override fun close() { cached.fill(0); file.close() }
    }
    private fun aad(id: String,index: Long) = "Lumina-v2:$id:$index".toByteArray(Charsets.UTF_8)
}
