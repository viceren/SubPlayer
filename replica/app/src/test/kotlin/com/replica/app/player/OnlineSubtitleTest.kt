package com.replica.app.player

import com.replica.core.subtitle.SubtitleFile
import com.replica.core.subtitle.SubtitleFormat
import com.replica.core.subtitle.SubtitleResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 在线字幕检索的纯逻辑：
 * - 字幕格式 → ExoPlayer MIME 的映射（只挂 Media3 能解析的）
 * - 用文件名推检索关键词
 */
class OnlineSubtitleTest {

    @Test
    fun `subtitle format maps to exoplayer mime`() {
        assertEquals("application/x-subrip", subtitleMimeType(SubtitleFormat.SRT))
        assertEquals("text/x-ssa", subtitleMimeType(SubtitleFormat.SSA))
        assertEquals("text/x-ssa", subtitleMimeType(SubtitleFormat.ASS))
        assertEquals("text/vtt", subtitleMimeType(SubtitleFormat.VTT))
        // UNKNOWN 不挂载，避免 ExoPlayer 解析失败
        assertNull(subtitleMimeType(SubtitleFormat.UNKNOWN))
    }

    @Test
    fun `file name is turned into a searchable title`() {
        assertEquals("流浪地球", searchTitleFromFileName("流浪地球.mp4"))
        assertEquals("The Matrix 1999", searchTitleFromFileName("The.Matrix.1999.mkv"))
        assertEquals("My Movie", searchTitleFromFileName("My_Movie.mp4"))
        // 没有扩展名时保留原名
        assertEquals("无名文件", searchTitleFromFileName("无名文件"))
    }

    @Test
    fun `multiple separators collapse into single spaces`() {
        assertEquals("A B", searchTitleFromFileName("A__..__B.mp4"))
        assertEquals("A B", searchTitleFromFileName("A   B .mp4"))
    }

    @Test
    fun `imdb id is extracted from title with tt prefix`() {
        assertEquals("tt0816692", imdbIdFromTitle("Interstellar.2014.tt0816692.mkv"))
        assertEquals("tt0111161", imdbIdFromTitle("The Shawshank Redemption tt0111161"))
        // 必须保留 tt 前缀且至少 7 位
        assertNull(imdbIdFromTitle("Interstellar 2014"))
        assertNull(imdbIdFromTitle("tt123"))
    }
}
