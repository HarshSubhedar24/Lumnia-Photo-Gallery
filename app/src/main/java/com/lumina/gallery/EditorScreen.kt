package com.lumina.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(media: Media, onClose: () -> Unit, onSave: (PhotoEdit, Long, Long) -> Unit) {
    if (!media.video) {
        PhotoEditor(media, onClose) { onSave(it, 0, 0) }
        return
    }

    var start by remember { mutableFloatStateOf(0f) }
    var end by remember { mutableFloatStateOf(media.duration.toFloat()) }
    var previewStart by remember { mutableLongStateOf(0) }
    var previewEnd by remember { mutableLongStateOf(media.duration) }
    LaunchedEffect(start, end) {
        delay(300)
        previewStart = start.toLong()
        previewEnd = end.toLong()
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        PreferLuminaDialogRefreshRate()
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().systemBarsPadding()) {
                TopAppBar(title = { Text("Trim video") }, navigationIcon = {
                    ActionIcon(Icons.Rounded.Close, "Cancel edit", onClick = onClose)
                })
                Box(Modifier.fillMaxWidth().weight(1f).background(Color.Black), contentAlignment = Alignment.Center) {
                    VideoPlayer(media, true, clipStart = previewStart, clipEnd = previewEnd)
                }
                Column(Modifier.fillMaxWidth().padding(18.dp)) {
                    Text("${durationLabel(start.toLong())} – ${durationLabel(end.toLong())}", style = MaterialTheme.typography.titleMedium)
                    if (media.duration > 0) RangeSlider(value = start..end, onValueChange = {
                        start = it.start
                        end = it.endInclusive
                    }, valueRange = 0f..media.duration.toFloat())
                    Text("Playback previews the selected range. Save exports a separate MP4.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(14.dp))
                    Button(onClick = { onSave(PhotoEdit(), start.toLong(), end.toLong()) },
                        enabled = end - start >= 1000, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
                        Icon(Icons.Rounded.SaveAlt, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Save a copy")
                    }
                }
            }
        }
    }
}
