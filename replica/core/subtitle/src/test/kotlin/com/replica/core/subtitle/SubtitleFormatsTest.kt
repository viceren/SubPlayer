package com.replica.core.subtitle

import org.junit.Assert.assertEquals
import org.junit.Test

class SubtitleFormatsTest {

    @Test
    fun `language codes fold to canonical`() {
        assertEquals("zh", SubtitleFormats.normalizeLanguage("zh-CN"))
        assertEquals("zh", SubtitleFormats.normalizeLanguage("ZH-Hans"))
        assertEquals("zh", SubtitleFormats.normalizeLanguage("zho"))
        assertEquals("ja", SubtitleFormats.normalizeLanguage("jpn"))
        assertEquals("en", SubtitleFormats.normalizeLanguage("English"))
        assertEquals("fr", SubtitleFormats.normalizeLanguage("fr-FR"))
    }

    @Test
    fun `format from file name`() {
        assertEquals(SubtitleFormat.SRT, SubtitleFormats.fromFileName("Movie.2024.zh.srt"))
        assertEquals(SubtitleFormat.ASS, SubtitleFormats.fromFileName("ass/style.ass"))
        assertEquals(SubtitleFormat.VTT, SubtitleFormats.fromFileName("a.vtt"))
        assertEquals(SubtitleFormat.UNKNOWN, SubtitleFormats.fromFileName("noext"))
    }
}
