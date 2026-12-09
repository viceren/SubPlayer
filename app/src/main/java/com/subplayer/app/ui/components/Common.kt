package com.subplayer.app.ui.components

import android.net.Uri
import android.os.Build
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.subplayer.app.ui.theme.Tokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Circular app mark used at the top-left of every root screen. */
@Composable
fun AppMark(modifier: Modifier = Modifier, size: Int = 44) {
  Box(
    modifier = modifier
      .size(size.dp)
      .clip(CircleShape)
      .background(Tokens.AccentSoft),
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      imageVector = Icons.Filled.PlayArrow,
      contentDescription = null,
      tint = Tokens.AccentDeep,
      modifier = Modifier.size((size * 0.52).dp),
    )
  }
}

@Composable
fun RoundIconButton(
  icon: ImageVector,
  contentDescription: String?,
  onClick: () -> Unit,
  tint: Color = Tokens.IconIdle,
  size: Int = 26,
) {
  Box(
    modifier = Modifier
      .size(44.dp)
      .clip(CircleShape)
      .clickable(onClick = onClick),
    contentAlignment = Alignment.Center,
  ) {
    Icon(icon, contentDescription, tint = tint, modifier = Modifier.size(size.dp))
  }
}

@Composable
fun ScreenTitle(text: String, modifier: Modifier = Modifier) {
  Text(
    text = text,
    color = Tokens.Title,
    fontSize = 30.sp,
    fontWeight = FontWeight.Bold,
    modifier = modifier,
  )
}

@Composable
fun Chip(text: String, modifier: Modifier = Modifier) {
  Box(
    modifier = modifier
      .clip(RoundedCornerShape(8.dp))
      .background(Tokens.ChipBg)
      .padding(horizontal = 10.dp, vertical = 4.dp),
  ) {
    Text(text, color = Tokens.TextSecondary, fontSize = 13.sp)
  }
}

@Composable
fun SectionHeader(text: String, trailing: (@Composable () -> Unit)? = null) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(text, color = Tokens.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.width(8.dp))
    Box(Modifier.weight(1f))
    trailing?.invoke()
  }
}

@Composable
fun EmptyState(
  icon: ImageVector,
  title: String,
  body: String,
  actionLabel: String? = null,
  actionIcon: ImageVector? = null,
  onAction: (() -> Unit)? = null,
) {
  Column(
    modifier = Modifier.fillMaxSize(),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    Box(
      modifier = Modifier
        .size(112.dp)
        .clip(RoundedCornerShape(28.dp))
        .background(Tokens.ChipBg),
      contentAlignment = Alignment.Center,
    ) {
      Icon(icon, null, tint = Tokens.TextSecondary, modifier = Modifier.size(48.dp))
    }
    Spacer(Modifier.height(22.dp))
    Text(title, color = Tokens.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Medium)
    Spacer(Modifier.height(8.dp))
    Text(body, color = Tokens.TextTertiary, fontSize = 14.sp)
    if (actionLabel != null && onAction != null) {
      Spacer(Modifier.height(20.dp))
      Row(
        modifier = Modifier
          .clip(RoundedCornerShape(24.dp))
          .background(Tokens.ChipBg)
          .clickable(onClick = onAction)
          .padding(horizontal = 22.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        actionIcon?.let {
          Icon(it, null, tint = Tokens.AccentText, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(8.dp))
        }
        Text(actionLabel, color = Tokens.AccentText, fontSize = 15.sp)
      }
    }
  }
}

/**
 * Loads a MediaStore video thumbnail off the main thread.
 * On API < 29 the platform has no cheap thumbnail API, so a flat placeholder is used.
 */
@Composable
fun VideoThumbnail(
  uri: Uri,
  width: Int,
  height: Int,
  modifier: Modifier = Modifier,
  radius: Int = 10,
) {
  val context = androidx.compose.ui.platform.LocalContext.current
  val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(
    initialValue = null,
    key1 = uri,
  ) {
    value = withContext(Dispatchers.IO) {
      runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          context.contentResolver
            .loadThumbnail(uri, Size(width * 2, height * 2), null)
            .asImageBitmap()
        } else {
          null
        }
      }.getOrNull()
    }
  }

  Box(
    modifier = modifier
      .width(width.dp)
      .height(height.dp)
      .clip(RoundedCornerShape(radius.dp))
      .background(Tokens.FolderIconBg),
    contentAlignment = Alignment.Center,
  ) {
    val current = bitmap
    if (current != null) {
      Image(
        bitmap = current,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
      )
    }
  }
}

/** Duration badge drawn on the bottom-right corner of a thumbnail. */
@Composable
fun DurationBadge(text: String, modifier: Modifier = Modifier) {
  Box(
    modifier = modifier
      .clip(RoundedCornerShape(6.dp))
      .background(Color(0xCC1E1E28))
      .padding(horizontal = 6.dp, vertical = 2.dp),
  ) {
    Text(text, color = Color.White, fontSize = 11.sp)
  }
}

val ContentPaddingScreens = PaddingValues(horizontal = 24.dp, vertical = 16.dp)
