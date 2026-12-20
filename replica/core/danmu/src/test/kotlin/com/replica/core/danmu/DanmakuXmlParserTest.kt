package com.replica.core.danmu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DanmakuXmlParserTest {

    @Test
    fun `parses bilibili style danmaku xml`() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <i>
              <d p="5.0,1,25,16777215,1700000000,0,abc,12345">第一条弹幕</d>
              <d p="12.5,5,18,16711680,1700000001,0,def,12346">顶部弹幕</d>
            </i>
        """.trimIndent()
        val list = DanmakuXmlParser.parse(xml)
        assertEquals(2, list.size)
        assertEquals(5.0, list[0].timeSec, 0.0001)
        assertEquals(1, list[0].type)
        assertEquals(25, list[0].fontSize)
        assertEquals(0xFFFFFF, list[0].color)
        assertEquals("第一条弹幕", list[0].text)
        assertEquals(12.5, list[1].timeSec, 0.0001)
        assertEquals(5, list[1].type)
        assertEquals(16711680, list[1].color)
    }

    @Test
    fun `skips malformed entries and blank text`() {
        val xml = """
            <i>
              <d p="bad,1,25,16777215">坏的</d>
              <d p="1.0,1,25,16777215">   </d>
              <d p="2.0,1,25,16777215,0,0,0,1">好的</d>
            </i>
        """.trimIndent()
        val list = DanmakuXmlParser.parse(xml)
        assertEquals(1, list.size)
        assertEquals("好的", list[0].text)
    }

    @Test
    fun `empty or invalid xml returns empty list`() {
        assertTrue(DanmakuXmlParser.parse("").isEmpty())
        assertTrue(DanmakuXmlParser.parse("not xml at all").isEmpty())
    }

    @Test
    fun `doctype is rejected to prevent xxe`() {
        val xml = """<!DOCTYPE i [<!ENTITY xxe SYSTEM "file:///etc/passwd">]><i><d p="1,1,25,1">&xxe;</d></i>"""
        val list = DanmakuXmlParser.parse(xml)
        assertTrue(list.isEmpty())
    }
}
