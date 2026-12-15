package com.lumina.gallery

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun CropFrame(frame: PhotoCrop, interactive: Boolean, onChange: (PhotoCrop) -> Unit, onDone: () -> Unit) {
    val latestFrame by rememberUpdatedState(frame)
    val update by rememberUpdatedState(onChange)
    val finish by rememberUpdatedState(onDone)
    val gesture = if (interactive) Modifier.semantics {
        contentDescription = "Crop window"
        stateDescription = "${(frame.width * 100).roundToInt()}% wide, ${(frame.height * 100).roundToInt()}% tall, " +
            "${(frame.left * 100).roundToInt()}% from left, ${(frame.top * 100).roundToInt()}% from top"
    }.pointerInput(Unit) {
        val hit = 24.dp.toPx()
        var current = PhotoCrop()
        var horizontal = 0
        var vertical = 0
        var active = false
        detectDragGestures(
            orientationLock = null,
            onDragStart = { down, _, _ ->
                val point = down.position
                current = latestFrame
                val left = current.left * size.width; val right = current.right * size.width
                val top = current.top * size.height; val bottom = current.bottom * size.height
                val xHit = minOf(hit, (right - left) / 3)
                val yHit = minOf(hit, (bottom - top) / 3)
                active = point.x in (left - hit)..(right + hit) && point.y in (top - hit)..(bottom + hit)
                horizontal = when {
                    abs(point.x - left) <= xHit -> -1
                    abs(point.x - right) <= xHit -> 1
                    else -> 0
                }
                vertical = when {
                    abs(point.y - top) <= yHit -> -1
                    abs(point.y - bottom) <= yHit -> 1
                    else -> 0
                }
            },
            onDragEnd = { finish() },
            onDragCancel = { finish() }
        ) { change, delta ->
            if (active && size.width > 0 && size.height > 0) {
                change.consume()
                current = current.dragEdge(horizontal, vertical, delta.x / size.width, delta.y / size.height)
                update(current)
            }
        }
    } else Modifier

    Canvas(Modifier.fillMaxSize().then(gesture)) {
        val left = frame.left * size.width; val right = frame.right * size.width
        val top = frame.top * size.height; val bottom = frame.bottom * size.height
        val width = right - left; val height = bottom - top
        val shade = Color.Black.copy(alpha = .62f)
        drawRect(shade, size = Size(size.width, top))
        drawRect(shade, Offset(0f, bottom), Size(size.width, size.height - bottom))
        drawRect(shade, Offset(0f, top), Size(left, height))
        drawRect(shade, Offset(right, top), Size(size.width - right, height))
        val line = Color.White.copy(alpha = .4f)
        for (step in 1..2) {
            val x = left + width * step / 3
            val y = top + height * step / 3
            drawLine(line, Offset(x, top), Offset(x, bottom), 1.dp.toPx())
            drawLine(line, Offset(left, y), Offset(right, y), 1.dp.toPx())
        }
        drawRect(Color.White.copy(alpha = .65f), Offset(left, top), Size(width, height), style = Stroke(1.dp.toPx()))
        val length = minOf(14.dp.toPx(), width / 3, height / 3)
        for (x in listOf(left, right)) for (y in listOf(top, bottom)) {
            val start = Offset(x, y)
            drawLine(Color.White, start, Offset(x + if (x == left) length else -length, y), 2.dp.toPx(), StrokeCap.Round)
            drawLine(Color.White, start, Offset(x, y + if (y == top) length else -length), 2.dp.toPx(), StrokeCap.Round)
        }
    }
}
