package com.lumina.gallery

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.security.MessageDigest
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class DeviceMediaTest {
    @Test fun offCenterCropExportsTheSelectedPixels() {
        val source = Bitmap.createBitmap(120, 80, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(source)
        canvas.drawColor(Color.RED)
        canvas.drawRect(72f, 0f, 120f, 80f, Paint().apply { color = Color.BLUE })
        val selected = PhotoCrop(0f, .2f, .3f, .8f).moveBy(.7f, 0f)
        val result = MediaOperations.render(source, PhotoEdit(cropWindow = selected))
        try {
            assertEquals(36, result.width)
            assertEquals(48, result.height)
            assertEquals(Color.BLUE, result.getPixel(0, 0))
            assertEquals(Color.BLUE, result.getPixel(result.width - 1, result.height - 1))
        } finally {
            result.recycle()
            source.recycle()
        }
    }
    private val context=InstrumentationRegistry.getInstrumentation().targetContext
    private val created=mutableListOf<Uri>()
    private fun hash(uri: Uri): ByteArray = context.contentResolver.openInputStream(uri)!!.use { MessageDigest.getInstance("SHA-256").digest(it.readBytes()) }
    private suspend fun photo(): Media {
        val bitmap=Bitmap.createBitmap(800,600,Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply { drawColor(Color.rgb(103,66,198)); drawCircle(400f,280f,120f,Paint().apply { color=Color.rgb(239,134,177) }) }
        val uri=MediaOperations.publish(context,false,"Lumina_test_${UUID.randomUUID()}.jpg","image/jpeg") { bitmap.compress(Bitmap.CompressFormat.JPEG,95,it) }.also { created+=it }
        bitmap.recycle()
        return MediaRepository(context).external(uri).copy(width=800,height=600)
    }
    @After fun cleanUp() { created.forEach { context.contentResolver.delete(it,null,null) } }
    @Test fun recoveredPhotosAndVideosPublishToTheSameFolder() = runBlocking {
        val photo = photo()
        val photoBytes = context.contentResolver.openInputStream(photo.uri)!!.use { it.readBytes() }
        val clip = InstrumentationRegistry.getInstrumentation().context.assets.open("test-video.mp4").use { it.readBytes() }
        for ((mime, bytes) in listOf("image/jpeg" to photoBytes, "video/mp4" to clip)) {
            val extension = if (mime.startsWith("video/")) "mp4" else "jpg"
            val uri = MediaOperations.publishVerifiedOriginal(
                context, mime.startsWith("video/"), "Lumina_recovered_test_${UUID.randomUUID()}.$extension",
                mime, System.currentTimeMillis(), source = { bytes.inputStream() }, progress = {}
            ).also { created += it }
            val columns = arrayOf(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.provider.MediaStore.MediaColumns.IS_PENDING)
            context.contentResolver.query(uri, columns, null, null, null)!!.use {
                assertTrue(it.moveToFirst())
                assertEquals("DCIM/Revovered Media/", it.getString(0))
                assertEquals(0, it.getInt(1))
            }
            context.contentResolver.openInputStream(uri)!!.use { assertArrayEquals(bytes, it.readBytes()) }
        }
    }
    @Test fun identicalFilesAreGroupedAndChangedCopiesAreExcludedOnRecheck() = runBlocking {
        val original = photo()
        val bytes = context.contentResolver.openInputStream(original.uri)!!.use { it.readBytes() }
        suspend fun publishCopy(contents: ByteArray): Media {
            val uri = MediaOperations.publish(context, false, "Lumina_duplicate_test_${UUID.randomUUID()}.jpg", "image/jpeg") {
                it.write(contents)
            }.also { created += it }
            return MediaRepository(context).external(uri)
        }
        val exactCopy = publishCopy(bytes)
        val changedBytes = bytes.copyOf().apply { this[lastIndex] = (this[lastIndex].toInt() xor 1).toByte() }
        val different = publishCopy(changedBytes)
        val finder = DuplicateFinder(context.contentResolver)
        assertEquals(listOf(listOf(original, exactCopy)), finder.scan(listOf(original, exactCopy, different)) { _, _ -> }.groups)
        val plan = listOf(original to listOf(exactCopy, different))
        assertEquals(listOf(exactCopy), finder.verifiedCopies(plan))
        context.contentResolver.openOutputStream(exactCopy.uri, "wt")!!.use { it.write(changedBytes) }
        assertTrue(finder.verifiedCopies(plan).isEmpty())
    }

    @Test fun searchIndexMatchesExistingLibrarySearch() {
        val media = listOf(
            Media("a", Uri.EMPTY, "Portrait of Alice", "image/jpeg", 1, folder = "DCIM/Camera/"),
            Media("b", Uri.EMPTY, "2026 trip", "video/mp4", 2, folder = "Movies/Downloads/"),
            Media("c", Uri.EMPTY, "Screenshot", "image/png", 3, folder = "Pictures/")
        )
        val tags = mapOf("b" to "Summer vacation", "c" to "Receipt")
        val albums = mapOf("a" to "Trip portraits")
        val index = LibrarySearchIndex(media, tags, albums)
        for (query in listOf("trai", "ALICE cam", "trip port", "rec", "of", "MP4 summer", "no match", "   ")) {
            val expected = LibraryFilter.apply(media, query, Kind.ALL, Order.NEWEST, tags, albums).map { it.key }.toSet()
            assertEquals(query, expected, index.matchingKeys(query) ?: media.map { it.key }.toSet())
        }
    }

    @Test fun libraryFiltersCombineDateFolderSizeAndType() {
        val day = java.time.LocalDate.of(2026, 4, 3).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val video = Media("video", Uri.EMPTY, "Clip", "video/mp4", day, size = 160 * MB, folder = "Download/Clips/")
        val items = listOf(video, video.copy(key = "small", size = 10 * MB), video.copy(key = "other", folder = "Movies/"),
            video.copy(key = "photo", mime = "image/jpeg"), video.copy(key = "later", date = day + 86_400_000))
        val found = LibraryFilter.apply(items, "clip", Kind.VIDEO, Order.SIZE, emptyMap(), emptyMap(),
            "2026-04-03", "2026-04-03", "Download", 100 * MB, 200 * MB)
        assertEquals(listOf(video), found)
        assertTrue(CleanupCategory.LARGE_VIDEOS.matches(video, day))
        assertTrue(CleanupCategory.DOWNLOADS.matches(video, day))
        assertFalse(CleanupCategory.OLD_SCREENSHOTS.matches(video, day))
    }

    @Test fun photoExportKeepsSourceAndProducesAnIndependentRotatedCrop() = runBlocking {
        val media=photo(); val original=hash(media.uri)
        val output=MediaOperations.savePhoto(context,media,PhotoEdit(angle=90f,crop=.5f,enhance=true)).also { created+=it }
        assertArrayEquals(original,hash(media.uri)); assertFalse(output==media.uri)
        MediaOperations.decode(context,output,4096).let { assertEquals(300,it.width); assertEquals(400,it.height); it.recycle() }
    }
    @Test fun canceledPublishRemovesItsPartialOutputAndKeepsSource() = runBlocking {
        val media=photo(); val original=hash(media.uri); val name="Lumina_canceled_${UUID.randomUUID()}.jpg"
        var canceled=false
        try { MediaOperations.publish(context,false,name,"image/jpeg") { it.write(byteArrayOf(1,2,3)); throw CancellationException("intentional test cancellation") } }
        catch(e: CancellationException) { canceled=true }
        assertTrue(canceled); assertArrayEquals(original,hash(media.uri))
        val args=android.os.Bundle().apply {
            putInt(android.provider.MediaStore.QUERY_ARG_MATCH_PENDING,android.provider.MediaStore.MATCH_INCLUDE)
            putString(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION,"_display_name=?")
            putStringArray(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS,arrayOf(name))
        }
        context.contentResolver.query(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,arrayOf("_id"),args,null)!!.use { assertEquals(0,it.count) }
    }
    @Test fun albumsFavoritesAndTagsDoNotModifyTheFile() = runBlocking {
        val media=photo(); val original=hash(media.uri); val db=(context.applicationContext as LuminaApplication).database
        val name="Test album ${UUID.randomUUID()}"; db.createAlbum(name); val album=db.albums().first { it.name==name }
        try {
            db.membership(album.id,listOf(media.key),true); db.favorite(listOf(media.key),true); db.tag(media.key,"test, violet")
            db.setAlbumCover(album.id, media.key)
            db.pinAlbum(album.id, true)
            assertEquals(media.key, db.albums().single { it.id == album.id }.coverKey)
            assertTrue(db.albums().single { it.id == album.id }.pinned)
            assertTrue(media.key in db.albums().first { it.id==album.id }.keys); assertTrue(media.key in db.favorites())
            assertEquals("test, violet",db.tags()[media.key]); db.membership(album.id,listOf(media.key),false)
            assertArrayEquals(original,hash(media.uri)); assertTrue(db.albums().first { it.id==album.id }.keys.isEmpty())
            assertNull(db.albums().single { it.id == album.id }.coverKey)
        } finally { db.deleteAlbum(album.id); db.favorite(listOf(media.key),false); db.writableDatabase.delete("tags","media_key=?",arrayOf(media.key)) }
    }
    @Test fun videoTrimProducesPlayableCopyAndPreservesSource() = runBlocking {
        val tests=InstrumentationRegistry.getInstrumentation().context
        val uri=MediaOperations.publish(context,true,"Lumina_video_test_${UUID.randomUUID()}.mp4","video/mp4") { out -> tests.assets.open("test-video.mp4").use { it.copyTo(out) } }.also { created+=it }
        val original=hash(uri)
        val media=MediaRepository(context).external(uri).copy(duration=2000)
        val output=withTimeout(120_000) { MediaOperations.trim(context,media,500,1500) }.also { created+=it }
        assertArrayEquals(original,hash(uri))
        MediaMetadataRetriever().use { it.setDataSource(context,output); val duration=it.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong(); assertTrue(duration in 800..1600) }
    }
    @Test fun lockedVaultRejectsAllDataAccess() {
        val vault=(context.applicationContext as LuminaApplication).vault; vault.lock()
        assertThrows(Exception::class.java) { vault.open("00000000-0000-0000-0000-000000000000") }
    }
    @Test fun fiftyMegapixelImageIsDownsampledAndRotatesWithinExportBudget() = runBlocking {
        val tests=InstrumentationRegistry.getInstrumentation().context
        val uri=MediaOperations.publish(context,false,"Lumina_50mp_test_${UUID.randomUUID()}.jpg","image/jpeg") { out -> tests.assets.open("test-50mp.jpg").use { it.copyTo(out) } }.also { created+=it }
        val original=hash(uri)
        MediaOperations.decode(context,uri,1080).let { assertEquals(1080,it.width); assertEquals(810,it.height); it.recycle() }
        val media=MediaRepository(context).external(uri).copy(width=8192,height=6144)
        val output=MediaOperations.savePhoto(context,media,PhotoEdit(angle=45f,maxEdge=4096)).also { created+=it }
        MediaOperations.decode(context,output,4096).let { assertTrue(it.width<=4096 && it.height<=4096); it.recycle() }
        assertArrayEquals(original,hash(uri))
    }
}
