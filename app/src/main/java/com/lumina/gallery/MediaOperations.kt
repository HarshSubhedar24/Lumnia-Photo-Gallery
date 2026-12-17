package com.lumina.gallery

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal const val RECOVERED_MEDIA_FOLDER = "Revovered Media"
internal const val RECOVERED_MEDIA_PATH = "DCIM/$RECOVERED_MEDIA_FOLDER/"

data class PhotoEdit(
    val angle: Float = 0f,
    val crop: Float = 1f,
    val enhance: Boolean = false,
    val quality: Int = 92,
    val maxEdge: Int = 4096,
    val adjustments: Map<PhotoAdjustment, Float> = emptyMap(),
    val filter: PhotoFilter = PhotoFilter.Original,
    val strokes: List<PhotoStroke> = emptyList(),
    val cropWindow: PhotoCrop = PhotoCrop()
)

object MediaOperations {
    private const val externalStorageDocuments = "com.android.externalstorage.documents"

    internal fun albumFolderDocument(folderKey: String): Uri {
        val volume = folderKey.substringBefore(':')
        val root = if (volume == MediaStore.VOLUME_EXTERNAL_PRIMARY) "primary" else volume
        return DocumentsContract.buildDocumentUri(externalStorageDocuments, "$root:${folderKey.substringAfter(':').trimEnd('/')}")
    }

    internal fun validAlbumFolderName(name: String): Boolean =
        name.isNotBlank() && !name.startsWith('.') && name.none { it.isISOControl() || it in "/\\:*?\"<>|" }

    internal suspend fun renameAlbumFolder(context: Context, tree: Uri, folderKey: String, name: String): String =
        withContext(Dispatchers.IO) {
            require(validAlbumFolderName(name)) { "Enter a valid folder name." }
            val expected = DocumentsContract.getDocumentId(albumFolderDocument(folderKey))
            require(tree.authority == externalStorageDocuments && DocumentsContract.isTreeUri(tree)) {
                "Select the album’s folder on this device."
            }
            val picked = DocumentsContract.getTreeDocumentId(tree)
            require(expected.substringBefore(':').equals(picked.substringBefore(':'), ignoreCase = true) &&
                expected.substringAfter(':') == picked.substringAfter(':').trimEnd('/')) {
                "Select the original album folder to rename it."
            }
            val resolver = context.contentResolver
            val document = DocumentsContract.buildDocumentUriUsingTree(tree, picked)
            val supported = resolver.query(document, arrayOf(DocumentsContract.Document.COLUMN_FLAGS), null, null, null)
                ?.use { it.moveToFirst() && it.getLong(0) and DocumentsContract.Document.FLAG_SUPPORTS_RENAME.toLong() != 0L } == true
            check(supported) { "Android does not allow this folder to be renamed." }
            val renamed = DocumentsContract.renameDocument(resolver, document, name)
                ?: error("Android could not rename this folder. Try a different name.")
            DocumentsContract.getDocumentId(renamed).substringAfter(':').trimEnd('/').substringAfterLast('/')
        }

