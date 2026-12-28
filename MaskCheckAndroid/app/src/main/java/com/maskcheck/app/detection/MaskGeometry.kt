package com.maskcheck.app.detection

import android.graphics.RectF

object MaskGeometry {
    /** Expands a normalized face box so the crop includes cheeks and chin. */
    fun paddedFaceBox(box: RectF, factor: Float = 0.25f): RectF {
        val padX = box.width() * factor
        val padY = box.height() * factor
        return RectF(
            (box.left - padX).coerceIn(0f, 1f),
            (box.top - padY).coerceIn(0f, 1f),
            (box.right + padX).coerceIn(0f, 1f),
            (box.bottom + padY).coerceIn(0f, 1f),
        )
    }

    /**
     * Maps a normalized box in the upright analysis image into a view that
     * center-crops the image to fill (same as PreviewView FILL_CENTER).
     * The front-camera preview is drawn mirrored, so X is mirrored here too.
     */
    fun previewRect(
        box: RectF,
        imageWidth: Int,
        imageHeight: Int,
        viewWidth: Float,
        viewHeight: Float,
        mirrorX: Boolean = true,
    ): RectF {
        if (imageWidth <= 0 || imageHeight <= 0 || viewWidth <= 0f || viewHeight <= 0f) {
            return RectF()
        }
        val scale = maxOf(viewWidth / imageWidth, viewHeight / imageHeight)
        val scaledWidth = imageWidth * scale
        val scaledHeight = imageHeight * scale
        val xOffset = (viewWidth - scaledWidth) / 2f
        val yOffset = (viewHeight - scaledHeight) / 2f

        var left = box.left * scaledWidth + xOffset
        val top = box.top * scaledHeight + yOffset
        val width = box.width() * scaledWidth
        val height = box.height() * scaledHeight
        if (mirrorX) {
            left = viewWidth - (left + width)
        }
        return RectF(left, top, left + width, top + height)
    }
}
