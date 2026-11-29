package com.example

import com.example.profile.AvatarCropMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AvatarCropMathTest {

    @Test
    fun `landscape image at 1x zoom crops centered square of full height`() {
        val rect = AvatarCropMath.computeSquareCropRect(
            imageWidth = 1600,
            imageHeight = 900,
            viewportSizePx = 900f,
            zoom = 1f,
            offsetX = 0f,
            offsetY = 0f
        )
        assertEquals(900, rect.width)
        assertEquals(900, rect.height)
        assertEquals(350, rect.left)
        assertEquals(0, rect.top)
    }

    @Test
    fun `portrait image at 1x zoom crops centered square of full width`() {
        val rect = AvatarCropMath.computeSquareCropRect(
            imageWidth = 800,
            imageHeight = 1400,
            viewportSizePx = 800f,
            zoom = 1f,
            offsetX = 0f,
            offsetY = 0f
        )
        assertEquals(800, rect.width)
        assertEquals(800, rect.height)
        assertEquals(0, rect.left)
        assertEquals(300, rect.top)
    }

    @Test
    fun `2x zoom halves crop side and stays centered`() {
        val rect = AvatarCropMath.computeSquareCropRect(
            imageWidth = 1000,
            imageHeight = 1000,
            viewportSizePx = 500f,
            zoom = 2f,
            offsetX = 0f,
            offsetY = 0f
        )
        assertEquals(500, rect.width)
        assertEquals(500, rect.height)
        assertEquals(250, rect.left)
        assertEquals(250, rect.top)
    }

    @Test
    fun `extreme pan clamps strictly inside image bounds`() {
        val clamped = AvatarCropMath.clampPan(
            offsetX = 5000f,
            offsetY = -5000f,
            imageWidth = 1200,
            imageHeight = 800,
            viewportSizePx = 400f,
            zoom = 1f
        )
        // baseScale = 400 / 800 = 0.5 -> scaledW = 600, maxX = (600 - 400) / 2 = 100; scaledH = 400, maxY = 0
        assertEquals(100f, clamped.x, 0.01f)
        assertEquals(0f, clamped.y, 0.01f)

        val rect = AvatarCropMath.computeSquareCropRect(
            imageWidth = 1200,
            imageHeight = 800,
            viewportSizePx = 400f,
            zoom = 1f,
            offsetX = 5000f,
            offsetY = -5000f
        )
        assertTrue(rect.left >= 0)
        assertTrue(rect.top >= 0)
        assertTrue(rect.left + rect.width <= 1200)
        assertTrue(rect.top + rect.height <= 800)
        assertEquals(0, rect.left)
        assertEquals(800, rect.width)
    }
}
