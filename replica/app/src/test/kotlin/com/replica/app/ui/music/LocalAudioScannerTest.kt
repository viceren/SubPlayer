package com.replica.app.ui.music

import org.junit.Assert.assertEquals
import org.junit.Test

class LocalAudioScannerTest {

    @Test
    fun `format audio duration`() {
        assertEquals("0:00", formatAudioDuration(0))
        assertEquals("3:45", formatAudioDuration(225_000))
        assertEquals("12:30", formatAudioDuration(750_000))
    }
}
