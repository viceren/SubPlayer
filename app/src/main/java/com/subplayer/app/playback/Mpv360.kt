package com.subplayer.app.playback

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos

/**
 * Panorama / 360-degree view control (NeoPlayer report §8: `Mpv360Controller`).
 *
 * mpv exposes the camera direction through `pitch`, `yaw` and `hscroll`; drag gestures
 * map to changes in those. This file holds only the arithmetic (clamping, wrap-around,
 * field-of-view limits) so it is unit-testable without mpv.
 */
object Mpv360Controller {

  /** Hard limits lifted from mpv's own option ranges. */
  const val PITCH_LIMIT = 90.0
  const val HSCROLL_LIMIT = 100.0
  const val FOV_MIN = 20.0
  const val FOV_MAX = 120.0

  /** A single gesture step applied to the camera. */
  data class Delta(
    val yawDegrees: Double = 0.0,
    val pitchDegrees: Double = 0.0,
    val fovDelta: Double = 0.0,
  )

  /** Camera state after applying [delta] to [state]. */
  data class State(
    val yawDegrees: Double = 0.0,
    val pitchDegrees: Double = 0.0,
    val fov: Double = 90.0,
  )

  fun reduce(
    state: State,
    delta: Delta,
    pitchLimit: Double = PITCH_LIMIT,
  ): State {
    val yaw = wrapDegrees(state.yawDegrees + delta.yawDegrees)
    val pitch = (state.pitchDegrees + delta.pitchDegrees)
      .coerceIn(-pitchLimit, pitchLimit)
    val fov = (state.fov + delta.fovDelta)
      .coerceIn(FOV_MIN, FOV_MAX)
    return State(yaw, pitch, fov)
  }

  /** Wrap any angle into -180..180 so the UI never spins unbounded. */
  fun wrapDegrees(degrees: Double): Double {
    var wrapped = degrees % 360.0
    if (wrapped > 180.0) wrapped -= 360.0
    if (wrapped < -180.0) wrapped += 360.0
    return wrapped
  }

  /**
   * Convert a drag of [dxPx],[dyPx] over a surface [widthPx] wide into a camera delta.
   * Horizontal drag rotates by a full turn across the whole width; pitch is scaled by
   * 45deg so the view stays inside the horizon clamp.
   */
  fun dragDelta(
    dxPx: Float,
    dyPx: Float,
    widthPx: Int,
    heightPx: Int,
    sensitivity: Float = 1f,
  ): Delta {
    if (widthPx <= 0 || heightPx <= 0) return Delta()
    val yaw = (dxPx / widthPx) * 180.0 * sensitivity
    val pitch = -(dyPx / heightPx) * 90.0 * sensitivity
    return Delta(yawDegrees = yaw, pitchDegrees = pitch)
  }

  /** Map a pinch scale factor to a field-of-view change (zooming in shrinks the fov). */
  fun pinchFovDelta(scaleFactor: Float): Double =
    (1.0 - scaleFactor.toDouble()) * 20.0

  /** True when the view is pointing straight ahead (used to reset UI hints). */
  fun isNeutral(state: State): Boolean =
    abs(wrapDegrees(state.yawDegrees)) < 0.5 && abs(state.pitchDegrees) < 0.5

  /**
   * mpv applies yaw to `hscroll` only while `video-pan-x` is in use; the reliable way
   * to rotate a sphere is the `view-rotation` command. Returns the argument list for it.
   */
  fun viewRotationCommands(state: State): List<List<String>> = listOf(
    listOf("set", "video-rotate", "0"),
    listOf("set", "hscroll", formatDegrees(state.hscrollForYaw())),
    listOf("set", "video-pan-x", "0"),
    listOf("set", "pitch", formatDegrees(state.pitchDegrees)),
    listOf("set", "fov", formatDegrees(state.fov)),
  )

  private fun State.hscrollForYaw(): Double =
    // hscroll is signed -100..100 and wraps like yaw, so map -180..180 to -100..100
    yawDegrees / 1.8

  fun formatDegrees(value: Double): String =
    if (abs(value - value.toInt()) < 0.001) value.toInt().toString()
    else String.format("%.3f", value)

  /** Great-circle distance between two views, for snap-to-direction UX. */
  fun angularDistance(a: State, b: State): Double {
    val dYaw = wrapDegrees(b.yawDegrees - a.yawDegrees) * PI / 180.0
    val dPitch = (b.pitchDegrees - a.pitchDegrees) * PI / 180.0
    val lat1 = a.pitchDegrees * PI / 180.0
    val lat2 = b.pitchDegrees * PI / 180.0
    val term = cos(lat1) * cos(lat2) * cos(dYaw) + kotlin.math.sin(lat1) * kotlin.math.sin(lat2)
    return kotlin.math.acos(term.coerceIn(-1.0, 1.0)) * 180.0 / PI
  }
}