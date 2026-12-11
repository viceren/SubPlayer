package com.subplayer.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.subplayer.app.data.activeLyric
import com.subplayer.app.data.LyricLine
import com.subplayer.app.ui.theme.Tokens

/**
 * Full-screen lyrics view (NeoPlayer report §12.5: lock-screen lyrics).
 *
 * Shows the active line large in the middle with the surrounding lines dimmed, and
 * auto-scrolls as playback advances. Also emits the active line through [onActiveLine]
 * so the caller can push it into MediaSession metadata for the lock screen.
 */
@Composable
fun LyricsOverlay(
  lines: List<LyricLine>,
  positionMs: Long,
  onBack: () -> Unit,
  onActiveLine: (String) -> Unit = {},
  albumId: Long = 0L,
  trackUri: android.net.Uri? = null,
  blurredBackground: Boolean = true,
) {
  if (lines.isEmpty()) return

  val active = activeLyric(lines, positionMs)
  val activeIndex = lines.indexOf(active).coerceAtLeast(0)
  val listState = rememberLazyListState()

  LaunchedEffect(activeIndex) {
    // Keep the active line centred while the song plays.
    listState.animateScrollToItem(activeIndex.coerceIn(0, (lines.size - 1).coerceAtLeast(0)))
  }

  LaunchedEffect(active, positionMs / 1000L) {
    active?.let { onActiveLine(it.text) }
  }

  Box(Modifier.fillMaxSize()) {
    if (blurredBackground) {
      BlurredBackground(
        albumId = albumId,
        trackUri = trackUri,
        modifier = Modifier.fillMaxSize(),
        dimAlpha = 0.62f,
      )
    } else {
      Box(Modifier.fillMaxSize().background(Tokens.Bg.copy(alpha = 0.97f)))
    }
    Box(
      Modifier
        .fillMaxSize()
        .padding(horizontal = 28.dp),
    ) {
    LazyColumn(
      state = listState,
      modifier = Modifier.fillMaxSize(),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
    ) {
      items(lines.size) { i ->
        val isActive = i == activeIndex
        Text(
          text = lines[i].text,
          color = if (isActive) Tokens.AccentDeep else Tokens.TextTertiary,
          fontSize = if (isActive) 22.sp else 16.sp,
          fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
          textAlign = TextAlign.Center,
          modifier = Modifier.padding(vertical = 10.dp),
        )
      }
      }
    }
  }
}

/**
 * Compact desktop-lyrics banner: one line, meant to float above everything else.
 * [positionMs] drives the text; [onDismiss] hides it again.
 */
@Composable
fun DesktopLyricsBanner(
  lines: List<LyricLine>,
  positionMs: Long,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  if (lines.isEmpty()) return
  val active = activeLyric(lines, positionMs)
  Box(
    modifier
      .fillMaxWidth()
      .padding(horizontal = 24.dp)
      .clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
      .background(Color(0xCC000000))
      .clickable(onClick = onDismiss)
      .padding(horizontal = 16.dp, vertical = 8.dp),
  ) {
    Text(
      active?.text ?: "…",
      color = Color(0xFFFFD54F),
      fontSize = 15.sp,
      maxLines = 1,
      textAlign = TextAlign.Center,
      modifier = Modifier.fillMaxWidth(),
    )
  }
}

/** No extra helpers: shape is referenced inline. */