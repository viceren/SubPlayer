package com.subplayer.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MpvConfigEditorTest {

  private fun parseLines(content: String): List<MpvConfigLine> =
    MpvConfigEditor.parseForTest(content)

  @Test
  fun `classifies comments blanks and settings`() {
    // No trailing newline: "# c" / "hwdec=.." / "" / "vo=gpu" = 4 lines.
    val lines = parseLines("# comment\nhwdec=auto-safe\n\nvo=gpu")
    assertEquals(4, lines.size)
    assertTrue(lines[0] is MpvConfigLine.Raw)
    assertTrue(lines[1] is MpvConfigLine.Setting)
    assertEquals("hwdec", (lines[1] as MpvConfigLine.Setting).key)
    assertEquals("auto-safe", (lines[1] as MpvConfigLine.Setting).value)
    assertTrue(lines[2] is MpvConfigLine.Raw)
    assertTrue(lines[3] is MpvConfigLine.Setting)
  }

  @Test
  fun `preserves raw text for round-trip`() {
    val original = "  # spaced comment  \nhwdec=auto-safe\n\nvo=gpu"
    val lines = parseLines(original)
    val raw = (lines[1] as MpvConfigLine.Setting).raw
    assertEquals("hwdec=auto-safe", raw)
    assertEquals("  # spaced comment  ", (lines[0] as MpvConfigLine.Raw).raw)
  }

  @Test
  fun `accepts spaced equals sign`() {
    val lines = parseLines("sub-font-size = 40")
    assertEquals("sub-font-size", (lines[0] as MpvConfigLine.Setting).key)
    assertEquals("40", (lines[0] as MpvConfigLine.Setting).value)
  }

  @Test
  fun `validate reports malformed lines`() {
    val content = """
      # ok
      hwdec=auto-safe
      vo=
      =no-key
      spaced key=yes
      not-a-setting
    """.trimIndent()
    val issues = MpvConfigEditor.validateForTest(content)
    assertTrue(issues.any { it.contains("值为空") })
    assertTrue(issues.any { it.contains("键名为空") })
    assertTrue(issues.any { it.contains("空格") })
    assertTrue(issues.any { it.contains("应为 key=value") })
  }

  @Test
  fun `validate accepts a clean config`() {
    val content = "# my config\nhwdec=auto-safe\nvo=gpu\nsub-font-size=40\n"
    assertTrue(MpvConfigEditor.validateForTest(content).isEmpty())
  }

  @Test
  fun `cheat sheet is populated`() {
    val sheet = MpvConfigEditor.cheatSheetForTest()
    assertTrue(sheet.size >= 10)
    assertTrue(sheet.any { it.first == "hwdec" })
  }
}