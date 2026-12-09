package com.subplayer.app.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.subplayer.app.data.DanmakuItem

/**
 * Lightweight danmaku renderer: comments drift from right to left in lanes,
 * driven by the player's current position (no animation coroutines needed).
 */
@Composable
fun DanmakuOverlay(
  items: List<DanmakuItem>,
  positionMs: Long,
  enabled: Boolean,
  modifier: Modifier = Modifier,
) {
  if (!enabled || items.isEmpty()) return

  val windowMs = 6_000L
  val active = remember(items, positionMs / 200L) {
    items.filter { it.timeMs in positionMs..(positionMs + windowMs) }
  }

  Box(modifier.fillMaxSize().padding(top = 140.dp)) {
    active.forEachIndexed { index, item ->
      val elapsed = (positionMs - item.timeMs).coerceAtLeast(0L)
      val progress = (elapsed.toFloat() / windowMs).coerceIn(0f, 1f)
      val lane = index % 5
      // Screen is ~2172px; start off the right edge and drift fully off the left.
      // Compose dp here: 2172px @ 480dpi ≈ 452dp.
      val offsetXdpr = 460f - progress * 900f
      Text(
        text = item.text,
        color = Color(item.color),
        fontSize = 18.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
          .offset(x = offsetXdpr.dp, y = (lane * 40).dp)
          .drawBehind { drawRect(Color(0x66000000)) }
          .padding(horizontal = 6.dp, vertical = 2.dp),
      )
    }
  }
}
