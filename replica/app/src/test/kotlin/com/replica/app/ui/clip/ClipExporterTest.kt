package com.replica.app.ui.clip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipExporterTest {

    @Test
    fun `in range includes boundaries`() {
        assertTrue(ClipExporter.inRange(1_000_000, 1_000_000, 5_000_000))
        assertTrue(ClipExporter.inRange(5_000_000, 1_000_000, 5_000_000))
        assertFalse(ClipExporter.inRange(999_999, 1_000_000, 5_000_000))
        assertFalse(ClipExporter.inRange(5_000_001, 1_000_000, 5_000_000))
    }

    @Test
    fun `relative pts clamps to zero for early samples`() {
        assertEquals(0L, ClipExporter.relativePts(500_000, 1_000_000))
        assertEquals(2_000_000L, ClipExporter.relativePts(3_000_000, 1_000_000))
    }
}
