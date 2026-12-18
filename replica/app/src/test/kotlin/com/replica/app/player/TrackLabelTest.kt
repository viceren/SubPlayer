package com.replica.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import java.util.Locale
import org.junit.Test

class TrackLabelTest {

    @Test
    fun `audio label carries language codec and channels`() {
        assertEquals("英语 · E-AC-3 · 5.1 环绕", formatTrackLabel("en", 6, "e-ac-3", isText = false))
    }

    @Test
    fun `subtitle label omits channel count`() {
        assertEquals("中文 · SRT", formatTrackLabel("zh", 0, "srt", isText = true))
    }

    @Test
    fun `language only when no codec and no channels`() {
        assertEquals("默认", formatTrackLabel(null, 0, null, isText = false))
        assertEquals("日语", formatTrackLabel("ja", 0, null, isText = true))
    }

    @Test
    fun `unknown language tag falls back to raw tag`() {
        // Locale 无法解析的标签按原样显示，避免出现空白行
        assertEquals("xx", languageDisplayName("xx"))
        // "und"（未指定语言）与空值一样归为“默认”，这是有意的兜底
        assertEquals("默认", languageDisplayName("und"))
    }

    @Test
    fun `channel labels are chinese readable`() {
        assertEquals("单声道", channelLabel(1))
        assertEquals("立体声", channelLabel(2))
        assertEquals("5.1 环绕", channelLabel(6))
        assertEquals("7.1 环绕", channelLabel(8))
        assertEquals("4 声道", channelLabel(4))
    }

    @Test
    fun `off choice is flagged and not selected by default`() {
        val off = TrackChoice(-1, -1, "关闭字幕", selected = false, isText = true)
        assertTrue(off.isOffChoice)
        val track = TrackChoice(2, 0, "中文", selected = true, isText = true)
        assertFalse(track.isOffChoice)
        assertTrue(track.selected)
    }

    @Test
    fun `subtitle list always starts with off choice`() {
        val tracks = listOf(TrackChoice(0, 0, "中文", selected = true, isText = true))
        val withOff = withOffChoice(tracks)
        assertEquals(2, withOff.size)
        assertTrue(withOff.first().isOffChoice)
        assertEquals("关闭字幕", withOff.first().label)
    }

    @Test
    fun `labels stay chinese even when default locale is english`() {
        val original = Locale.getDefault()
        try {
            // CI 的 JVM 默认语区是 en；标签必须固定中文，不能漂移（CI #5 就是这么挂的）
            Locale.setDefault(Locale.ENGLISH)
            assertEquals("英语 · E-AC-3 · 5.1 环绕", formatTrackLabel("en", 6, "e-ac-3", isText = false))
            assertEquals("中文 · SRT", formatTrackLabel("zh", 0, "srt", isText = true))
            assertEquals("日语", languageDisplayName("ja"))
            assertEquals("默认", languageDisplayName(null))
        } finally {
            Locale.setDefault(original)
        }
    }
}
