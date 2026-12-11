package com.subplayer.app.ui.components

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import com.subplayer.app.playback.Mpv360Controller
import com.subplayer.app.ui.theme.Tokens

/**
 * Transparent gesture layer for the panorama viewer.
 *
 * - drag  -> rotate the camera (yaw/pitch)
 * - pinch -> change field of view (zoom in / out)
 * - double tap -> reset to the neutral view
 *
 * The layer itself draws nothing; it only feeds [Mpv360Controller.State] upwards.
 */
@Composable
fun PanoramaGestureLayer(
  state: Mpv360Controller.State,
  onStateChange: (Mpv360Controller.State) -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(
    modifier
      .fillMaxSize()
      .pointerInput(Unit) {
        // Average the drag across the frame so a quick flick turns a predictable angle.
        awaitPointerEventScope {
          while (true) {
            val event = awaitPointerEvent()
            val active = event.changes.count { it.pressed }
            if (active == 1) {
              val change = event.changes.first()
              val previous = change.previousPosition
              val current = change.position
              val dx = current.x - previous.x
              val dy = current.y - previous.y
              if (dx != 0f || dy != 0f) {
                val delta = Mpv360Controller.dragDelta(
                  dxPx = dx,
                  dyPx = dy,
                  widthPx = size.width,
                  heightPx = size.height,
                )
                onStateChange(Mpv360Controller.reduce(state, delta))
                change.consume()
              }
            }
          }
        }
      }
      .pointerInput(Unit) {
        detectTransformGestures { _, _, zoom, _ ->
          if (zoom != 1f) {
            onStateChange(Mpv360Controller.reduce(state, Mpv360Controller.Delta(fovDelta = Mpv360Controller.pinchFovDelta(zoom))))
          }
        }
      }
      .pointerInput(Unit) {
        detectTapGestures(
          onDoubleTap = {
            onStateChange(Mpv360Controller.State())
          },
        )
      },
  )
}

/** Colours reused by the small on-screen HUD (kept here to avoid duplicating tokens). */
val PanoramaHudColor = Tokens.AccentSoft