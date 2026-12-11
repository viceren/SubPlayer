package com.subplayer.app.ui.components

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.core.net.toUri
import android.os.Build
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.subplayer.app.ui.theme.Tokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Album artwork for a track, with a music-note placeholder when no cover exists.
 *
 * Two sources are tried: the MediaStore album-art URI (works when MediaProvider has
 * generated an album thumbnail), then the track's own embedded picture — the latter
 * is what actually carries ID3 APIC art under scoped storage.
 */
@Composable
fun AlbumArt(
  albumId: Long,
  size: Int,
  modifier: Modifier = Modifier,
  trackUri: Uri? = null,
  circular: Boolean = false,
  cornerRadius: Int = 12,
) {
  val context = LocalContext.current
  val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = albumId, key2 = trackUri) {
    value = withContext(Dispatchers.IO) { loadAlbumArt(context, albumId, trackUri, size * 3) }
  }

  val shape = if (circular) CircleShape else RoundedCornerShape(cornerRadius.dp)

  Box(
    modifier = modifier
      .size(size.dp)
      .clip(shape)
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
    } else {
      Icon(
        Icons.Filled.MusicNote,
        null,
        tint = Tokens.FolderIcon,
        modifier = Modifier.size((size * 0.45).dp),
      )
    }
  }
}

/** Loaded once by [AlbumArt]; also reused by [BlurredBackground] for the blurred cover. */
internal fun loadAlbumArt(
  context: Context,
  albumId: Long,
  trackUri: Uri?,
  sizePx: Int,
): ImageBitmap? {
  albumArtFromProvider(context, albumId, sizePx)?.let { return it }
  return trackUri?.let { embeddedPicture(context, it, sizePx) }
}

private fun albumArtFromProvider(context: Context, albumId: Long, sizePx: Int): ImageBitmap? {
  if (albumId <= 0L) return null
  if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
  val uri = ContentUris.withAppendedId(
    "content://media/external/audio/albumart".toUri(),
    albumId,
  )
  return runCatching {
    context.contentResolver.loadThumbnail(uri, Size(sizePx, sizePx), null).asImageBitmap()
  }.getOrNull()
}

private fun embeddedPicture(context: Context, trackUri: Uri, sizePx: Int): ImageBitmap? {
  val retriever = MediaMetadataRetriever()
  return try {
    retriever.setDataSource(context, trackUri)
    val bytes = retriever.embeddedPicture ?: return null
    val options = BitmapFactory.Options().apply {
      inJustDecodeBounds = true
    }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    var sample = 1
    while (options.outWidth / sample > sizePx || options.outHeight / sample > sizePx) {
      sample *= 2
    }
    val bitmap: Bitmap? = BitmapFactory.decodeByteArray(
      bytes,
      0,
      bytes.size,
      BitmapFactory.Options().apply { inSampleSize = sample },
    )
    bitmap?.asImageBitmap()
  } catch (_: Exception) {
    null
  } finally {
    runCatching { retriever.release() }
  }
}
