package com.replica.app.player

import com.replica.app.ui.UiVideoFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 远程播放闭环的纯逻辑：播放队列序列化必须保真携带 streamUrl。 */
class RemotePlaybackTest {

    @Test
    fun `paths payload round trips local and remote items`() {
        val items = listOf(
            UiVideoFile(1, "/DCIM/a.mp4", "a.mp4", 10_000, 100),
            UiVideoFile(
                id = 2,
                path = "/dav/film.mkv",
                displayName = "film.mkv",
                durationMs = 0,
                sizeBytes = 999,
                streamUrl = "http://127.0.0.1:41234/stream?MARK=2",
            ),
        )
        val restored = PathsPayload.decode(PathsPayload.encode(items))
        assertEquals(2, restored.size)
        assertEquals("a.mp4", restored[0].displayName)
        assertNull(restored[0].streamUrl)
        assertEquals("film.mkv", restored[1].displayName)
        assertEquals("http://127.0.0.1:41234/stream?MARK=2", restored[1].streamUrl)
        assertEquals(999L, restored[1].sizeBytes)
    }

    @Test
    fun `legacy five field payload still decodes as local file`() {
        // 老版本本地文件只有 5 段，第 6 段 streamUrl 缺省必须为 null
        val restored = PathsPayload.decode("1|/a.mp4|a.mp4|1000|50")
        assertEquals(1, restored.size)
        assertEquals("a.mp4", restored[0].displayName)
        assertNull(restored[0].streamUrl)
    }

    @Test
    fun `stream url with field separator is rejected safely`() {
        // streamUrl 里理论上不会出现 | 和 ;;，真出现时也不该把队列解析错乱
        val restored = PathsPayload.decode("1|/a.mp4|a.mp4|0|0|http://h|extra")
        assertEquals(1, restored.size)
        assertTrue(restored[0].streamUrl!!.startsWith("http://h"))
    }

    @Test
    fun `empty payload yields empty queue`() {
        assertTrue(PathsPayload.decode(null).isEmpty())
        assertTrue(PathsPayload.decode("").isEmpty())
    }
}