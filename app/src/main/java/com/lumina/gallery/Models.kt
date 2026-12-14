package com.lumina.gallery

import android.net.Uri
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Media(
    val key: String, val uri: Uri, val name: String, val mime: String,
    val date: Long, val size: Long = 0, val width: Int = 0, val height: Int = 0,
    val duration: Long = 0, val folder: String = "", val volume: String = "external",
    val expires: Long = 0, val vault: Boolean = false, val modified: Long = 0
) {
    val video get() = mime.startsWith("video/")
    val screenshot: Boolean
        get() = mime.startsWith("image/") && (
            folder.split('/').any { it.equals("screenshots", ignoreCase = true) || it.equals("screenshot", ignoreCase = true) } ||
                screenshotName.containsMatchIn(name)
            )
    val day by lazy { SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(Date(date)) }
    val searchableDate by lazy { SimpleDateFormat("yyyy-MM-dd MMMM", Locale.getDefault()).format(Date(date)) }
}

private val screenshotName = Regex("^screenshot(?:[_ -]|\\.)", RegexOption.IGNORE_CASE)

data class Album(val id: Long, val name: String, val keys: Set<String>)
enum class Order(val label: String) { NEWEST("Newest first"), OLDEST("Oldest first"), NAME("Name A-Z"), NAME_DESC("Name Z-A"), SIZE("Largest first"), SIZE_ASC("Smallest first") }
enum class Kind(val label: String) { ALL("All media"), PHOTO("Photos"), VIDEO("Videos"), GIF("Animated") }

object LibraryFilter {
    fun apply(items: List<Media>, query: String, kind: Kind, order: Order,
              tags: Map<String, String>, albumNames: Map<String, String>,
              start: String = "", end: String = ""): List<Media> {
        val words = query.lowercase(Locale.ROOT).trim().split(Regex("\\s+")).filter(String::isNotEmpty)
        val filtered = items.filter { m ->
            val haystack = "${m.name} ${m.folder} ${m.mime} ${m.searchableDate} ${tags[m.key].orEmpty()} ${albumNames[m.key].orEmpty()}".lowercase(Locale.ROOT)
            val date = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date(m.date))
            (kind == Kind.ALL || kind == Kind.VIDEO && m.video || kind == Kind.PHOTO && !m.video || kind == Kind.GIF && m.mime == "image/gif") &&
                words.all(haystack::contains) && (start.isBlank() || date >= start) && (end.isBlank() || date <= end)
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

fun durationLabel(ms: Long): String = "%d:%02d".format(ms / 60000, ms / 1000 % 60)
fun sizeLabel(bytes: Long): String = android.text.format.Formatter.formatShortFileSize(LuminaApplication.instance, bytes)
