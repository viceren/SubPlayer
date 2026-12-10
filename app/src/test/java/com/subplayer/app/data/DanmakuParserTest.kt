package com.subplayer.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DanmakuParserTest {

  @Test
  fun `parses bilibili xml with time and color`() {
    val xml = """
      <?xml version="1.0" encoding="UTF-8"?>
      <i>
        <d p="1.000,1,25,16711680,0,0,0,0">第一条弹幕</d>
        <d p="3.500,1,25,255,0,0,0,0">第二条弹幕</d>
        <d p="5.000,1,25,16777215,0,0,0,0">第三条弹幕</d>
      </i>
    """.trimIndent()

    val items = DanmakuParser.parseXml(xml)

    assertEquals(3, items.size)
    assertEquals(1000L, items[0].timeMs)
    assertEquals("第一条弹幕", items[0].text)
    // 16711680 = 0xFF0000 (red) in RGB, OR-ed with alpha -> 0xFFFF0000
    assertEquals(0xFFFF0000.toInt(), items[0].color)
    assertEquals(3500L, items[1].timeMs)
    assertEquals(0xFF0000FF.toInt(), items[1].color)
  }

  @Test
  fun `parses json array`() {
    val json = """[{"time":2.5,"text":"hello","color":16777215},{"time":4.0,"text":"world"}]"""
    val items = DanmakuParser.parseJson(json)
    assertEquals(2, items.size)
    assertEquals(2500L, items[0].timeMs)
    assertEquals("hello", items[0].text)
    assertEquals("world", items[1].text)
  }

  @Test
  fun `auto-detects format by first char`() {
    assertTrue(DanmakuParser.parse("<i></i>").isEmpty())
    assertTrue(DanmakuParser.parse("[]").isEmpty())
    assertTrue(DanmakuParser.parse("not a danmaku format").isEmpty())
  }

  @Test
  fun `decodes xml entities`() {
    val xml = """<i><d p="1,1,25,16777215,0,0,0,0">a &lt; b &amp; c</d></i>"""
    val items = DanmakuParser.parseXml(xml)
    assertEquals("a < b & c", items[0].text)
  }

  @Test
  fun `parses bilibili type codes scroll top bottom`() {
    val xml = """
      <i>
        <d p="1,1,25,16777215,0,0,0,0">scroll</d>
        <d p="2,5,25,16777215,0,0,0,0">top</d>
        <d p="3,4,25,16777215,0,0,0,0">bottom</d>
      </i>
    """.trimIndent()
    val items = DanmakuParser.parseXml(xml)
    assertEquals(1, items[0].type)
    assertEquals(5, items[1].type)
    assertTrue(items[1].isTop)
    assertEquals(4, items[2].type)
    assertTrue(items[2].isBottom)
  }

  @Test
  fun `json type field is parsed`() {
    val json = """[{"time":1,"text":"t","type":5},{"time":2,"text":"b","mode":4}]"""
    val items = DanmakuParser.parseJson(json)
    assertTrue(items[0].isTop)
    assertTrue(items[1].isBottom)
  }
}
