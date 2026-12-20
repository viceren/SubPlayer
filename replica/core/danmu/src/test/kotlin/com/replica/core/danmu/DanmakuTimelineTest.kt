package com.replica.core.danmu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DanmakuTimelineTest {

    private fun d(time: Double, text: String, type: Int = 1) =
        Danmaku(time, type, 25, 0xFFFFFF, text)

    @Test
    fun `only danmaku within window are active`() {
        val list = listOf(d(1.0, "a"), d(5.0, "b"), d(20.0, "c"))
        val active = DanmakuTimeline.active(list, timeSec = 6.0, windowSec = 8.0)
        assertEquals(2, active.size)
        assertEquals("a", active[0].danmaku.text)
        assertEquals("b", active[1].danmaku.text)
    }

    @Test
    fun `progress grows from zero to one`() {
        val list = listOf(d(10.0, "x"))
        val at0 = DanmakuTimeline.active(list, timeSec = 10.0, windowSec = 8.0)
        assertEquals(0f, at0[0].progress, 0.001f)
        val at4 = DanmakuTimeline.active(list, timeSec = 14.0, windowSec = 8.0)
        assertEquals(0.5f, at4[0].progress, 0.001f)
    }

    @Test
    fun `scroll danmaku are distributed across tracks`() {
        val list = (0 until 10).map { d(1.0 + it * 0.01, "d$it") }
        val active = DanmakuTimeline.active(list, timeSec = 2.0, windowSec = 8.0, trackCount = 4)
        assertEquals(10, active.size)
        // 轨道应覆盖 0..3 并循环
        assertTrue(active.map { it.track }.containsAll(listOf(0, 1, 2, 3)))
    }

    @Test
    fun `fixed top and bottom danmaku use fixed tracks`() {
        val list = listOf(d(1.0, "top", type = 5), d(1.0, "bottom", type = 4))
        val active = DanmakuTimeline.active(list, timeSec = 2.0, trackCount = 8)
        assertEquals(5, active.first { it.danmaku.text == "top" }.track)
        assertEquals(4, active.first { it.danmaku.text == "bottom" }.track)
    }

    @Test
    fun `empty input returns empty`() {
        assertTrue(DanmakuTimeline.active(emptyList(), 5.0).isEmpty())
    }
}
