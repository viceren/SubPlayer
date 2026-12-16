package com.replica.core.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SrtWriterTest {

    private val segments = listOf(
        TranscriptionResult.Segment(0.0, 2.5, "  Hello world  "),
        TranscriptionResult.Segment(2.5, 5.125, "Second line"),
    )

    @Test
    fun `srt uses standard timestamps and trims text`() {
        val srt = SrtWriter.toSrt(segments)
        val lines = srt.trim().lines()
        assertEquals("1", lines[0])
        assertEquals("00:00:00,000 --> 00:00:02,500", lines[1])
        assertEquals("Hello world", lines[2])
        assertEquals("2", lines[4])
        assertEquals("00:00:02,500 --> 00:00:05,125", lines[5])
        assertEquals("Second line", lines[6])
    }

    @Test
    fun `bilingual mode appends translation under each line`() {
        val srt = SrtWriter.toSrt(segments, listOf("你好，世界", "第二行"), bilingual = true)
        assertTrue(srt.contains("Hello world\n你好，世界"))
        assertTrue(srt.contains("Second line\n第二行"))
    }

    @Test
    fun `mismatched translation count throws`() {
        val error = runCatching {
            SrtWriter.toSrt(segments, listOf("only one"), bilingual = true)
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }

    @Test
    fun `format time clamps negative and nan`() {
        assertEquals("00:00:00,000", SrtWriter.formatTime(-3.0))
        assertEquals("00:00:00,000", SrtWriter.formatTime(Double.NaN))
        assertEquals("01:02:03,004", SrtWriter.formatTime(3723.004))
    }

    @Test
    fun `suspicious segments detected`() {
        val bad = listOf(
            TranscriptionResult.Segment(0.0, 1.0, "ok"),
            TranscriptionResult.Segment(5.0, 5.0, "zero length"),
            TranscriptionResult.Segment(6.0, 4.0, "negative"),
            TranscriptionResult.Segment(0.0, 99.0, "too long"),
        )
        assertEquals(listOf(1, 2, 3), SrtWriter.suspiciousIndexes(bad))
    }

    @Test
    fun `merge bilingual pairs source and target`() {
        val merged = SrtWriter.mergeBilingual(segments, listOf("你好，世界", "第二行"))
        assertEquals(2, merged.size)
        assertEquals("Hello world" to "你好，世界", merged[0])
    }
}
