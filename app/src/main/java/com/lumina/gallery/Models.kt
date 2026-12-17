package com.lumina.gallery

import android.net.Uri
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

data class Media(
    val key: String, val uri: Uri, val name: String, val mime: String,
    val date: Long, val size: Long = 0, val width: Int = 0, val height: Int = 0,
    val duration: Long = 0, val folder: String = "", val volume: String = "external",
    val expires: Long = 0, val vault: Boolean = false, val modified: Long = 0, val generation: Long = 0
) {
    val video get() = mime.startsWith("video/")
    val screenshot: Boolean
        get() = mime.startsWith("image/") && (
            folder.split('/').any { it.equals("screenshots", ignoreCase = true) || it.equals("screenshot", ignoreCase = true) } ||
                screenshotName.containsMatchIn(name)
            )
    val day by lazy { galleryDay.withLocale(Locale.getDefault()).format(Instant.ofEpochMilli(date).atZone(ZoneId.systemDefault())) }
    val searchableDate by lazy { SimpleDateFormat("yyyy-MM-dd MMMM", Locale.getDefault()).format(Date(date)) }
}

private val screenshotName = Regex("^screenshot(?:[_ -]|\\.)", RegexOption.IGNORE_CASE)
private val galleryDay = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy")

data class Album(val id: Long, val name: String, val keys: Set<String>, val coverKey: String? = null, val pinned: Boolean = false)
enum class Order(val label: String) { NEWEST("Newest first"), OLDEST("Oldest first"), NAME("Name A-Z"), NAME_DESC("Name Z-A"), SIZE("Largest first"), SIZE_ASC("Smallest first") }
enum class Kind(val label: String) { ALL("All media"), PHOTO("Photos"), VIDEO("Videos"), GIF("Animated") }

internal val Media.folderLabel: String get() = folder.trimEnd('/').ifBlank { "Device storage" }
internal const val MB = 1_000_000L

internal enum class CleanupCategory(val label: String, val description: String) {
    LARGE_VIDEOS("Large videos", "100 MB and up"),
    OLD_SCREENSHOTS("Old screenshots", "Taken at least 30 days ago"),
    DOWNLOADS("Downloads", "Photos and videos in Download folders");

    fun matches(media: Media, now: Long): Boolean = when (this) {
        LARGE_VIDEOS -> media.video && media.size >= 100 * MB
        OLD_SCREENSHOTS -> media.screenshot && media.date in 1..(now - 30 * 86_400_000L)
        DOWNLOADS -> media.folder.split('/').any { it.equals("Download", true) || it.equals("Downloads", true) }
    }
}

internal data class PhotoPeriod(val year: Int, val month: Int? = null) {
    fun matches(media: Media): Boolean {
        val date = Instant.ofEpochMilli(media.date).atZone(ZoneId.systemDefault())
        return date.year == year && (month == null || date.monthValue == month)
    }
}

object LibraryFilter {
    fun apply(items: List<Media>, query: String, kind: Kind, order: Order,
              tags: Map<String, String>, albumNames: Map<String, String>,
              start: String = "", end: String = "", folder: String? = null, minBytes: Long? = null,
              maxBytes: Long? = null): List<Media> {
        val words = query.lowercase(Locale.ROOT).trim().split(Regex("\\s+")).filter(String::isNotEmpty)
        val dateFormat = if (start.isNotBlank() || end.isNotBlank()) SimpleDateFormat("yyyy-MM-dd", Locale.ROOT) else null
        val filtered = items.filter { m ->
            val matchesKind = when (kind) {
                Kind.ALL -> true
                Kind.VIDEO -> m.video
                Kind.PHOTO -> !m.video
                Kind.GIF -> m.mime == "image/gif"
            }
            if (!matchesKind) return@filter false
            if (!folder.isNullOrBlank() && !m.folderLabel.contains(folder, ignoreCase = true)) return@filter false
            if (minBytes != null && m.size < minBytes || maxBytes != null && (m.size <= 0 || m.size > maxBytes)) return@filter false
            val date = dateFormat?.format(Date(m.date))
            if (date != null && ((start.isNotBlank() && date < start) || (end.isNotBlank() && date > end))) return@filter false
            if (words.isEmpty()) return@filter true
            val haystack = "${m.name} ${m.folder} ${m.mime} ${m.searchableDate} ${tags[m.key].orEmpty()} ${albumNames[m.key].orEmpty()}".lowercase(Locale.ROOT)
            words.all(haystack::contains)
        }
        return when(order) {
            Order.NEWEST -> filtered.sortedByDescending { it.date }
            Order.OLDEST -> filtered.sortedBy { it.date }
            Order.NAME -> filtered.sortedBy { it.name.lowercase(Locale.ROOT) }
            Order.NAME_DESC -> filtered.sortedByDescending { it.name.lowercase(Locale.ROOT) }
            Order.SIZE -> filtered.sortedByDescending { it.size }
            Order.SIZE_ASC -> filtered.sortedBy { it.size }
        }
    }
}

/** A substring index preserves Search's existing partial-word and multi-word matching. */
internal class LibrarySearchIndex(
    items: List<Media>, tags: Map<String, String>, albums: Map<String, String>, checkActive: () -> Unit = {}
) {
    private val keys = items.map { it.key }
    private val documents = items.map { media ->
        "${media.name} ${media.folder} ${media.mime} ${media.searchableDate} ${tags[media.key].orEmpty()} ${albums[media.key].orEmpty()}".lowercase(Locale.ROOT)
    }
    private class Posting {
        private var ids = IntArray(4)
        private var size = 0

        fun add(id: Int) {
            if (size > 0 && ids[size - 1] == id) return
            if (size == ids.size) ids = ids.copyOf(size * 2)
            ids[size++] = id
        }

        fun toArray() = ids.copyOf(size)
    }
    private val postings = buildMap<String, Posting> {
        for ((id, text) in documents.withIndex()) {
            checkActive()
            for (offset in 0..text.length - 3) getOrPut(text.substring(offset, offset + 3)) { Posting() }.add(id)
        }
    }.mapValues { it.value.toArray() }

    fun matchingKeys(query: String): Set<String>? {
        val terms = query.lowercase(Locale.ROOT).trim().split(Regex("\\s+")).filter(String::isNotEmpty)
        if (terms.isEmpty()) return null
        val grams = terms.asSequence().flatMap { it.windowed(3).asSequence() }.distinct().toList()
        if (grams.any { it !in postings }) return emptySet()
        val lists = grams.map { postings.getValue(it) }.sortedBy { it.size }
        val candidates = lists.firstOrNull()?.asSequence() ?: documents.indices.asSequence()
        return candidates.filter { id ->
            lists.all { it.binarySearch(id) >= 0 } && terms.all(documents[id]::contains)
        }.mapTo(hashSetOf()) { id ->
            keys[id]
        }
    }
}

fun durationLabel(ms: Long): String = "%d:%02d".format(ms / 60000, ms / 1000 % 60)
fun sizeLabel(bytes: Long): String = android.text.format.Formatter.formatShortFileSize(LuminaApplication.instance, bytes)
