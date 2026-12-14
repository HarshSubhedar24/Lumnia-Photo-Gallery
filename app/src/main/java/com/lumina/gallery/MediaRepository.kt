package com.lumina.gallery

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

class MediaRepository(private val context: Context) {
    suspend fun load(trashed: Boolean = false): List<Media> = withContext(Dispatchers.IO) {
        val output = mutableListOf<Media>()
        for(volume in MediaStore.getExternalVolumeNames(context)) {
            for(video in listOf(false, true)) {
                val specific=if(video) android.Manifest.permission.READ_MEDIA_VIDEO else android.Manifest.permission.READ_MEDIA_IMAGES
                if(context.checkSelfPermission(specific)!=android.content.pm.PackageManager.PERMISSION_GRANTED &&
                    context.checkSelfPermission(android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)!=android.content.pm.PackageManager.PERMISSION_GRANTED) continue
                val collection = if(video) MediaStore.Video.Media.getContentUri(volume) else MediaStore.Images.Media.getContentUri(volume)
                val columns = arrayOf("_id", "_display_name", "mime_type", "datetaken", "date_added", "_size", "width", "height", "duration", "relative_path", "date_expires", "date_modified")
                val args = Bundle().apply {
                    putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, if(trashed) MediaStore.MATCH_ONLY else MediaStore.MATCH_EXCLUDE)
                    putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_EXCLUDE)
                    putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, "date_added DESC")
                }
                // A SecurityException must reach the UI so revoked access clears stale thumbnails.
                context.contentResolver.query(collection, columns, args, null)?.use { c ->
                    while(c.moveToNext()) {
                        currentCoroutineContext().ensureActive()
                        val id = c.getLong(0)
                        output += Media("$volume:${if(video) "v" else "i"}:$id", ContentUris.withAppendedId(collection,id),
                            c.getString(1) ?: "Untitled", c.getString(2) ?: if(video) "video/*" else "image/*",
                            c.getLong(3).takeIf { it > 0 } ?: c.getLong(4)*1000, c.getLong(5), c.getInt(6), c.getInt(7), c.getLong(8),
                            c.getString(9) ?: "Other/", volume, c.getLong(10)*1000, modified=c.getLong(11)*1000)
                    }
                }
            }
        }
        output.sortedByDescending { it.date }
    }
    suspend fun external(uri: Uri): Media = withContext(Dispatchers.IO) {
        require(uri.scheme == "content") { "Only granted content URIs can be opened" }
        var name = "Shared media"; var size = 0L
        context.contentResolver.query(uri, arrayOf("_display_name", "_size"), null,null,null)?.use { if(it.moveToFirst()) { name=it.getString(0) ?: name; size=it.getLong(1) } }
        Media(uri.toString(), uri, name, context.contentResolver.getType(uri) ?: "image/*", System.currentTimeMillis(), size)
    }
}
