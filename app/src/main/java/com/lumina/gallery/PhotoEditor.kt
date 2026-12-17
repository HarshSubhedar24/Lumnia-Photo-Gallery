package com.lumina.gallery

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private val editorBackground = Color(0xFF141418)
private val editorPanel = Color(0xFF202026)
private val editorBlue = Color(0xFF347FE8)
private val editorMuted = Color(0xFFB4B4BE)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PhotoEditor(media: Media, onClose: () -> Unit, onSave: (PhotoEdit) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var edit by remember(media.key) { mutableStateOf(PhotoEdit()) }
    val undo = remember(media.key) { mutableStateListOf<PhotoEdit>() }
    val redo = remember(media.key) { mutableStateListOf<PhotoEdit>() }
    var gestureStart by remember { mutableStateOf<PhotoEdit?>(null) }
    var tool by remember { mutableStateOf(PhotoEditTool.Adjust) }
    var adjustment by remember { mutableStateOf(PhotoAdjustment.Exposure) }
    var rotate by remember { mutableStateOf(false) }
    var before by remember { mutableStateOf(false) }
    var ink by remember { mutableStateOf(Color.White) }
    val activeStroke = remember { mutableStateListOf<PhotoPoint>() }

    fun addUndo(previous: PhotoEdit) {
        undo.add(previous)
        if (undo.size > 30) undo.removeAt(0)
        redo.clear()
    }
    fun change(next: PhotoEdit) {
        if (edit == next) return
        addUndo(edit)
        edit = next
    }
    fun drag(next: PhotoEdit) {
        if (edit == next) return
        if (gestureStart == null) gestureStart = edit
        edit = next
    }
    fun finishDrag() {
        gestureStart?.let { if (it != edit) addUndo(it) }
        gestureStart = null
    }

    val source by produceState<Result<android.graphics.Bitmap>?>(null, media.key) {
        value = try {
            Result.success(MediaOperations.decode(context, media.uri, 1600))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
    val showingCrop = tool == PhotoEditTool.Crop && !before
    val previewEdit = when {
        before -> PhotoEdit(maxEdge = 1600)
        showingCrop -> edit.copy(maxEdge = 1600, quality = 92, cropWindow = PhotoCrop(), strokes = emptyList())
        else -> edit.copy(maxEdge = 1600, quality = 92)
    }
    // Compose and the background renderer can both retain these bitmaps after an edit changes.
    val previewResult by produceState<Result<android.graphics.Bitmap>?>(null, source, previewEdit) {
        val bitmap = source?.getOrNull() ?: return@produceState
        value = try {
            Result.success(withContext(Dispatchers.Default) { MediaOperations.render(bitmap, previewEdit) })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
    val preview = previewResult?.getOrNull()
    val latestStroke by rememberUpdatedState<(List<PhotoPoint>) -> Unit> { points ->
        change(edit.copy(strokes = edit.strokes + PhotoStroke(ink.toArgb(), points)))
    }
    val adjustmentValue = edit.adjustments[adjustment] ?: 0f

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        PreferLuminaDialogRefreshRate()
        val colors = darkColorScheme(primary = editorBlue, onPrimary = Color.White, background = editorBackground,
            surface = editorPanel, onSurface = Color.White, onSurfaceVariant = editorMuted)
        MaterialTheme(colorScheme = colors) {
            CompositionLocalProvider(LocalContentColor provides Color.White) {
                Column(Modifier.fillMaxSize().background(editorBackground).systemBarsPadding()) {
                    Box(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                        TextButton(onClick = onClose, modifier = Modifier.align(Alignment.CenterStart)) { Text("Cancel", color = editorMuted) }
                        Row {
                            ActionIcon(Icons.AutoMirrored.Rounded.Undo, "Undo", undo.isNotEmpty()) {
                                redo.add(edit)
                                edit = undo.removeAt(undo.lastIndex)
                            }
                            ActionIcon(Icons.AutoMirrored.Rounded.Redo, "Redo", redo.isNotEmpty()) {
                                undo.add(edit)
                                edit = redo.removeAt(redo.lastIndex)
                            }
                        }
                        Button(
                            onClick = { onSave(edit) }, enabled = preview != null,
                            shape = RoundedCornerShape(15.dp), modifier = Modifier.align(Alignment.CenterEnd)
                                .semantics { contentDescription = "Save a copy" }
                        ) { Text("Save", fontWeight = FontWeight.SemiBold) }
                    }

                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center) {
                        if (preview == null) {
                            when {
                                source?.isFailure == true -> Text("This photo cannot be opened for editing.", color = editorMuted)
                                previewResult?.isFailure == true -> Text("The preview could not be rendered. Try Undo or Reset.", color = editorMuted)
                                else -> CircularProgressIndicator()
                            }
                        } else {
                            val ratio = preview.width.toFloat() / preview.height
                            val width = minOf(maxWidth, maxHeight * ratio)
                            val height = width / ratio
                            Box(Modifier.size(width, height)) {
                                Image(preview.asImageBitmap(), "Edit preview", Modifier.fillMaxSize())
                                if (showingCrop) {
                                    CropFrame(edit.cropWindow, !rotate, { drag(edit.copy(cropWindow = it)) }, ::finishDrag)
                                } else if (tool == PhotoEditTool.Adjust && !before) {
                                    CropFrame(PhotoCrop(), interactive = false, {}, {})
                                }
                                if (tool == PhotoEditTool.Markup && !before) {
                                    Canvas(Modifier.fillMaxSize().pointerInput(ink) {
                                        fun Offset.point() = PhotoPoint((x / size.width).coerceIn(0f, 1f), (y / size.height).coerceIn(0f, 1f))
                                        detectDragGestures(
                                            onDragStart = { point -> activeStroke.clear(); activeStroke.add(point.point()) },
                                            onDragCancel = { activeStroke.clear() },
                                            onDragEnd = {
                                                if (activeStroke.isNotEmpty()) latestStroke(activeStroke.toList())
                                                activeStroke.clear()
                                            }
                                        ) { change, _ ->
                                            change.consume()
                                            activeStroke.add(change.position.point())
                                        }
                                    }) {
                                        val strokeWidth = (minOf(size.width, size.height) * .009f).coerceAtLeast(1f)
                                        for (index in 1 until activeStroke.size) {
                                            val a = activeStroke[index - 1]
                                            val b = activeStroke[index]
                                            drawLine(ink, Offset(a.x * size.width, a.y * size.height),
                                                Offset(b.x * size.width, b.y * size.height), strokeWidth, StrokeCap.Round)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    when (tool) {
                        PhotoEditTool.Adjust -> EditRuler(adjustment.name, adjustmentValue, -100f..100f, { value ->
                            drag(edit.copy(adjustments = edit.adjustments + (adjustment to value.roundToInt().toFloat())))
                        }, ::finishDrag)
                        PhotoEditTool.Crop -> if (rotate) {
                            EditRuler("Straighten", edit.angle, -180f..180f, { drag(edit.copy(angle = it.roundToInt().toFloat())) }, ::finishDrag)
                        } else {
                            EditRuler("Crop size", maxOf(edit.cropWindow.width, edit.cropWindow.height) * 100, 12f..100f,
                                { drag(edit.copy(cropWindow = edit.cropWindow.resized(it / 100))) }, ::finishDrag)
                        }
                        else -> Unit
                    }
                    Column(Modifier.fillMaxWidth().background(editorPanel, RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
                            PhotoEditTool.entries.forEach { choice ->
                                val selected = tool == choice
                                Column(
                                    Modifier.weight(1f).selectable(selected, role = Role.Tab, onClick = { tool = choice; before = false })
                                        .padding(top = 12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    val tint = if (selected) Color.White else editorMuted
                                    Icon(choice.icon(), null, Modifier.size(25.dp), tint)
                                    Text(choice.name, Modifier.padding(top = 6.dp, bottom = 9.dp), color = tint, style = MaterialTheme.typography.labelMedium)
                                    Box(Modifier.width(40.dp).height(3.dp).background(if (selected) editorBlue else Color.Transparent, CircleShape))
                                }
                            }
                        }
                        HorizontalDivider(color = Color(0xFF34343B))
                        Row(
                            Modifier.fillMaxWidth().height(88.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            when (tool) {
                                PhotoEditTool.Adjust -> PhotoAdjustment.entries.forEach { item ->
                                    ToolOption(item.name, item.icon(), adjustment == item) { adjustment = item }
                                }
                                PhotoEditTool.Crop -> {
                                    ToolOption("Crop size", Icons.Rounded.Crop, !rotate) { rotate = false }
                                    ToolOption("Straighten", Icons.Rounded.Straighten, rotate) { rotate = true }
                                    ToolOption("90°", Icons.AutoMirrored.Rounded.RotateRight, false) {
                                        val angle = (edit.angle + 90 + 180) % 360 - 180
                                        change(edit.copy(angle = angle, cropWindow = edit.cropWindow.clockwise()))
                                    }
                                }
                                PhotoEditTool.Filters -> PhotoFilter.entries.forEach { filter ->
                                    ToolOption(filter.name, Icons.Rounded.Filter, edit.filter == filter) { change(edit.copy(filter = filter)) }
                                }
                                PhotoEditTool.Markup -> {
                                    listOf("White" to Color.White, "Red" to Color(0xFFF15B64), "Blue" to editorBlue,
                                        "Yellow" to Color(0xFFFFD45C)).forEach { (name, color) ->
                                        ToolOption(name, Icons.Rounded.Brush, ink == color, color) { ink = color }
                                    }
                                    ToolOption("Clear", Icons.Rounded.DeleteOutline, false) { change(edit.copy(strokes = emptyList())) }
                                }
                                PhotoEditTool.More -> {
                                    ToolOption("Before", Icons.Rounded.Compare, before) { before = !before }
                                    ToolOption("Enhance", Icons.Rounded.AutoFixHigh, edit.enhance) { change(edit.copy(enhance = !edit.enhance)) }
                                    ToolOption("Reset", Icons.Rounded.RestartAlt, false) { before = false; change(PhotoEdit()) }
                                    ExportOptions(edit, preview?.takeUnless { before }, maxOf(media.width, media.height), ::change)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun PhotoEditTool.icon(): ImageVector = when (this) {
    PhotoEditTool.Crop -> Icons.Rounded.Crop
    PhotoEditTool.Adjust -> Icons.Rounded.Tune
    PhotoEditTool.Filters -> Icons.Rounded.Filter
    PhotoEditTool.Markup -> Icons.Rounded.Draw
    PhotoEditTool.More -> Icons.Rounded.MoreHoriz
}

private fun PhotoAdjustment.icon(): ImageVector = when (this) {
    PhotoAdjustment.Exposure -> Icons.Rounded.WbSunny
    PhotoAdjustment.Contrast -> Icons.Rounded.Contrast
    PhotoAdjustment.Saturation -> Icons.Rounded.Opacity
    PhotoAdjustment.Highlights -> Icons.Rounded.BrightnessHigh
    PhotoAdjustment.Shadows -> Icons.Rounded.BrightnessLow
    PhotoAdjustment.Warmth -> Icons.Rounded.DeviceThermostat
    PhotoAdjustment.Tint -> Icons.Rounded.Colorize
}

@Composable
private fun ToolOption(label: String, icon: ImageVector, selected: Boolean, color: Color? = null, onClick: () -> Unit) {
    Column(Modifier.width(76.dp).selectable(selected, role = Role.Button, onClick = onClick).padding(vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(43.dp).background(if (selected) editorBlue else Color(0xFF303038), CircleShape),
            contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(23.dp), tint = color ?: if (selected) Color.White else editorMuted)
        }
        Text(label, Modifier.padding(top = 5.dp), color = if (selected) Color.White else editorMuted, style = MaterialTheme.typography.labelSmall)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditRuler(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit, onDone: () -> Unit) {
    val formatted = if (range.start < 0 && value > 0) "+${value.roundToInt()}" else value.roundToInt().toString()
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 13.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(formatted, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Slider(value = value, onValueChange = onChange, valueRange = range, onValueChangeFinished = onDone,
            modifier = Modifier.fillMaxWidth().height(44.dp).semantics { contentDescription = label },
            thumb = { Box(Modifier.width(3.dp).height(28.dp).background(Color.White, CircleShape)) },
            track = {
                Canvas(Modifier.fillMaxWidth().height(32.dp)) {
                    for (i in 0..36) {
                        val x = size.width * i / 36
                        val half = if (i % 6 == 0) 11.dp.toPx() else 5.dp.toPx()
                        val fade = (1f - kotlin.math.abs(i - 18) / 20f).coerceAtLeast(.14f)
                        drawLine(editorMuted.copy(alpha = fade), Offset(x, center.y - half), Offset(x, center.y + half),
                            1.5.dp.toPx(), StrokeCap.Round)
                    }
                }
            })
        Text(label, color = editorMuted, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ExportOptions(edit: PhotoEdit, preview: android.graphics.Bitmap?, sourceEdge: Int, onChange: (PhotoEdit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var quality by remember { mutableFloatStateOf(edit.quality.toFloat()) }
    var edge by remember { mutableIntStateOf(edit.maxEdge) }
    ToolOption("Export", Icons.Rounded.SaveAlt, false) {
        quality = edit.quality.toFloat()
        edge = edit.maxEdge
        open = true
    }
    if (!open) return
    val estimate by produceState<Long?>(null, preview, quality.roundToInt(), edge) {
        val bitmap = preview ?: return@produceState
        value = withContext(Dispatchers.Default) {
            val buffer = java.io.ByteArrayOutputStream()
            if (bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, quality.roundToInt(), buffer)) {
                val originalEdge = sourceEdge.coerceAtLeast(maxOf(bitmap.width, bitmap.height))
                val ratio = minOf(originalEdge, edge).toDouble() / minOf(originalEdge, 1600)
                (buffer.size() * ratio * ratio).toLong()
            } else null
        }
    }
    AlertDialog(
        onDismissRequest = { open = false }, title = { Text("JPEG export") },
        text = {
            Column {
                Text("Quality ${quality.roundToInt()}%")
                Slider(quality, { quality = it }, valueRange = 30f..100f)
                Text("Maximum edge")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1280, 2048, 4096).forEach { size ->
                        FilterChip(selected = edge == size, onClick = { edge = size }, label = { Text(size.toString()) })
                    }
                }
                estimate?.let { Text("Estimated size: ${sizeLabel(it)}", color = editorMuted) }
            }
        },
        confirmButton = {
            TextButton(onClick = { onChange(edit.copy(quality = quality.roundToInt(), maxEdge = edge)); open = false }) { Text("Apply") }
        }
    )
}
