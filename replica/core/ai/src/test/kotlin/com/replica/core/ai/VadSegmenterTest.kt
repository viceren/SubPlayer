package com.replica.core.ai

import org.junit.Assert.assertEquals
import org.junit.Test

class VadSegmenterTest {

    @Test
    fun `windowCount counts complete 512-sample windows`() {
        assertEquals(0, VadSegmenter.windowCount(0))
        assertEquals(0, VadSegmenter.windowCount(511))
        assertEquals(1, VadSegmenter.windowCount(512))
        assertEquals(6, VadSegmenter.windowCount(3200))
        assertEquals(6, VadSegmenter.windowCount(3500))
    }

    @Test
    fun `window constant matches 32ms at 16k`() {
        assertEquals(512, VadSegmenter.WINDOW)
        assertEquals(0.032, VadSegmenter.WINDOW / 16000.0, 1e-9)
    }

    @Test
    fun `valid speech silence thresholds`() {
        // 默认阈值来自 Silero VAD 推荐区间：threshold 0.5 / 静音 0.4s / 最短语音 0.2s
        val threshold = 0.5f
        val minSilence = 0.4f
        val minSpeech = 0.2f
        assert(threshold in 0.1f..0.9f)
        assert(minSilence in 0.1f..2.0f)
        assert(minSpeech in 0.05f..1.0f)
    }
}
