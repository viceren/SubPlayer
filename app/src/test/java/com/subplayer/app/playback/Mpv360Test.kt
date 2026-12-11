package com.subplayer.app.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Mpv360Test {

  private fun S(yawDegrees: Double = 0.0, pitchDegrees: Double = 0.0, fov: Double = 90.0) =
    Mpv360Controller.State(yawDegrees, pitchDegrees, fov)

  @Test
  fun `wraps angles into plus minus 180`() {
    assertEquals(10.0, Mpv360Controller.wrapDegrees(10.0), 1e-9)
    assertEquals(-170.0, Mpv360Controller.wrapDegrees(190.0), 1e-9)
    assertEquals(170.0, Mpv360Controller.wrapDegrees(-190.0), 1e-9)
    assertEquals(0.0, Mpv360Controller.wrapDegrees(360.0), 1e-9)
    assertEquals(0.0, Mpv360Controller.wrapDegrees(720.0), 1e-9)
  }

  @Test
  fun `pitch clamps at the horizon`() {
    val up = Mpv360Controller.reduce(S(), Mpv360Controller.Delta(pitchDegrees = 1000.0))
    assertEquals(90.0, up.pitchDegrees, 1e-9)
    assertEquals(-90.0, Mpv360Controller.reduce(S(), Mpv360Controller.Delta(pitchDegrees = -1000.0)).pitchDegrees, 1e-9)
  }

  @Test
  fun `fov clamps to the option range`() {
    val zoomed = Mpv360Controller.reduce(S(fov = 20.0), Mpv360Controller.Delta(fovDelta = -100.0))
    assertEquals(20.0, zoomed.fov, 1e-9)
    val out = Mpv360Controller.reduce(S(fov = 120.0), Mpv360Controller.Delta(fovDelta = 100.0))
    assertEquals(120.0, out.fov, 1e-9)
  }

  @Test
  fun `yaw wraps instead of accumulating`() {
    var s = S()
    repeat(8) { s = Mpv360Controller.reduce(s, Mpv360Controller.Delta(yawDegrees = 60.0)) }
    assertTrue(kotlin.math.abs(s.yawDegrees) <= 180.0)
  }

  @Test
  fun `drag maps pixels to degrees`() {
    val delta = Mpv360Controller.dragDelta(dxPx = 500f, dyPx = 0f, widthPx = 1000, heightPx = 600)
    assertEquals(90.0, delta.yawDegrees, 1e-9)
    assertEquals(0.0, delta.pitchDegrees, 1e-9)

    val vertical = Mpv360Controller.dragDelta(dxPx = 0f, dyPx = 300f, widthPx = 1000, heightPx = 600)
    assertEquals(0.0, vertical.yawDegrees, 1e-9)
    assertEquals(-45.0, vertical.pitchDegrees, 1e-9)
  }

  @Test
  fun `drag ignores degenerate surfaces`() {
    assertEquals(Mpv360Controller.Delta(), Mpv360Controller.dragDelta(10f, 10f, 0, 0))
  }

  @Test
  fun `pinch maps scale to fov and zooming in shrinks fov`() {
    assertEquals(0.0, Mpv360Controller.pinchFovDelta(1f), 1e-9)
    // spread (scale > 1) zooms out -> fov grows
    assertTrue(Mpv360Controller.pinchFovDelta(2f) < 0)
    // pinch (scale < 1) zooms in -> fov shrinks
    assertTrue(Mpv360Controller.pinchFovDelta(0.5f) > 0)
  }

  @Test
  fun `neutral detection`() {
    assertTrue(Mpv360Controller.isNeutral(S()))
    assertTrue(Mpv360Controller.isNeutral(S(yawDegrees = 0.2)))
    assertFalse(Mpv360Controller.isNeutral(S(yawDegrees = 30.0)))
    assertFalse(Mpv360Controller.isNeutral(S(pitchDegrees = 10.0)))
  }

  @Test
  fun `always emits mpv commands including clamp`() {
    val commands = Mpv360Controller.viewRotationCommands(S(yawDegrees = 100.0, pitchDegrees = 40.0, fov = 60.0))
    assertEquals(5, commands.size)
    assertTrue(commands.any { it[0] == "set" && it[1] == "hscroll" })
    assertTrue(commands.any { it[0] == "set" && it[1] == "fov" && it[2] == "60" })
    assertTrue(commands.any { it[0] == "set" && it[1] == "pitch" && it[2] == "40" })
    // hscroll is the yaw mapped into the signed -100..100 range.
    val hscroll = commands.first { it[1] == "hscroll" }[2]
    assertEquals("55.556", hscroll)
  }

  @Test
  fun `formats integers without decimals`() {
    assertEquals("42", Mpv360Controller.formatDegrees(42.0))
    assertEquals("42.500", Mpv360Controller.formatDegrees(42.5))
  }

  @Test
  fun `angular distance for identical views is zero`() {
    assertEquals(0.0, Mpv360Controller.angularDistance(S(), S()), 1e-9)
    // a quarter turn is 90 degrees on the sphere
    assertEquals(90.0, Mpv360Controller.angularDistance(S(), S(yawDegrees = 90.0)), 1e-6)
  }
}