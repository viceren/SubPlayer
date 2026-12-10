package com.subplayer.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class SidecarLyricsTest {

  @Test
  fun `candidate names prefer lrc then qrc then txt`() {
    assertEquals(
      listOf("Song.lrc", "Song.qrc", "Song.txt"),
      SidecarLyrics.candidateNames("Song.mp3"),
    )
  }

  @Test
  fun `candidate names handle dots in the stem`() {
    assertEquals(
      listOf("A.B.C.lrc", "A.B.C.qrc", "A.B.C.txt"),
      SidecarLyrics.candidateNames("A.B.C.flac"),
    )
  }

  @Test
  fun `no extension still yields candidates`() {
    assertEquals(listOf("Song.lrc"), SidecarLyrics.candidateNames("Song").take(1))
  }

  @Test
  fun `findFor picks same-stem lrc`() {
    val dir = Files.createTempDirectory("lyr").toFile()
    try {
      val audio = File(dir, "Song.mp3").apply { writeText("x") }
      File(dir, "Song.lrc").writeText("[00:01.00]hello")
      val found = SidecarLyrics.findFor(audio)
      assertEquals("Song.lrc", found?.name)
    } finally {
      dir.deleteRecursively()
    }
  }

  @Test
  fun `findFor falls back to language suffix and prefers shortest`() {
    val dir = Files.createTempDirectory("lyr2").toFile()
    try {
      val audio = File(dir, "Song.mp3").apply { writeText("x") }
      File(dir, "Song.zh-Hans.lrc").writeText("[00:01.00]zh")
      File(dir, "Song.zh.lrc").writeText("[00:01.00]z")
      val found = SidecarLyrics.findFor(audio)
      assertEquals("Song.zh.lrc", found?.name)
    } finally {
      dir.deleteRecursively()
    }
  }

  @Test
  fun `findFor returns null when nothing matches`() {
    val dir = Files.createTempDirectory("lyr3").toFile()
    try {
      val audio = File(dir, "Song.mp3").apply { writeText("x") }
      assertNull(SidecarLyrics.findFor(audio))
    } finally {
      dir.deleteRecursively()
    }
  }

  @Test
  fun `loadFor parses lrc content`() {
    val dir = Files.createTempDirectory("lyr4").toFile()
    try {
      val audio = File(dir, "Song.mp3").apply { writeText("x") }
      File(dir, "Song.lrc").writeText("[00:02.00]line one\n[00:04.00]line two")
      val lines = SidecarLyrics.loadFor(audio)
      assertEquals(2, lines.size)
      assertEquals("line one", lines[0].text)
    } finally {
      dir.deleteRecursively()
    }
  }

  @Test
  fun `parseAnyLyrics detects qrc`() {
    val qrc = "[0,100]<0,100,200>你<100,200,200>好"
    val lines = parseAnyLyrics(qrc)
    assertEquals(1, lines.size)
    assertEquals("你好", lines[0].text)
    assertTrue(lines[0].wordTimings.isNotEmpty())
  }

  @Test
  fun `parseAnyLyrics falls back for plain lrc`() {
    val lines = parseAnyLyrics("[00:01.00]hi")
    assertEquals(1, lines.size)
    assertEquals("hi", lines[0].text)
  }

  @Test
  fun `parseAnyLyrics returns empty for junk`() {
    assertTrue(parseAnyLyrics("not lyrics at all").isEmpty())
  }
}
