package com.subplayer.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplayGainTest {

  private val off = ReplayGainSettings(ReplayGainMode.OFF)
  private val track = ReplayGainSettings(ReplayGainMode.TRACK)
  private val album = ReplayGainSettings(ReplayGainMode.ALBUM)

  @Test
  fun `off mode means unity gain`() {
    val info = ReplayGainInfo(trackGainDb = -6.0, trackPeakDb = -1.0)
    assertEquals(1.0, replayGainFactor(info, off), 1e-9)
  }

  @Test
  fun `negative track gain attenuates`() {
    val info = ReplayGainInfo(trackGainDb = -6.0)
    // -6 dB is about half the amplitude.
    assertEquals(0.5012, replayGainFactor(info, track), 1e-4)
  }

  @Test
  fun `positive track gain amplifies`() {
    // No peak tag -> no limiting -> plain 2x for +6 dB.
    val info = ReplayGainInfo(trackGainDb = 6.0)
    assertEquals(1.9953, replayGainFactor(info, track), 1e-4)
  }

  @Test
  fun `missing tag keeps unity`() {
    val info = ReplayGainInfo(albumGainDb = 0.0)
    // Track mode with no track gain must not mute or blow up the track.
    assertEquals(1.0, replayGainFactor(info, track), 1e-9)
  }

  @Test
  fun `album mode uses album gain`() {
    val info = ReplayGainInfo(trackGainDb = -2.0, albumGainDb = -10.0)
    assertEquals(0.3162, replayGainFactor(info, album), 1e-4)
  }

  @Test
  fun `pre-amp shifts the applied gain`() {
    val preAmp = ReplayGainSettings(ReplayGainMode.TRACK, preAmpDb = 3.0)
    val info = ReplayGainInfo(trackGainDb = 0.0)
    assertEquals(1.4125, replayGainFactor(info, preAmp), 1e-4)
  }

  @Test
  fun `peak limiting prevents clipping`() {
    // Loud track: +6 dB gain asks to go to ~+5 dBFS peak -> clipped to unity-ish.
    val info = ReplayGainInfo(trackGainDb = 6.0, trackPeakDb = -1.0)
    val prevented = replayGainFactor(info, track)
    // peak -1 dB + 6 dB = +5 dB, so the factor must shrink so the peak stays at 0.
    assertTrue(prevented < 2.0)
    assertTrue(prevented > 0.5)

    // Disabling prevention lets it clip (factor is exactly 2x).
    val clipped = replayGainFactor(info, track.copy(preventClipping = false))
    assertEquals(1.9953, clipped, 1e-4)
  }

  @Test
  fun `gain is clamped to a sane maximum`() {
    val crazy = ReplayGainInfo(trackGainDb = 60.0)
    assertTrue(replayGainFactor(crazy, track) <= 8.0)
  }

  @Test
  fun `parses replaygain tag values`() {
    assertEquals(-6.0, parseReplayGainTag("-6.0 dB")!!, 1e-9)
    assertEquals(3.5, parseReplayGainTag("+3.50 dB")!!, 1e-9)
    assertEquals(0.0, parseReplayGainTag("0 dB")!!, 1e-9)
    assertNull(parseReplayGainTag(null))
    assertNull(parseReplayGainTag("  "))
  }

  @Test
  fun `peak fraction converts to dBFS`() {
    assertEquals(0.0, peakToDb(1.0), 1e-9)
    assertEquals(-6.0, peakToDb(0.5012), 1e-2)
    assertTrue(peakToDb(0.0).isInfinite())
  }
}