package com.subplayer.app.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.subplayer.app.data.DanmakuItem

/**
 * Lightweight danmaku renderer: scrolling comments drift right→left in lanes; top/bottom
 * comments park at the edges for a fixed dwell time. Driven by the player position
 * (no coroutine animations needed).
 *
 * Type codes (Bilibili p-format): 1 scroll, 4 bottom, 5 top.
 */
@Composable
fun DanmakuOverlay(
  items: List<DanmakuItem>,
  positionMs: Long,
  enabled: Boolean,
  config: com.subplayer.app.data.DanmakuConfig = com.subplayer.app.data.DanmakuConfig(),
  modifier: Modifier = Modifier,
) {
  if (!enabled || items.isEmpty()) return

  // Crossing time shrinks as speed grows; clamped to stay readable.
  val windowMs = (6_000L / config.speed.coerceIn(0.5f, 3f)).toLong()
  val dwellMs = 4_000L
  val fontSize = config.fontSizeSp.coerceIn(12, 32).sp

  // A comment is on screen while it is drifting: from the moment it appeared
  // (timeMs) until it crossed the whole width (timeMs + windowMs). So the
  // window looks BACKWARD from the playhead, not forward.
  val visible = remember(items, positionMs / 100L, config, windowMs, dwellMs) {
    com.subplayer.app.data.DanmakuParser.visibleAt(items, positionMs, windowMs, dwellMs, config)
  }
  val scrollable = remember(visible) { visible.filter { !it.isTop && !it.isBottom } }

  // Top/bottom comments are pinned on screen for a short dwell AFTER they appear.
  val pinnedTops = remember(visible, config) {
    if (!config.showTop) emptyList() else visible.filter { it.isTop }
  }
  val pinnedBottoms = remember(visible, config) {
    if (!config.showBottom) emptyList() else visible.filter { it.isBottom }
  }

  Box(modifier.fillMaxSize().padding(top = 140.dp)) {
    // Scrolling comments, lane-pooled.
    scrollable.forEachIndexed { index, item ->
      val elapsed = (positionMs - item.timeMs).coerceAtLeast(0L)
      val progress = (elapsed.toFloat() / windowMs).coerceIn(0f, 1f)
      val lane = index % 5
      // Screen ~2172px @ 480dpi ≈ 452dp; start off the right edge, drift fully off the left.
      val offsetXdpr = 460f - progress * 900f
      Text(
        text = item.text,
        color = Color(item.color),
        fontSize = fontSize,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
          .offset(x = offsetXdpr.dp, y = (lane * 40).dp)
          .drawBehind { drawRect(Color(0x66000000)) }
          .alpha(config.opacity)
          .padding(horizontal = 6.dp, vertical = 2.dp),
      )
    }

    // Pinned top comments, one per lane from the top.
    if (pinnedTops.isNotEmpty()) {
      Box(
        Modifier
          .fillMaxSize()
          .padding(bottom = 1.dp),
        contentAlignment = Alignment.TopStart,
      ) {
        pinnedTops.forEachIndexed { index, item ->
          Text(
            text = item.text,
            color = Color(item.color),
            fontSize = fontSize,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
              .offset(y = (index * 34).dp)
              .drawBehind { drawRect(Color(0x66000000)) }
              .alpha(config.opacity)
              .padding(horizontal = 6.dp, vertical = 2.dp),
          )
        }
      }
    }

    // Pinned bottom comments, stacked from the bottom up.
    if (pinnedBottoms.isNotEmpty()) {
      Box(
        Modifier.fillMaxSize().padding(bottom = 1.dp),
        contentAlignment = Alignment.BottomEnd,
      ) {
        pinnedBottoms.forEachIndexed { index, item ->
          Text(
            text = item.text,
            color = Color(item.color),
            fontSize = fontSize,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
              .offset(y = (-index * 34).dp)
              .drawBehind { drawRect(Color(0x66000000)) }
              .alpha(config.opacity)
              .padding(horizontal = 6.dp, vertical = 2.dp),
          )
        }
      }
    }
  }
}