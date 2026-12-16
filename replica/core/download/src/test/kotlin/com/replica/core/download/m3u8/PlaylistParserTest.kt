package com.replica.core.download.m3u8

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistParserTest {

    @Test
    fun `media playlist parses segments durations and order`() {
        val text = """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXT-X-TARGETDURATION:10
            #EXT-X-MEDIA-SEQUENCE:5
            #EXTINF:9.9,
            seg-005.ts
            #EXTINF:8.3,title here
            seg-006.ts
            #EXT-X-ENDLIST
        """.trimIndent()

        val playlist = PlaylistParser.parse(text)

        assertEquals(PlaylistKind.MEDIA, playlist.kind)
        assertEquals(3, playlist.version)
        assertEquals(10, playlist.targetDuration)
        assertEquals(5L, playlist.mediaSequence)
        assertEquals(2, playlist.segments.size)
        assertEquals("seg-005.ts", playlist.segments[0].uri)
        assertEquals(9.9, playlist.segments[0].durationSeconds!!, 0.001)
        assertEquals("seg-006.ts", playlist.segments[1].uri)
        assertEquals("title here", playlist.segments[1].title)
        assertTrue(playlist.hasEndList)
    }

    @Test
    fun `master playlist parses variants sorted by bandwidth`() {
        val text = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360,CODECS="avc1.4d401e,mp4a.40.2"
            low/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=3000000,RESOLUTION=1920x1080,CODECS="avc1.640028,mp4a.40.2"
            high/index.m3u8
        """.trimIndent()

        val playlist = PlaylistParser.parse(text)

        assertEquals(PlaylistKind.MASTER, playlist.kind)
        assertEquals(2, playlist.variants.size)
        val best = playlist.variants.maxByOrNull { it.bandwidth ?: 0L }
        assertEquals("high/index.m3u8", best!!.uri)
        assertEquals("1920x1080", best.resolution)
        assertEquals("avc1.640028,mp4a.40.2", best.codecs)
    }

    @Test
    fun `missing header throws`() {
        val error = runCatching { PlaylistParser.parse("#EXTINF:1,\nx.ts") }.exceptionOrNull()
        assertTrue(error is MalformedPlaylistException)
    }

    @Test
    fun `encrypted and unknown tags do not break parsing`() {
        val text = """
            #EXTM3U
            #EXT-X-UNKNOWN-TAG:whatever
            #EXT-X-KEY:METHOD=AES-128,URI="https://cdn.example/key"
            #EXTINF:4.0,
            a.ts
            #EXT-X-KEY:METHOD=NONE
            #EXTINF:4.0,
            b.ts
        """.trimIndent()

        val playlist = PlaylistParser.parse(text)
        assertEquals(2, playlist.segments.size)
        assertEquals(2, playlist.encryptionKeys.size)
        assertEquals("AES-128", playlist.encryptionKeys[0].method)
        assertEquals("https://cdn.example/key", playlist.encryptionKeys[0].uri)
        assertEquals("NONE", playlist.encryptionKeys[1].method)
        assertFalse(playlist.hasEndList)
    }

    @Test
    fun `empty playlist throws`() {
        assertTrue(runCatching { PlaylistParser.parse("") }.exceptionOrNull() is MalformedPlaylistException)
    }

    @Test
    fun `init segment map is parsed`() {
        val text = """
            #EXTM3U
            #EXT-X-MAP:URI="init.mp4"
            #EXTINF:2.0,
            1.m4s
        """.trimIndent()

        val playlist = PlaylistParser.parse(text)
        assertEquals("init.mp4", playlist.initMap?.uri)
        assertNull(playlist.segments[0].byteRange)
    }
}
