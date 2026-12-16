package com.lumina.gallery

import android.net.Uri
import android.provider.MediaStore
import android.content.ContentValues
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/** Opt-in test: a human must authenticate on the phone. Never part of the unattended suite. */
@RunWith(AndroidJUnit4::class)
class VaultDeviceTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun authenticatedVaultMoveCanUndoTrashWithoutRemovingEncryptedCopy(): Unit = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        check(context.packageName.endsWith(".qa"))
        val vault = (context.applicationContext as LuminaApplication).vault
        val publicLibrary = MediaRepository(context)
        val name = "Lumina_vault_undo_${UUID.randomUUID()}.jpg"
        val source = MediaOperations.publish(context, false, name, "image/jpeg") { output ->
            val sample = android.graphics.Bitmap.createBitmap(128, 128, android.graphics.Bitmap.Config.ARGB_8888)
            try {
                sample.eraseColor(android.graphics.Color.MAGENTA)
                check(sample.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, output))
            } finally {
                sample.recycle()
            }
        }
        var imported: String? = null
        try {
            ui.activityRule.scenario.onActivity { it.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            instrumentation.uiAutomation.grantRuntimePermission(context.packageName, android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
            ui.activityRule.scenario.recreate()
            ui.waitUntil(15_000) { ui.onAllNodesWithContentDescription(name).fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithContentDescription(name).performTouchInput { longClick() }
            ui.onNodeWithContentDescription("Selected media actions").performClick()
            ui.onNodeWithText("Add to vault").performClick()
            ui.onNodeWithText("Continue").performClick()
            ui.waitUntil(90_000) {
                ui.onAllNodesWithText("Encrypted copies were verified.", substring = true).fetchSemanticsNodes().isNotEmpty()
            }
            imported = vault.list().single { it.name == name }.key
            val encryptedFile = context.filesDir.resolve("vault/$imported.blob")
            val encryptedBytes = encryptedFile.readBytes()
            ui.onNodeWithText("Continue").performClick()
            allowSystemMediaChange()
            ui.waitUntil(10_000) { ui.onAllNodesWithText("Undo").fetchSemanticsNodes().isNotEmpty() }
            assertTrue(publicLibrary.load(trashed = true).any { it.name == name })
            ui.onNodeWithText("Undo").performClick()
            allowSystemMediaChange()
            ui.waitUntil(15_000) { runBlocking { publicLibrary.load().any { it.name == name } } }
            assertArrayEquals(encryptedBytes, encryptedFile.readBytes())
        } finally {
            context.contentResolver.delete(source, null, null)
            imported?.let { id ->
                vault.unlock()
                try { vault.delete(id) } finally { vault.lock() }
            }
        }
    }

    private fun allowSystemMediaChange() {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        fun allowButton() = automation.rootInActiveWindow?.findAccessibilityNodeInfosByText("Allow")
            ?.firstOrNull { it.text?.toString()?.equals("Allow", ignoreCase = true) == true && it.isClickable }
        ui.waitUntil(10_000) { allowButton() != null }
        assertTrue(allowButton()!!.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK))
    }

    @Test fun authenticatedKeystoreImportSeekDecodeExportAndLock(): Unit = runBlocking {
        val instrumentation=InstrumentationRegistry.getInstrumentation(); val context=instrumentation.targetContext
        check(context.packageName.endsWith(".qa")) { "This manual test is restricted to the isolated QA package" }
        val vault=(context.applicationContext as LuminaApplication).vault
        val created=mutableListOf<Uri>(); val imported=mutableListOf<String>()
        try {
            ui.activityRule.scenario.onActivity { activity ->
                activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            ui.onNode(hasText("More") and hasClickAction()).performClick()
            ui.onNode(hasText("Photos") and hasClickAction()).performTouchInput { longClick() }
            ui.waitUntil(90_000) {
                ui.onAllNodesWithContentDescription("Lock vault").fetchSemanticsNodes().isNotEmpty()
            }
            val bytes=instrumentation.context.assets.open("test-50mp.jpg").use { it.readBytes() }
            val source=MediaOperations.publish(context,false,"Lumina_vault_test_${UUID.randomUUID()}.jpg","image/jpeg") { it.write(bytes) }.also { created+=it }
            val media=MediaRepository(context).external(source).copy(width=8192,height=6144)
            val id=vault.import(media) {}.also { imported += it }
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
            val recovered = vault.recoverToGallery(id).also { created += it }
            context.contentResolver.openInputStream(recovered)!!.use { assertArrayEquals(bytes, it.readBytes()) }
            val columns = arrayOf(MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.IS_PENDING)
            context.contentResolver.query(recovered, columns, null, null, null)!!.use {
                assertTrue(it.moveToFirst())
                assertEquals("DCIM/Revovered Media/", it.getString(0))
                assertEquals(0, it.getInt(1))
            }
            assertEquals(privateMedia.key, vault.list().single { it.key == id }.key)
            context.contentResolver.openInputStream(source)!!.use { assertArrayEquals(bytes,it.readBytes()) }
            val clip = instrumentation.context.assets.open("test-video.mp4").use { it.readBytes() }
            val videoSource = MediaOperations.publish(context, true, "Lumina_vault_video_${UUID.randomUUID()}.mp4", "video/mp4") {
                it.write(clip)
            }.also { created += it }
            val videoId = vault.import(MediaRepository(context).external(videoSource)) {}.also { imported += it }
            val videoRecovered = vault.recoverToGallery(videoId).also { created += it }
            context.contentResolver.openInputStream(videoRecovered)!!.use { assertArrayEquals(clip, it.readBytes()) }
            context.contentResolver.query(videoRecovered, columns, null, null, null)!!.use {
                assertTrue(it.moveToFirst())
                assertEquals("DCIM/Revovered Media/", it.getString(0))
                assertEquals(0, it.getInt(1))
            }
            ui.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            ui.onNode(hasText("More") and isSelected()).assertExists()
            assertThrows(Exception::class.java) { vault.open(id) }
            assertThrows(Exception::class.java) { context.contentResolver.openFileDescriptor(privateMedia.uri,"r")?.close() }
        } finally {
            // Only this QA-generated blob is removed; the normal app has separate files and keys.
            vault.unlock(); imported.forEach { runCatching { vault.delete(it) } }; vault.lock()
            created.forEach { context.contentResolver.delete(it,null,null) }
        }
    }
}