    suspend fun copyVerified(input: () -> InputStream, output: () -> OutputStream, verify: () -> InputStream,
                             progress: (Long) -> Unit = {}): Long = withContext(Dispatchers.IO) {
        val digest=MessageDigest.getInstance("SHA-256"); var count=0L
        input().use { source -> output().use { target ->
            val buffer=ByteArray(128*1024)
            while(true) { currentCoroutineContext().ensureActive(); val n=source.read(buffer); if(n<0) break
                target.write(buffer,0,n); digest.update(buffer,0,n); count+=n; progress(count)
            }
            target.flush()
        } }
        val actual=MessageDigest.getInstance("SHA-256")
        verify().use { source -> val buffer=ByteArray(128*1024); while(true) { currentCoroutineContext().ensureActive(); val n=source.read(buffer); if(n<0) break; actual.update(buffer,0,n) } }
        check(MessageDigest.isEqual(digest.digest(), actual.digest())) { "Copy verification failed; source kept" }
        count
    }
    suspend fun copyToTree(context: Context, media: Media, tree: Uri, skipExisting: Boolean, progress: (Long)->Unit): Uri? = withContext(Dispatchers.IO) {
        val r=context.contentResolver
        val parent=DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val children=DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val names=buildSet { r.query(children,arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),null,null,null)?.use { while(it.moveToNext()) add(it.getString(0)) } }
        if(skipExisting && media.name in names) return@withContext null
        val name=uniqueName(media.name,names)
        val target=DocumentsContract.createDocument(r,parent,media.mime,name) ?: error("Folder did not accept the file")
        try {
            copyVerified({ r.openInputStream(media.uri) ?: error("Source unavailable") },
                { r.openOutputStream(target,"w") ?: error("Destination unavailable") },
                { r.openInputStream(target) ?: error("Cannot verify destination") },progress)
            target
        } catch(e: Exception) { runCatching { DocumentsContract.deleteDocument(r,target) }; throw e }
    }
    fun uniqueName(name: String, existing: Set<String>): String {
        if(name !in existing) return name
        val dot=name.lastIndexOf('.'); val base=if(dot>0) name.take(dot) else name; val ext=if(dot>0) name.substring(dot) else ""
        var i=1; while("$base ($i)$ext" in existing) i++
        return "$base ($i)$ext"
    }
    suspend fun decode(context: Context, uri: Uri, edge: Int): Bitmap = withContext(Dispatchers.IO) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver,uri)) { decoder,info,_ ->
            decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
            val scale=(edge.toFloat()/maxOf(info.size.width,info.size.height)).coerceAtMost(1f)
            decoder.setTargetSize((info.size.width*scale).toInt().coerceAtLeast(1),(info.size.height*scale).toInt().coerceAtLeast(1))
        }
    }
    fun render(bitmap: Bitmap, edit: PhotoEdit): Bitmap {
        val w=(bitmap.width*edit.crop).toInt().coerceAtLeast(1); val h=(bitmap.height*edit.crop).toInt().coerceAtLeast(1)
        val radians=Math.toRadians(edit.angle.toDouble())
        val rawW=kotlin.math.abs(w*kotlin.math.cos(radians))+kotlin.math.abs(h*kotlin.math.sin(radians))
        val rawH=kotlin.math.abs(h*kotlin.math.cos(radians))+kotlin.math.abs(w*kotlin.math.sin(radians))
        val frame = edit.cropWindow
        val width = rawW * frame.width
        val height = rawH * frame.height
        val scale = minOf(1.0, edit.maxEdge / maxOf(width, height)).toFloat()
        val output = Bitmap.createBitmap(kotlin.math.round(width * scale).toInt().coerceAtLeast(1),
            kotlin.math.round(height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        paint.colorFilter = edit.colorFilter()
        Canvas(output).apply {
            drawColor(android.graphics.Color.BLACK)
            translate(
                output.width / 2f + (rawW * (.5f - (frame.left + frame.right) / 2f) * scale).toFloat(),
                output.height / 2f + (rawH * (.5f - (frame.top + frame.bottom) / 2f) * scale).toFloat()
            )
            scale(scale,scale); rotate(edit.angle)
            val left=(bitmap.width-w)/2; val top=(bitmap.height-h)/2
            drawBitmap(bitmap,android.graphics.Rect(left,top,left+w,top+h),android.graphics.RectF(-w/2f,-h/2f,w/2f,h/2f),paint)
        }
        edit.applyToneAndMarkup(output)
        return output
    }
    suspend fun savePhoto(context: Context, media: Media, edit: PhotoEdit): Uri = withContext(Dispatchers.IO) {
        val source=decode(context,media.uri,edit.maxEdge)
        val output=render(source,edit)
        try { publish(context,false,"Lumina_${System.currentTimeMillis()}.jpg","image/jpeg") { target ->
            check(output.compress(Bitmap.CompressFormat.JPEG,edit.quality,target)) { "Image encoding failed" }
        }.also { (context.applicationContext as LuminaApplication).database.edit(media.key,it.toString(),"photo export") } }
        finally { output.recycle(); source.recycle() }
    }
    suspend fun publish(context: Context, video: Boolean, name: String, mime: String, write: suspend (OutputStream)->Unit): Uri =
        publishPending(context, video, name, mime) { uri ->
            val resolver = context.contentResolver
            resolver.openOutputStream(uri,"w")!!.use { write(it); it.flush() }
            currentCoroutineContext().ensureActive()
            resolver.openFileDescriptor(uri,"r")!!.use { check(it.statSize>0) { "Export was empty" } }
            if(video) {
                android.media.MediaMetadataRetriever().use { metadata ->
                    metadata.setDataSource(context,uri)
                    check((metadata.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0)>0) { "Exported video could not be verified" }
                }
            } else if(mime=="image/jpeg") {
                val bounds=android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds=true }
                resolver.openInputStream(uri)!!.use { android.graphics.BitmapFactory.decodeStream(it,null,bounds) }
                check(bounds.outWidth>0 && bounds.outHeight>0) { "Exported image could not be verified" }
            }
        }

    internal suspend fun publishVerifiedOriginal(
        context: Context, video: Boolean, name: String, mime: String, dateTaken: Long,
        source: () -> InputStream, progress: (Long) -> Unit
    ): Uri = publishPending(context, video, name, mime, dateTaken, relativePath = RECOVERED_MEDIA_PATH) { uri ->
        val resolver = context.contentResolver
        val count = copyVerified(source,
            { resolver.openOutputStream(uri, "wt") ?: error("Unable to write recovered file") },
            { resolver.openInputStream(uri) ?: error("Unable to verify recovered file") }, progress)
        check(count > 0) { "Recovered file was empty" }
        progress(count)
    }

    private suspend fun publishPending(
        context: Context, video: Boolean, name: String, mime: String, dateTaken: Long? = null,
        relativePath: String = if (video) "Movies/Lumina" else "Pictures/Lumina",
        writeAndVerify: suspend (Uri) -> Unit
    ): Uri = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val collection = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val uri = resolver.insert(collection, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
            dateTaken?.takeIf { it > 0 }?.let { put(MediaStore.MediaColumns.DATE_TAKEN, it) }
        }) ?: error("Unable to create export; check storage")
        try {
            writeAndVerify(uri)
            currentCoroutineContext().ensureActive()
            check(resolver.update(uri,ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING,0) },null,null)==1)
            uri
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
    }
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    suspend fun trim(context: Context, media: Media, start: Long, end: Long, progress: (Int)->Unit = {}): Uri {
        require(start>=0 && end>start && end<=media.duration) { "Choose a valid trim range" }
        val temp=context.cacheDir.resolve("exports").apply { mkdirs() }.resolve("${UUID.randomUUID()}.mp4")
        try {
            withContext(Dispatchers.Main) { suspendCancellableCoroutine<Unit> { continuation ->
                val handler=android.os.Handler(android.os.Looper.getMainLooper())
                var ticker: Runnable? = null
                val transformer=Transformer.Builder(context).setVideoMimeType(MimeTypes.VIDEO_H264).setAudioMimeType(MimeTypes.AUDIO_AAC)
                    .addListener(object: Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) { ticker?.let(handler::removeCallbacks); if(continuation.isActive) continuation.resume(Unit) }
                        override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) { ticker?.let(handler::removeCallbacks); if(continuation.isActive) continuation.resumeWithException(exportException) }
                    }).build()
                val item=MediaItem.Builder().setUri(media.uri).setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setStartPositionMs(start).setEndPositionMs(end).build()).build()
                try {
                    transformer.start(EditedMediaItem.Builder(item).build(),temp.absolutePath)
                    ticker=object: Runnable { override fun run() {
                        if(!continuation.isActive) return
                        val holder=androidx.media3.transformer.ProgressHolder()
                        if(transformer.getProgress(holder)==Transformer.PROGRESS_STATE_AVAILABLE) progress(holder.progress)
                        handler.postDelayed(this,300)
                    } }; handler.post(ticker!!)
                } catch(e: Exception) { if(continuation.isActive) continuation.resumeWithException(e) }
                continuation.invokeOnCancellation { handler.post { ticker?.let(handler::removeCallbacks); transformer.cancel() } }
            } }
            return publish(context,true,"Lumina_${System.currentTimeMillis()}.mp4","video/mp4") { out -> temp.inputStream().use { input ->
                val buffer=ByteArray(128*1024); while(true) { currentCoroutineContext().ensureActive(); val n=input.read(buffer); if(n<0) break; out.write(buffer,0,n) }
            } }.also { (context.applicationContext as LuminaApplication).database.edit(media.key,it.toString(),"video trim") }
        } finally { withContext(kotlinx.coroutines.NonCancellable+Dispatchers.IO) { temp.delete() } }
    }
}
