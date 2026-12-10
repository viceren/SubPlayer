package com.subplayer.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsParserTest {

  @Test
  fun `parses standard lrc with multiple timestamps`() {
    val lrc = """
      [ti:Test]
      [00:12.50]第一行
      [00:15.00][00:30.00]重复行
      [01:05.5]带小数
    """.trimIndent()
    val lines = parseLrc(lrc)
    assertEquals(4, lines.size)
    assertEquals(12_500L, lines[0].timeMs)
    assertEquals("第一行", lines[0].text)
    assertEquals(listOf(15_000L, 30_000L), lines.map { it.timeMs }.subList(1, 3))
    assertEquals(65_500L, lines[3].timeMs)
  }

  @Test
  fun `lrc supports colon fraction and offset tags are ignored`() {
    val lines = parseLrc("[00:01:25]hi\n[offset:500]")
    assertEquals(1, lines.size)
    assertEquals(1_250L, lines[0].timeMs)
  }

  @Test
  fun `qrc word timings and display text`() {
    val qrc = "[0,100]<0,100,200>你<100,300,200>好<300,500,200>世<500,700,200>界"
    val lines = parseQrc(qrc)
    assertEquals(1, lines.size)
    assertEquals("你好世界", lines[0].text)
    assertEquals(4, lines[0].wordTimings.size)
    assertEquals(0 to 0L, lines[0].wordTimings[0])
    assertEquals(1 to 100L, lines[0].wordTimings[1])
  }

  @Test
  fun `bilingual merge pairs nearest lines`() {
    val zh = listOf(LyricLine(1000, "你好"), LyricLine(3000, "世界"))
    val en = listOf(LyricLine(1100, "hello"), LyricLine(9000, "far away"))
    val merged = mergeBilingual(zh, en)
    assertEquals("你好\nhello", merged[0].text)
    assertEquals("世界", merged[1].text)
  }

  @Test
  fun `active lyric picks most recent cue`() {
    val lines = listOf(LyricLine(1000, "a"), LyricLine(2000, "b"), LyricLine(3000, "c"))
    assertNull(activeLyric(lines, 500))
    assertEquals("a", activeLyric(lines, 1500)?.text)
    assertEquals("c", activeLyric(lines, 9999)?.text)
  }

  @Test
  fun `empty input yields empty lists`() {
    assertTrue(parseLrc("").isEmpty())
    assertTrue(parseQrc("[ti:x]").isEmpty())
  }
}
