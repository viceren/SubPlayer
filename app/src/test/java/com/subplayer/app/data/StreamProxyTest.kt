package com.subplayer.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamProxyTest {

  private val size = 1_000L

  @Test
  fun `parses open-ended range`() {
    val r = parseRangeHeader("bytes=100-", size)
    assertEquals(100L, r!!.start)
    assertEquals(999L, r.endInclusive)
  }

  @Test
  fun `parses closed range`() {
    val r = parseRangeHeader("bytes=100-199", size)!!
    assertEquals(100L, r.start)
    assertEquals(199L, r.endInclusive)
  }

  @Test
  fun `parses suffix range as last N bytes`() {
    val r = parseRangeHeader("bytes=-200", size)!!
    assertEquals(800L, r.start)
    assertEquals(999L, r.endInclusive)
  }

  @Test
  fun `clamps end beyond file size`() {
    val r = parseRangeHeader("bytes=900-5000", size)!!
    assertEquals(900L, r.start)
    assertEquals(999L, r.endInclusive)
  }

  @Test
  fun `rejects unsatisfiable and malformed ranges`() {
    assertNull(parseRangeHeader("bytes=1000-", size))
    assertNull(parseRangeHeader("bytes=200-100", size))
    assertNull(parseRangeHeader("bytes=", size))
    assertNull(parseRangeHeader("items=0-1", size))
    assertNull(parseRangeHeader(null, size))
    assertNull(parseRangeHeader("bytes=0-", 0))
  }

  @Test
  fun `plan returns 206 with content range for ranged request`() {
    val plan = planRangeResponse("bytes=0-99", size)
    assertEquals(206, plan.status)
    assertEquals(100L, plan.contentLength)
    assertEquals("bytes 0-99/1000", plan.contentRangeHeader)
  }

  @Test
  fun `plan returns 200 without range`() {
    val plan = planRangeResponse(null, size)
    assertEquals(200, plan.status)
    assertEquals(size, plan.contentLength)
    assertNull(plan.contentRangeHeader)
  }

  @Test
  fun `plan handles empty file`() {
    val plan = planRangeResponse("bytes=0-", 0)
    assertEquals(0L, plan.contentLength)
    assertEquals(200, plan.status)
  }

  @Test
  fun `waitForBytes returns once enough is available`() {
    var ready = 0L
    val ok = waitForBytes(
      need = 100,
      available = { ready },
      isActive = { true },
      sleepMs = 1,
      maxWaitMs = 1_000,
    )
    // ready never grows -> exhausts the wait budget
    assertEquals(false, ok)

    ready = 150
    assertTrue(waitForBytes(100, { ready }, { true }, sleepMs = 1, maxWaitMs = 100))
  }

  @Test
  fun `waitForBytes stops early when download is no longer active`() {
    var ready = 10L
    val ok = waitForBytes(100, { ready }, { false }, sleepMs = 1, maxWaitMs = 5_000)
    assertEquals(false, ok)
  }

  @Test
  fun `mime type guesses common formats`() {
    assertEquals("video/mp4", guessMimeType("a.mp4"))
    assertEquals("video/x-matroska", guessMimeType("a.MKV"))
    assertEquals("audio/mpeg", guessMimeType("a.mp3"))
    assertEquals("application/x-subrip", guessMimeType("a.srt"))
    assertEquals("application/octet-stream", guessMimeType("a.bin"))
  }

  @Test
  fun `servedBytes is zero for missing file`() {
    assertEquals(0L, servedBytes(java.io.File("/definitely/not/here.mp4")))
  }
}
