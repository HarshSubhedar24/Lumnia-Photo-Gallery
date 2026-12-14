package com.lumina.gallery

import android.net.Uri
import android.provider.MediaStore
import android.content.ContentValues
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Opt-in test: a human must authenticate on the phone. Never part of the unattended suite. */
@RunWith(AndroidJUnit4::class)
class VaultDeviceTest {
    @Test fun authenticatedKeystoreImportSeekDecodeExportAndLock(): Unit = runBlocking {
        val instrumentation=InstrumentationRegistry.getInstrumentation(); val context=instrumentation.targetContext
        check(context.packageName.endsWith(".qa")) { "This manual test is restricted to the isolated QA package" }
        val vault=(context.applicationContext as LuminaApplication).vault
        val scenario=ActivityScenario.launch(MainActivity::class.java)
        val ready=CountDownLatch(1); var authenticationError: String?=null
        val created=mutableListOf<Uri>(); var imported: String?=null
        try {
            scenario.onActivity { activity ->
                activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                activity.authenticate("Lumina QA: verify a generated encrypted test image",{ vault.unlock(); ready.countDown() },{ authenticationError=it; ready.countDown() })
            }
            assertTrue("Authentication was not completed within 90 seconds",ready.await(90,TimeUnit.SECONDS))
            assertNull(authenticationError,authenticationError)
            val bytes=instrumentation.context.assets.open("test-50mp.jpg").use { it.readBytes() }
            val source=MediaOperations.publish(context,false,"Lumina_vault_test_${UUID.randomUUID()}.jpg","image/jpeg") { it.write(bytes) }.also { created+=it }
            val media=MediaRepository(context).external(source).copy(width=8192,height=6144)
            val id=vault.import(media) {}; imported=id
            val privateMedia=vault.list().first { it.key==id }
            assertEquals(media.name,privateMedia.name)
            vault.stream(id).use { assertArrayEquals(bytes,it.readBytes()) }
            context.contentResolver.openFileDescriptor(privateMedia.uri,"r")!!.use { descriptor ->
                assertEquals(bytes.size.toLong(),descriptor.statSize)
                val offset=VaultCodec.CHUNK+17L; val actual=ByteArray(512)
                android.system.Os.pread(descriptor.fileDescriptor,actual,0,actual.size,offset)
                assertArrayEquals(bytes.copyOfRange(offset.toInt(),offset.toInt()+512),actual)
            }
            MediaOperations.decode(context,privateMedia.uri,1080).let { assertEquals(1080,it.width); assertEquals(810,it.height); it.recycle() }
            val destination=context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME,"Lumina_vault_export_test_${UUID.randomUUID()}.jpg")
                put(MediaStore.MediaColumns.MIME_TYPE,"image/jpeg"); put(MediaStore.MediaColumns.RELATIVE_PATH,"Pictures/Lumina"); put(MediaStore.MediaColumns.IS_PENDING,1)
            })!!.also { created+=it }
            vault.export(id,destination)
            context.contentResolver.openInputStream(destination)!!.use { assertArrayEquals(bytes,it.readBytes()) }
            context.contentResolver.openInputStream(source)!!.use { assertArrayEquals(bytes,it.readBytes()) }
            vault.lock()
            assertThrows(Exception::class.java) { vault.open(id) }
            assertThrows(Exception::class.java) { context.contentResolver.openFileDescriptor(privateMedia.uri,"r")?.close() }
        } finally {
            // Only this QA-generated blob is removed; the normal app has separate files and keys.
            vault.unlock(); imported?.let { runCatching { vault.delete(it) } }; vault.lock()
            created.forEach { context.contentResolver.delete(it,null,null) }
            scenario.close()
        }
    }
}
