package com.lumina.gallery

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.pow
import kotlin.math.roundToInt

internal enum class PhotoEditTool { Crop, Adjust, Filters, Markup, More }
enum class PhotoAdjustment { Exposure, Contrast, Saturation, Highlights, Shadows, Warmth, Tint }
enum class PhotoFilter(val saturation: Float, val contrast: Float, val warmth: Float) {
    Original(1f, 1f, 0f), Vivid(1.4f, 1.12f, 0f), Warm(1.1f, 1f, 16f), Cool(.94f, 1f, -16f), Mono(0f, 1.12f, 0f)
}
data class PhotoPoint(val x: Float, val y: Float)
data class PhotoStroke(val color: Int, val points: List<PhotoPoint>)

private fun PhotoEdit.amount(key: PhotoAdjustment) = adjustments[key] ?: 0f

internal fun PhotoEdit.colorFilter(): ColorMatrixColorFilter? {
    if (!enhance && filter == PhotoFilter.Original && adjustments.isEmpty()) return null
    val saturation = filter.saturation * (if (enhance) 1.12f else 1f) * (1 + amount(PhotoAdjustment.Saturation) / 100)
    val contrast = filter.contrast * (if (enhance) 1.06f else 1f) * 2f.pow(amount(PhotoAdjustment.Contrast) / 100)
    val gain = contrast * 2f.pow(amount(PhotoAdjustment.Exposure) / 65)
    val bias = 128 * (1 - contrast) + if (enhance) 10f else 0f
    val warmth = filter.warmth + amount(PhotoAdjustment.Warmth) * .38f
    val tint = amount(PhotoAdjustment.Tint) * .33f
    val matrix = ColorMatrix().apply {
        setSaturation(saturation)
        postConcat(ColorMatrix(floatArrayOf(
            gain, 0f, 0f, 0f, bias + warmth + tint / 2,
            0f, gain, 0f, 0f, bias - tint,
            0f, 0f, gain, 0f, bias - warmth + tint / 2,
            0f, 0f, 0f, 1f, 0f
        )))
    }
    return ColorMatrixColorFilter(matrix)
}

internal fun PhotoEdit.applyToneAndMarkup(bitmap: Bitmap) {
    val highlights = amount(PhotoAdjustment.Highlights) / 100
    val shadows = amount(PhotoAdjustment.Shadows) / 100
    if (highlights != 0f || shadows != 0f) {
        val offsets = IntArray(256) { level ->
            val t = level / 255f
            (210f * t * (1 - t) * (highlights * t.pow(3) + shadows * (1 - t).pow(3))).roundToInt()
        }
        val row = IntArray(bitmap.width)
        for (y in 0 until bitmap.height) {
            bitmap.getPixels(row, 0, row.size, 0, y, row.size, 1)
            for (x in row.indices) {
                val pixel = row[x]
                val red = Color.red(pixel); val green = Color.green(pixel); val blue = Color.blue(pixel)
                val offset = offsets[(77 * red + 150 * green + 29 * blue) shr 8]
                row[x] = Color.rgb((red + offset).coerceIn(0, 255), (green + offset).coerceIn(0, 255), (blue + offset).coerceIn(0, 255))
            }
            bitmap.setPixels(row, 0, row.size, 0, y, row.size, 1)
        }
    }
    if (strokes.isEmpty()) return
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = (minOf(bitmap.width, bitmap.height) * .009f).coerceAtLeast(1f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    for (stroke in strokes) {
        val first = stroke.points.firstOrNull() ?: continue
        paint.color = stroke.color
        if (stroke.points.size == 1) {
            paint.style = Paint.Style.FILL
            canvas.drawCircle(first.x * bitmap.width, first.y * bitmap.height, paint.strokeWidth / 2, paint)
        } else {
            paint.style = Paint.Style.STROKE
            val path = Path().apply {
                moveTo(first.x * bitmap.width, first.y * bitmap.height)
                for (index in 1 until stroke.points.size) {
                    val point = stroke.points[index]
                    lineTo(point.x * bitmap.width, point.y * bitmap.height)
                }
            }
            canvas.drawPath(path, paint)
        }
    }
}
