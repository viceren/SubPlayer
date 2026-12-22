package com.replica.app.ui.livecaption

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveCaptionPrefsTest {

    @Test
    fun `targets include original and major languages`() {
        val codes = LiveCaptionPrefs.TARGETS.map { it.first }
        assertEquals(listOf("orig", "zh", "en", "ja"), codes)
        assertTrue(LiveCaptionPrefs.TARGETS.all { it.second.isNotBlank() })
    }
}
