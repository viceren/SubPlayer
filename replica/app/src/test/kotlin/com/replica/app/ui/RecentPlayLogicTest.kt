package com.replica.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 最近播放关联的纯逻辑（[enrichRecent] 被 RecentPlayViewModel 直接使用）。 */
class RecentPlayLogicTest {

    private fun rows() = listOf(
        RecentSource("/a.mp4", "a.mp4", 100),
        RecentSource("/b.mp4", "b.mp4", 300),
    )

    @Test
    fun `recent rows sort by last played descending`() {
        val files = listOf(
            UiVideoFile(1, "/a.mp4", "a.mp4", 10_000, 100),
            UiVideoFile(2, "/b.mp4", "b.mp4", 20_000, 200),
        )
        val out = enrichRecent(rows(), files)
        assertEquals(listOf("/b.mp4", "/a.mp4"), out.map { it.sourceUri })
    }

    @Test
    fun `recent row whose file no longer exists stays visible but not playable`() {
        val files = listOf(UiVideoFile(1, "/a.mp4", "a.mp4", 10_000, 100))
        val input = listOf(
            RecentSource("/gone.mp4", "gone.mp4", 500),
            RecentSource("/a.mp4", "a.mp4", 100),
        )
        val out = enrichRecent(input, files)
        assertEquals(2, out.size)
        assertNull(out.first().file)
        assertEquals("gone.mp4", out.first().title)
        assertEquals("a.mp4", out.last().file?.displayName)
    }

    @Test
    fun `title prefers current MediaStore display name over saved title`() {
        val files = listOf(UiVideoFile(1, "/a.mp4", "renamed.mp4", 10_000, 100))
        val input = listOf(RecentSource("/a.mp4", "old-name.mp4", 100))
        val out = enrichRecent(input, files)
        assertEquals("renamed.mp4", out.first().title)
    }

    @Test
    fun `empty recent yields empty list`() {
        assertTrue(enrichRecent(emptyList(), listOf(UiVideoFile(1, "/a.mp4", "a.mp4", 1, 1))).isEmpty())
    }
}