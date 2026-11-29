package com.example.profile

import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Pure geometry helper for WhatsApp-style 1:1 circular-masked profile photo cropping.
 */
object AvatarCropMath {

    data class PanOffset(val x: Float, val y: Float)

    data class SquareCropRect(
        val left: Int,
        val top: Int,
        val width: Int,
        val height: Int
    )

    fun baseScale(imageWidth: Int, imageHeight: Int, viewportSizePx: Float): Float {
        if (imageWidth <= 0 || imageHeight <= 0 || viewportSizePx <= 0f) return 1f
        return max(
            viewportSizePx / imageWidth.toFloat(),
            viewportSizePx / imageHeight.toFloat()
        )
    }

    fun maxPanBounds(
        imageWidth: Int,
        imageHeight: Int,
        viewportSizePx: Float,
        zoom: Float
    ): PanOffset {
        if (imageWidth <= 0 || imageHeight <= 0 || viewportSizePx <= 0f) return PanOffset(0f, 0f)
        val clampedZoom = zoom.coerceIn(1f, 4f)
        val scale = baseScale(imageWidth, imageHeight, viewportSizePx) * clampedZoom
        val scaledW = imageWidth * scale
        val scaledH = imageHeight * scale
        val maxX = ((scaledW - viewportSizePx) / 2f).coerceAtLeast(0f)
        val maxY = ((scaledH - viewportSizePx) / 2f).coerceAtLeast(0f)
        return PanOffset(maxX, maxY)
    }

    fun clampPan(
        offsetX: Float,
        offsetY: Float,
        imageWidth: Int,
        imageHeight: Int,
        viewportSizePx: Float,
        zoom: Float
    ): PanOffset {
        val bounds = maxPanBounds(imageWidth, imageHeight, viewportSizePx, zoom)
        return PanOffset(
            x = offsetX.coerceIn(-bounds.x, bounds.x),
            y = offsetY.coerceIn(-bounds.y, bounds.y)
        )
    }

    fun computeSquareCropRect(
        imageWidth: Int,
        imageHeight: Int,
        viewportSizePx: Float,
        zoom: Float,
        offsetX: Float,
        offsetY: Float
    ): SquareCropRect {
        if (imageWidth <= 0 || imageHeight <= 0) {
            return SquareCropRect(0, 0, 1, 1)
        }
        val minImgSide = minOf(imageWidth, imageHeight)
        if (viewportSizePx <= 0f) {
            val left = (imageWidth - minImgSide) / 2
            val top = (imageHeight - minImgSide) / 2
            return SquareCropRect(left, top, minImgSide, minImgSide)
        }

        val clampedZoom = zoom.coerceIn(1f, 4f)
        val clampedOffset = clampPan(
            offsetX = offsetX,
            offsetY = offsetY,
            imageWidth = imageWidth,
            imageHeight = imageHeight,
            viewportSizePx = viewportSizePx,
            zoom = clampedZoom
        )
        val totalScale = baseScale(imageWidth, imageHeight, viewportSizePx) * clampedZoom
        val cropSideFloat = (viewportSizePx / totalScale).coerceIn(1f, minImgSide.toFloat())
        val cropSide = cropSideFloat.roundToInt().coerceIn(1, minImgSide)

        val centerX = imageWidth / 2f - clampedOffset.x / totalScale
        val centerY = imageHeight / 2f - clampedOffset.y / totalScale

        val left = (centerX - cropSide / 2f).roundToInt().coerceIn(0, imageWidth - cropSide)
        val top = (centerY - cropSide / 2f).roundToInt().coerceIn(0, imageHeight - cropSide)
        return SquareCropRect(
            left = left,
            top = top,
            width = cropSide,
            height = cropSide
        )
    }
}
