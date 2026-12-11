package com.subplayer.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.subplayer.app.ui.theme.Tokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.net.Uri

/**
 * Blurred album/cover background (NeoPlayer report §12.5: `NativeBlurProcess` with
 * libblur, 40px radius parallel gaussian). Uses Compose's `Modifier.blur` so no extra
 * native dependency is needed; the blur only works on API 31+, older devices fall back
 * to the flat background colour.
 */
@Composable
fun BlurredBackground(
  albumId: Long,
  trackUri: Uri?,
  modifier: Modifier = Modifier,
  radiusDp: Int = 24,
  dimAlpha: Float = 0.45f,
) {
  val context = LocalContext.current
  val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = albumId, key2 = trackUri) {
    value = withContext(Dispatchers.IO) {
      // Oversample so the blur has something to average over.
      loadAlbumArt(context, albumId, trackUri, 240)
    }
  }

  Box(modifier.fillMaxSize().background(Tokens.Bg)) {
    val current = bitmap
    AnimatedVisibility(visible = current != null, enter = fadeIn(), exit = fadeOut()) {
      if (current != null) {
        Image(
          bitmap = current,
          contentDescription = null,
          contentScale = ContentScale.Crop,
          modifier = Modifier
            .fillMaxSize()
            .blur(radiusDp.dp),
        )
      }
    }
    // Dim so text stays readable on top of the artwork.
    Box(
      Modifier
        .fillMaxSize()
        .background(Color.Black.copy(alpha = dimAlpha)),
    )
  }
}