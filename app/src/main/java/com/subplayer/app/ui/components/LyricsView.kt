package com.subplayer.app.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.subplayer.app.data.LyricLine
import com.subplayer.app.data.activeLyric

/**
 * Two-to-three line lyrics display: the active line highlighted, the upcoming lines
 * dimmed. Driven by the caller's [positionMs] so it works with any player engine.
 */
@Composable
fun LyricsView(
  lines: List<LyricLine>,
  positionMs: Long,
  modifier: Modifier = Modifier,
  accent: Color = Color(0xFFFFD54F),
  idle: Color = Color(0x99FFFFFF),
) {
  if (lines.isEmpty()) return

  val active = activeLyric(lines, positionMs)
  val activeIndex = if (active == null) -1 else lines.indexOf(active)
  // Current line plus the next two, so the user sees what is coming.
  val window = when {
    activeIndex < 0 -> lines.take(2)
    else -> lines.drop(activeIndex).take(3)
  }

  Box(
    modifier
      .fillMaxWidth()
      .height(96.dp)
      .padding(horizontal = 16.dp),
    contentAlignment = Alignment.Center,
  ) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      window.forEachIndexed { offset, line ->
        val isActive = offset == 0 && activeIndex >= 0
        Text(
          text = line.text,
          color = if (isActive) accent else idle,
          fontSize = if (isActive) 18.sp else 14.sp,
          fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
          textAlign = TextAlign.Center,
          maxLines = 2,
          modifier = Modifier.padding(vertical = 2.dp),
        )
      }
    }
  }
}
