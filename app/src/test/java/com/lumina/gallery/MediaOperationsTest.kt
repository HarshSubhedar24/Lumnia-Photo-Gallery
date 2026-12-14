package com.lumina.gallery

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class MediaOperationsTest {
    @Test fun duplicateNamesKeepTheExtensionAndSkipCollisions() {
        assertEquals("photo (3).jpg",MediaOperations.uniqueName("photo.jpg",setOf("photo.jpg","photo (1).jpg","photo (2).jpg")))
        assertEquals("README (1)",MediaOperations.uniqueName("README",setOf("README")))
    }
    @Test fun verifiedCopyMatchesSourceWithoutChangingIt() = runBlocking {
        val source=ByteArray(500_000) { (it%251).toByte() }; val original=source.copyOf(); val target=ByteArrayOutputStream()
        val count=MediaOperations.copyVerified({ ByteArrayInputStream(source) },{ target },{ ByteArrayInputStream(target.toByteArray()) })
        assertEquals(source.size.toLong(),count); assertArrayEquals(source,target.toByteArray()); assertArrayEquals(original,source)
    }
    @Test fun corruptedDestinationFailsVerificationAndKeepsSource() = runBlocking {
        val source="original bytes".toByteArray(); val original=source.copyOf(); var failed=false
        try { MediaOperations.copyVerified({ ByteArrayInputStream(source) },{ ByteArrayOutputStream() },{ ByteArrayInputStream("corrupted".toByteArray()) }) }
        catch(e: IllegalStateException) { failed=true }
        assertTrue(failed); assertArrayEquals(original,source)
    }
    @Test fun cancelDuringCopyLeavesSourceUnchanged() = runBlocking {
        val source=ByteArray(500_000) { 7 }; val original=source.copyOf(); val output=ByteArrayOutputStream()
        val job=launch { MediaOperations.copyVerified({ ByteArrayInputStream(source) },{ output },{ ByteArrayInputStream(output.toByteArray()) }) { throw CancellationException("test cancel") } }
        job.join(); assertTrue(job.isCancelled); assertArrayEquals(original,source); assertTrue(output.size()<source.size)
    }
}
