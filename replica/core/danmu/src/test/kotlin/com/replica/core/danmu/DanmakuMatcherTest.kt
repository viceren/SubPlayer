package com.replica.core.danmu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DanmakuMatcherTest {

    private fun ep(id: Long, anime: String, title: String, number: Int?) =
        DanmakuEpisode(1, id, anime, title, number)

    @Test
    fun `extract search title strips noise and episode marks`() {
        assertEquals(
            "进击的巨人",
            DanmakuMatcher.extractSearchTitle("[字幕组] 进击的巨人 S04E16 1080p HEVC.mkv"),
        )
        assertEquals("鬼灭之刃", DanmakuMatcher.extractSearchTitle("鬼灭之刃 第 24 话 [1080P].mp4"))
    }

    @Test
    fun `extract episode number handles common patterns`() {
        assertEquals(16, DanmakuMatcher.extractEpisodeNumber("Attack.on.Titan.S04E16.1080p.mkv"))
        assertEquals(24, DanmakuMatcher.extractEpisodeNumber("鬼灭之刃 第24话.mp4"))
        assertEquals(2, DanmakuMatcher.extractEpisodeNumber("[组] 某番 - 02 [1080p].mkv"))
        assertNull(DanmakuMatcher.extractEpisodeNumber("Movie.mkv"))
    }

    @Test
    fun `best match prefers title and episode agreement`() {
        val episodes = listOf(
            ep(100, "进击的巨人", "第 16 话", 16),
            ep(101, "进击的巨人", "第 15 话", 15),
            ep(200, "别的作品", "第 16 话", 16),
        )
        val match = DanmakuMatcher.bestMatch(episodes, "[组] 进击的巨人 S04E16 1080p.mkv")
        assertEquals(100L, match?.episode?.episodeId)
        assertEquals(0.9f, match?.confidence)
    }

    @Test
    fun `best match with no episodes returns null`() {
        assertNull(DanmakuMatcher.bestMatch(emptyList(), "any.mkv"))
    }
}
