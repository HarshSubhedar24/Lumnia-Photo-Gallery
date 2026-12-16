package com.lumina.gallery

import android.content.ContentResolver
import android.os.Bundle
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.IOException
import java.security.MessageDigest

internal data class DuplicateResult(val groups: List<List<Media>>, val unreadable: Int)

internal class DuplicateFinder(private val resolver: ContentResolver) {
    suspend fun scan(items: List<Media>, onProgress: (Int, Int) -> Unit): DuplicateResult = withContext(Dispatchers.IO) {
        val candidates = items.filter { it.size > 0 }.groupBy { it.size }.values.filter { it.size > 1 }
        val count = candidates.sumOf { it.size }
        var checked = 0
        var unreadable = items.count { it.size <= 0 }
        val groups = mutableListOf<List<Media>>()
        for (bucket in candidates) {
            val hashes = mutableMapOf<String, MutableList<Media>>()
            for (media in bucket) {
                val fingerprint = fingerprint(media)
                if (fingerprint == null) unreadable++
                else hashes.getOrPut(fingerprint) { mutableListOf() }.add(media)
                onProgress(++checked, count)
            }
            groups += hashes.values.filter { it.size > 1 }
        }
        DuplicateResult(groups.sortedByDescending { it.first().size * (it.size - 1L) }, unreadable)
    }

    suspend fun verifiedCopies(plan: List<Pair<Media, List<Media>>>): List<Media> = withContext(Dispatchers.IO) {
        buildList {
            for ((keep, copies) in plan) {
                val original = fingerprint(keep) ?: continue
                for (copy in copies) if (fingerprint(copy) == original) add(copy)
            }
        }
    }

    private suspend fun fingerprint(media: Media): String? {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(128 * 1024)
        return try {
            val original = MediaStore.setRequireOriginal(media.uri)
            val options = Bundle().apply { putBoolean(MediaStore.EXTRA_ACCEPT_ORIGINAL_MEDIA_FORMAT, true) }
            resolver.openTypedAssetFileDescriptor(original, "*/*", options)?.use { asset ->
                asset.createInputStream().use { input ->
                    var size = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        digest.update(buffer, 0, read)
                        size += read
                    }
                    if (size == media.size) android.util.Base64.encodeToString(digest.digest(), android.util.Base64.NO_WRAP) else null
                }
            }
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        } catch (_: UnsupportedOperationException) {
            null
        }
    }
}
