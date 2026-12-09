package com.subplayer.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class M3uParserTest {

  @Test
  fun `parses channels with attributes`() {
    val m3u = """
      #EXTM3U
      #EXTINF:-1 tvg-name="CCTV1" group-title="央视" tvg-logo="http://x/logo.png",测试频道1
      http://127.0.0.1:18080/remote_test.mp4
      #EXTINF:-1 tvg-name="CCTV2" group-title="央视",测试频道2
      http://127.0.0.1:18080/remote_test.mp4
      #EXTINF:-1 group-title="本地",本地测试频道
      http://127.0.0.1:18080/remote_test.mp4
    """.trimIndent()

    val channels = M3uParser.parse(m3u)

    assertEquals(3, channels.size)
    assertEquals("测试频道1", channels[0].name)
    assertEquals("央视", channels[0].group)
    assertEquals("http://x/logo.png", channels[0].logo)
    assertEquals("http://127.0.0.1:18080/remote_test.mp4", channels[0].url)
    assertEquals("测试频道2", channels[1].name)
    assertEquals("央视", channels[1].group)
    assertEquals("本地", channels[2].group)
  }

  @Test
  fun `url without EXTINF uses last path segment as name`() {
    val m3u = "#EXTM3U\nhttp://host/path/channel.ts?token=abc"
    val channels = M3uParser.parse(m3u)
    assertEquals(1, channels.size)
    // Name derived from URL without the query string.
    assertEquals("channel.ts", channels[0].name)
  }

  @Test
  fun `blank and comment lines are skipped`() {
    val m3u = "#EXTM3U\n\n# a comment\n#EXTINF:-1,Test\nhttp://host/a.m3u8\n"
    val channels = M3uParser.parse(m3u)
    assertEquals(1, channels.size)
    assertEquals("Test", channels[0].name)
  }

  @Test
  fun `empty input yields empty list`() {
    assertTrue(M3uParser.parse("").isEmpty())
    assertTrue(M3uParser.parse("#EXTM3U\n").isEmpty())
  }
}
