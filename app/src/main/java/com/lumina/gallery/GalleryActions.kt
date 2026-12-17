package com.lumina.gallery

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun SelectionBar(
    count: Int, size: String, page: String, enabled: Boolean, onUndo: (() -> Unit)?, onAction: (String) -> Unit
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 3.dp) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                    Text("$count selected", style = MaterialTheme.typography.titleSmall)
                    Text(size, style = MaterialTheme.typography.bodySmall)
                }
                if (onUndo != null) TextButton(onClick = onUndo) { Text("Undo last range") }
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (page) {
                    "Trash" -> TextButton(enabled = enabled, onClick = { onAction("restore") }) { Text("Restore") }
                    "Vault" -> TextButton(enabled = enabled, onClick = { onAction("vaultRecover") }) { Text("Recover to Gallery") }
                    else -> {
                        TextButton(enabled = enabled, onClick = { onAction("share") }) { Text("Share") }
                        TextButton(enabled = enabled, onClick = { onAction("album") }) { Text("Add to album") }
                        TextButton(
                            enabled = enabled, onClick = { onAction("trash") },
                            modifier = Modifier.semantics { contentDescription = "Move selected items to Trash" }
                        ) { Text("Trash") }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SearchFilterChip(label: String, onClear: () -> Unit) {
    InputChip(
        selected = true,
        onClick = onClear,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailingIcon = { Icon(Icons.Rounded.Close, "Clear $label") },
        modifier = Modifier.widthIn(max = 240.dp)
    )
}

@Composable
internal fun AlbumOptionsMenu(expanded: Boolean, onExpandedChange: (Boolean) -> Unit, actions: List<Pair<String, () -> Unit>>) {
    Box {
        ActionIcon(Icons.Rounded.MoreVert, "Album options") { onExpandedChange(true) }
        DropdownMenu(expanded, onDismissRequest = { onExpandedChange(false) }) {
            actions.forEach { (label, action) ->
                DropdownMenuItem(text = { Text(label) }, onClick = {
                    onExpandedChange(false)
                    action()
                })
            }
        }
    }
}

@Composable
internal fun AlbumCoverPicker(album: Album, members: List<Media>, onDismiss: () -> Unit, onChoose: (String?) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose album cover") },
        text = {
            if (members.isEmpty()) Text("Add photos or videos to this album first.")
            else LazyVerticalGrid(
                GridCells.Fixed(3), modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(members, key = { it.key }) { media ->
                    MediaThumbnail(media, Modifier.aspectRatio(1f), selected = album.coverKey == media.key,
                        onClick = { onChoose(media.key) })
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        dismissButton = {
            if (album.coverKey != null) TextButton(onClick = { onChoose(null) }) { Text("Use automatic cover") }
        }
    )
}
