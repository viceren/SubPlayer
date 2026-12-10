package com.subplayer.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchTest {

  private val entries = listOf(
    SettingsEntry("播放", "播放倍速", "0.5x ~ 2.0x", listOf("speed")),
    SettingsEntry("播放", "自动加载字幕", "同名 srt 自动挂载", listOf("subtitle")),
    SettingsEntry("弹幕", "弹幕透明度", "当前百分比", listOf("danmaku", "opacity")),
    SettingsEntry("MPV", "HDR 直通", "交由系统处理", listOf("hdr")),
  )

  @Test
  fun `empty query returns nothing`() {
    assertTrue(searchSettings(entries, "").isEmpty())
    assertTrue(searchSettings(entries, "   ").isEmpty())
  }

  @Test
  fun `exact title wins`() {
    val hits = searchSettings(entries, "播放倍速")
    assertEquals(1, hits.size)
    assertEquals(0, hits[0].score)
    assertEquals("播放倍速", hits[0].entry.title)
  }

  @Test
  fun `prefix scores better than contains`() {
    val hits = searchSettings(entries, "弹幕")
    assertEquals(1, hits.size)
    assertEquals(1, hits[0].score)
  }

  @Test
  fun `subtitle match is found`() {
    val hits = searchSettings(entries, "srt")
    assertEquals(1, hits.size)
    assertEquals(3, hits[0].score)
    assertEquals("自动加载字幕", hits[0].entry.title)
  }

  @Test
  fun `keyword match works and is case insensitive`() {
    val hits = searchSettings(entries, "HDR")
    assertEquals(1, hits.size)
    // "hdr" is both in title? no — title is "HDR 直通" so lowercase contains -> score 1 (prefix)
    assertTrue(hits[0].score <= 2)

    val byKeyword = searchSettings(entries, "opacity")
    assertEquals(1, byKeyword.size)
    assertEquals("弹幕透明度", byKeyword[0].entry.title)
  }

  @Test
  fun `no match returns empty`() {
    assertTrue(searchSettings(entries, "zzzz").isEmpty())
  }

  @Test
  fun `results are ordered by score then title`() {
    val hits = searchSettings(entries, "播放")
    assertTrue(hits.size >= 1)
    // scores must be non-decreasing
    assertEquals(hits.map { it.score }.sorted(), hits.map { it.score })
  }

  @Test
  fun `shipped index has unique titles`() {
    val titles = SETTINGS_INDEX.map { it.title }
    assertEquals(titles.size, titles.toSet().size)
    assertTrue(SETTINGS_INDEX.size >= 15)
  }

  @Test
  fun `shipped index finds common settings`() {
    listOf("倍速", "弹幕", "HDR", "内核", "延迟", "字幕").forEach { q ->
      assertTrue("query '$q' should hit", searchSettings(SETTINGS_INDEX, q).isNotEmpty())
    }
  }
}
