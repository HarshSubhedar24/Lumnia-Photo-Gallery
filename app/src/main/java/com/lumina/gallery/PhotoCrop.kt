package com.lumina.gallery

/** Crop edges in normalized coordinates of the rotated image. */
data class PhotoCrop(val left: Float = 0f, val top: Float = 0f, val right: Float = 1f, val bottom: Float = 1f) {
    val width get() = right - left
    val height get() = bottom - top

    internal fun moveBy(dx: Float, dy: Float): PhotoCrop {
        val x = (left + dx).coerceIn(0f, (1f - width).coerceAtLeast(0f))
        val y = (top + dy).coerceIn(0f, (1f - height).coerceAtLeast(0f))
        return PhotoCrop(x, y, (x + width).coerceAtMost(1f), (y + height).coerceAtMost(1f))
    }

    internal fun dragEdge(horizontal: Int, vertical: Int, dx: Float, dy: Float): PhotoCrop {
        if (horizontal == 0 && vertical == 0) return moveBy(dx, dy)
        return copy(
            left = if (horizontal < 0) (left + dx).coerceIn(0f, (right - MIN_EDGE).coerceAtLeast(0f)) else left,
            top = if (vertical < 0) (top + dy).coerceIn(0f, (bottom - MIN_EDGE).coerceAtLeast(0f)) else top,
            right = if (horizontal > 0) (right + dx).coerceIn((left + MIN_EDGE).coerceAtMost(1f), 1f) else right,
            bottom = if (vertical > 0) (bottom + dy).coerceIn((top + MIN_EDGE).coerceAtMost(1f), 1f) else bottom
        )
    }

    internal fun resized(size: Float): PhotoCrop {
        val scale = size / maxOf(width, height)
        val nextWidth = (width * scale).coerceIn(MIN_EDGE, 1f)
        val nextHeight = (height * scale).coerceIn(MIN_EDGE, 1f)
        val x = ((left + right - nextWidth) / 2).coerceIn(0f, 1f - nextWidth)
        val y = ((top + bottom - nextHeight) / 2).coerceIn(0f, 1f - nextHeight)
        return PhotoCrop(x, y, x + nextWidth, y + nextHeight)
    }

    internal fun clockwise() = PhotoCrop(1f - bottom, left, 1f - top, right)

    private companion object { const val MIN_EDGE = .12f }
}
