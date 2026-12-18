package com.replica.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 播放器手势的纯逻辑：缩放钳制、HUD 文案、竖滑映射。 */
class GestureHudTest {

    @Test
    fun `zoom text trims trailing zero`() {
        assertEquals("1x", gestureHudText(1.0f))
        assertEquals("1.5x", gestureHudText(1.5f))
        assertEquals("1.25x", gestureHudText(1.25f))
        assertEquals("2x", gestureHudText(2.0f))
    }

    @Test
    fun `percent text rounds to whole numbers`() {
        assertEquals("0%", percentText(0f))
        assertEquals("50%", percentText(0.5f))
        assertEquals("100%", percentText(1f))
        assertEquals("60%", percentText(0.6f))
    }

    @Test
    fun `zoom factor is applied to current scale and clamped below min`() {
        // 已经是 1.0 时再缩小，不低于 1.0（避免画面比原尺寸还小）
        val result = nextZoom(currentScale = 1.0f, pointerDistance = 80f, previousDistance = 100f)
        assertEquals(1.0f, result, 0.001f)
    }

    @Test
    fun `zoom factor enlarges when fingers spread`() {
        val result = nextZoom(currentScale = 1.0f, pointerDistance = 160f, previousDistance = 100f)
        assertEquals(1.6f, result, 0.001f)
    }

    @Test
    fun `zoom factor clamps at max`() {
        val result = nextZoom(currentScale = 3.9f, pointerDistance = 400f, previousDistance = 100f)
        assertEquals(PlaybackGateway.MAX_ZOOM, result, 0.001f)
        assertTrue(result <= PlaybackGateway.MAX_ZOOM)
    }

    @Test
    fun `zero previous distance leaves scale untouched`() {
        assertEquals(1.5f, nextZoom(1.5f, 100f, 0f), 0.001f)
    }

    @Test
    fun `vertical drag maps to zero at bottom and one at top`() {
        assertEquals(0f, dragFractionToTarget(startY = 1000f, currentY = 1900f, height = 1800f))
        assertEquals(1f, dragFractionToTarget(startY = 1000f, currentY = 100f, height = 1800f))
        assertEquals(0.5f, dragFractionToTarget(startY = 1000f, currentY = 1000f, height = 1800f))
    }

    @Test
    fun `vertical drag clamps beyond edges`() {
        assertEquals(1f, dragFractionToTarget(startY = 500f, currentY = -500f, height = 1800f))
        assertEquals(0f, dragFractionToTarget(startY = 1500f, currentY = 4000f, height = 1800f))
    }
}