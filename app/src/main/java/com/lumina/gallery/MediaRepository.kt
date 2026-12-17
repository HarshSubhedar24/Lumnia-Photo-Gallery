package com.lumina.gallery

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal data class StoreItem(val volume: String, val id: Long) {
    companion object {
        fun from(uri: Uri?): StoreItem? {
            if (uri?.authority != MediaStore.AUTHORITY) return null
            val path = uri.pathSegments
            val isMedia = path.size == 4 && path[1] in listOf("images", "video") && path[2] == "media"
            val isFile = path.size == 3 && path[1] == "file"
            if (!isMedia && !isFile || path[0] == "internal") return null
            return StoreItem(path[0], path.last().toLongOrNull() ?: return null)
        }
    }
}

class MediaRepository(private val context: Context) {
    private data class Row(val media: Media, val trashed: Boolean)

    internal suspend fun storeVersions(): Map<String, String> = withContext(Dispatchers.IO) {
        MediaStore.getExternalVolumeNames(context).associateWith { MediaStore.getVersion(context, it) }
    }

    internal fun expandAliases(items: Set<StoreItem>): Set<StoreItem> {
        if (items.none { it.volume == MediaStore.VOLUME_EXTERNAL }) return items
        val volumes = MediaStore.getExternalVolumeNames(context)
        return items.flatMapTo(mutableSetOf()) { item ->
            if (item.volume == MediaStore.VOLUME_EXTERNAL) volumes.map { item.copy(volume = it) } else listOf(item)
        }
    }

    suspend fun load(trashed: Boolean = false, limit: Int? = null): List<Media> = withContext(Dispatchers.IO) {
        MediaStore.getExternalVolumeNames(context).flatMap { volume ->
            listOf(false, true).flatMap { video ->
                if (limit == null) query(volume, video, trashed)
                else query(volume, video, trashed, limit, captureDated = true) +
                    query(volume, video, trashed, limit, captureDated = false)
            }
        }.map { it.media }.sortedByDescending { it.date }.let { if (limit == null) it else it.take(limit) }
    }

    internal suspend fun loadChanges(items: Set<StoreItem>): Pair<List<Media>, List<Media>> = withContext(Dispatchers.IO) {
        val rows = items.groupBy { it.volume }.flatMap { (volume, keys) ->
            keys.map { it.id }.chunked(100).flatMap { ids ->
                query(volume, false, null, ids = ids) + query(volume, true, null, ids = ids)
            }
        }
        rows.filterNot { it.trashed }.map { it.media } to rows.filter { it.trashed }.map { it.media }
    }

    private suspend fun query(
        volume: String, video: Boolean, trashed: Boolean?, limit: Int? = null, ids: List<Long>? = null,
        captureDated: Boolean? = null
    ): List<Row> {
        val permission = if (video) android.Manifest.permission.READ_MEDIA_VIDEO else android.Manifest.permission.READ_MEDIA_IMAGES
        if (context.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED &&
            context.checkSelfPermission(android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) != PackageManager.PERMISSION_GRANTED
        ) return emptyList()
        val collection = if (video) MediaStore.Video.Media.getContentUri(volume) else MediaStore.Images.Media.getContentUri(volume)
        val columns = arrayOf("_id", "_display_name", "mime_type", "datetaken", "date_added", "_size", "width",
            "height", "duration", "relative_path", "date_expires", "date_modified", "generation_modified", "is_trashed")
        val args = Bundle().apply {
            putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, when (trashed) {
                true -> MediaStore.MATCH_ONLY
                false -> MediaStore.MATCH_EXCLUDE
                null -> MediaStore.MATCH_INCLUDE
            })
            putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_EXCLUDE)
            if (limit != null) {
                putInt(ContentResolver.QUERY_ARG_LIMIT, limit)
                putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, if (captureDated == true) "datetaken DESC" else "date_added DESC")
                putString(ContentResolver.QUERY_ARG_SQL_SELECTION, if (captureDated == true) "datetaken > 0" else "datetaken IS NULL OR datetaken <= 0")
            } else {
                putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, "date_added DESC")
            }
            if (ids != null) {
                putString(ContentResolver.QUERY_ARG_SQL_SELECTION, "_id IN (${ids.joinToString { "?" }})")
                putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, ids.map(Long::toString).toTypedArray())
            }
        }
        return buildList {
            // A SecurityException must reach the UI so revoked access clears stale thumbnails.
            val cursor = context.contentResolver.query(collection, columns, args, null)
                ?: error("MediaStore could not read $volume")
            cursor.use { c ->
                while (c.moveToNext() && (limit == null || size < limit)) {
                    currentCoroutineContext().ensureActive()
                    val id = c.getLong(0)
                    val media = Media("$volume:${if (video) "v" else "i"}:$id", ContentUris.withAppendedId(collection, id),
                        c.getString(1) ?: "Untitled", c.getString(2) ?: if (video) "video/*" else "image/*",
                        c.getLong(3).takeIf { it > 0 } ?: c.getLong(4)*1000, c.getLong(5), c.getInt(6), c.getInt(7),
                        c.getLong(8), c.getString(9) ?: "Other/", volume, c.getLong(10)*1000,
                        modified = c.getLong(11)*1000, generation = c.getLong(12))
                    add(Row(media, c.getInt(13) != 0))
                }
            }
        }
    }

    suspend fun external(uri: Uri): Media = withContext(Dispatchers.IO) {
        require(uri.scheme == "content") { "Only granted content URIs can be opened" }
        var name = "Shared media"; var size = 0L
        context.contentResolver.query(uri, arrayOf("_display_name", "_size"), null,null,null)?.use { if(it.moveToFirst()) { name=it.getString(0) ?: name; size=it.getLong(1) } }
        Media(uri.toString(), uri, name, context.contentResolver.getType(uri) ?: "image/*", System.currentTimeMillis(), size)
    }
}
