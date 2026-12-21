package com.replica.core.network.lyrics

import org.junit.Assert.assertEquals
import org.junit.Test

class LrcLibClientTest {

    @Test
    fun `parse standard lrc with multiple timestamps`() {
        val lrc = """
            [00:00.00]Song title
            [00:01.50]First line
            [00:03.25]Second line
            [01:05.00]A minute in
        """.trimIndent()
        val lines = LrcLibClient.parse(lrc)
        assertEquals(4, lines.size)
        assertEquals(0L, lines[0].timeMs)
        assertEquals("Song title", lines[0].text)
        assertEquals(1_500L, lines[1].timeMs)
        assertEquals(3_250L, lines[2].timeMs)
        assertEquals(65_000L, lines[3].timeMs)
    }

    @Test
    fun `parse multiple timestamps on one line and colon fraction`() {
        val lines = LrcLibClient.parse("[00:10.00][00:20.00]Refrain\n[00:30:50]Colon frac")
        assertEquals(3, lines.size)
        assertEquals("Refrain", lines[0].text)
        assertEquals(10_000L, lines[0].timeMs)
        assertEquals(20_000L, lines[1].timeMs)
        assertEquals(30_500L, lines[2].timeMs)
    }

    @Test
    fun `parse skips non timed lines and sorts`() {
        val lines = LrcLibClient.parse("Plain text\n[00:05.00]Later\n[00:01.00]Earlier")
        assertEquals(2, lines.size)
        assertEquals("Earlier", lines[0].text)
        assertEquals("Later", lines[1].text)
    }
}
