package com.lumina.gallery

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale

@Composable
internal fun DuplicateReview(result: DuplicateResult, onDismiss: () -> Unit, onTrash: (List<Pair<Media, List<Media>>>) -> Unit) {
    val kept = remember(result) { mutableStateMapOf<String, String>() }
    val marked = remember(result) { mutableStateMapOf<String, Boolean>() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Duplicate finder") },
        text = {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (result.unreadable > 0) item { Text("${result.unreadable} items could not be checked.") }
                if (result.groups.isEmpty()) item { Text("No exact duplicates found.") }
                else item { Text("Choose one copy to keep in each group. Select the groups you want to clean up.") }
                items(result.groups, key = { it.first().key }) { group ->
                    val groupKey = group.first().key
                    val keepKey = kept[groupKey] ?: groupKey
                    Column {
                        Text("${group.size} copies · ${sizeLabel(group.first().size)} each", style = MaterialTheme.typography.titleSmall)
                        group.forEach { media ->
                            Row(
                                Modifier.fillMaxWidth().clickable { kept[groupKey] = media.key },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(selected = keepKey == media.key, onClick = { kept[groupKey] = media.key })
                                Column {
                                    Text(media.name)
                                    Text(media.folderLabel, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth().clickable { marked[groupKey] = marked[groupKey] != true },
                            verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = marked[groupKey] == true, onCheckedChange = { marked[groupKey] = it })
                            Text("Trash the other ${group.size - 1}")
                        }
                        HorizontalDivider()
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        confirmButton = {
            TextButton(enabled = marked.values.any { it }, onClick = {
                onTrash(result.groups.filter { marked[it.first().key] == true }.map { group ->
                    val keep = group.first { it.key == (kept[group.first().key] ?: group.first().key) }
                    keep to group.filter { it.key != keep.key }
                })
            }) { Text("Review Trash selection") }
        }
    )
}

@Composable
internal fun PhotoTimelineOverview(
    periods: Map<Int, Map<Int, Int>>?,
    onDismiss: () -> Unit,
    onJump: (PhotoPeriod) -> Unit
) {
    var expandedYear by remember { mutableStateOf<Int?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Months and years") },
        text = {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp)) {
                when {
                    periods == null -> item { Text("Loading timeline…") }
                    periods.isEmpty() -> item { Text("No media matches the current filters.") }
                    else -> periods.forEach { (year, months) ->
                        item(key = "year-$year") {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                TextButton(
                                    onClick = { expandedYear = if (expandedYear == year) null else year },
                                    modifier = Modifier.weight(1f)
                                ) { Text(if (expandedYear == year) "Hide $year months" else "$year · ${months.values.sum()} items") }
                                TextButton(onClick = { onJump(PhotoPeriod(year)) }) { Text("Jump to $year") }
                            }
                        }
                        if (expandedYear == year) months.forEach { (month, count) ->
                            item(key = "month-$year-$month") {
                                val label = Month.of(month).getDisplayName(TextStyle.FULL, Locale.getDefault())
                                ListItem(
                                    headlineContent = { Text(label) },
                                    supportingContent = { Text("$count items") },
                                    modifier = Modifier.clickable { onJump(PhotoPeriod(year, month)) }
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}
