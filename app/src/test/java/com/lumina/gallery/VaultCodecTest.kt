package com.lumina.gallery

import org.junit.Assert.*
import org.junit.Test
import java.io.*
import java.nio.file.Files
import java.security.MessageDigest
import javax.crypto.KeyGenerator

class VaultCodecTest {
    private val key=KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val id="test-blob-id"
    private val bytes=ByteArray(VaultCodec.CHUNK*2+731) { (it*31%251).toByte() }
    private fun blob(data: ByteArray=bytes): Pair<File,Long> {
        val file=Files.createTempFile("lumina-test", ".blob").toFile(); file.deleteOnExit()
        var header=0L
        DataOutputStream(file.outputStream()).use { out ->
            out.writeInt(VaultCodec.MAGIC); VaultCodec.writeFrame(out,key,id,0,"metadata".toByteArray()); header=out.size().toLong()
            var offset=0; var index=1L
            while(offset<data.size) { val end=minOf(offset+VaultCodec.CHUNK,data.size); VaultCodec.writeFrame(out,key,id,index++,data.copyOfRange(offset,end)); offset=end }
            VaultCodec.writeFrame(out,key,id,index,VaultCodec.footer(data.size.toLong(),MessageDigest.getInstance("SHA-256").digest(data)))
        }
        return file to header
    }
    @Test fun roundTripAcrossMultipleChunks() {
        val (file,header)=blob()
        try { VaultCodec.input(RandomAccessFile(file,"r"),key,id,header,bytes.size.toLong()).use { assertArrayEquals(bytes,it.readBytes()) } } finally { file.delete() }
    }
    @Test fun emptyFileAuthenticates() {
        val (file,header)=blob(byteArrayOf())
        try { VaultCodec.input(RandomAccessFile(file,"r"),key,id,header,0).use { assertEquals(-1,it.read()) } } finally { file.delete() }
    }
    @Test fun randomAccessReadsTheRequestedChunk() {
        val (file,header)=blob()
        try { RandomAccessFile(file,"r").use { raw ->
            VaultCodec.checkFooter(raw,key,id,header,bytes.size.toLong())
            assertArrayEquals(bytes.copyOfRange(VaultCodec.CHUNK,VaultCodec.CHUNK*2),VaultCodec.readChunk(raw,key,id,header,bytes.size.toLong(),1))
            assertArrayEquals(bytes.copyOfRange(VaultCodec.CHUNK*2,bytes.size),VaultCodec.readChunk(raw,key,id,header,bytes.size.toLong(),2))
        } } finally { file.delete() }
    }
    @Test fun alteredCiphertextIsRejected() {
        val (file,header)=blob()
        try {
            RandomAccessFile(file,"rw").use { it.seek(header+32); val v=it.read(); it.seek(header+32); it.write(v xor 1) }
            assertThrows(Exception::class.java) { VaultCodec.input(RandomAccessFile(file,"r"),key,id,header,bytes.size.toLong()).use { it.readBytes() } }
        } finally { file.delete() }
    }
    @Test fun truncatedFileIsRejectedBeforeViewing() {
        val (file,header)=blob()
        try {
            RandomAccessFile(file,"rw").use { it.setLength(it.length()-8) }
            assertThrows(Exception::class.java) { RandomAccessFile(file,"r").use { VaultCodec.checkFooter(it,key,id,header,bytes.size.toLong()) } }
        } finally { file.delete() }
    }
    @Test fun recordsCannotBeTransplantedToAnotherBlob() {
        val (file,header)=blob()
        try { assertThrows(Exception::class.java) { RandomAccessFile(file,"r").use { VaultCodec.readChunk(it,key,"different-id",header,bytes.size.toLong(),0) } } } finally { file.delete() }
    }
    @Test fun recordOrderIsAuthenticated() {
        val output=ByteArrayOutputStream()
        DataOutputStream(output).use { VaultCodec.writeFrame(it,key,id,1,"secret".toByteArray()) }
        assertThrows(Exception::class.java) { DataInputStream(ByteArrayInputStream(output.toByteArray())).use { VaultCodec.readFrame(it,key,id,2,100) } }
    }
    @Test fun noncesAreFreshForRepeatedPlaintext() {
        fun frame(): ByteArray { val bytes=ByteArrayOutputStream(); DataOutputStream(bytes).use { VaultCodec.writeFrame(it,key,id,1,"same".toByteArray()) }; return bytes.toByteArray() }
        assertFalse(frame().copyOfRange(4,16).contentEquals(frame().copyOfRange(4,16)))
    }
}
