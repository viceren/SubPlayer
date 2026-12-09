package com.subplayer.app.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/** One playable video row in the library. */
data class VideoItem(
  val id: Long,
  val uri: Uri,
  val name: String,
  val bucketId: Long,
  val bucketName: String,
  val relativePath: String,
  val sizeBytes: Long,
  val durationMs: Long,
  val dateAdded: Long,
)

/** A folder (MediaStore bucket) shown as a card on the home screen. */
data class FolderItem(
  val bucketId: Long,
  val name: String,
  val displayPath: String,
  val videoCount: Int,
  val totalBytes: Long,
)

fun formatBytes(bytes: Long): String {
  if (bytes <= 0L) return "0 B"
  val units = arrayOf("B", "KB", "MB", "GB", "TB")
  var value = bytes.toDouble()
  var unit = 0
  while (value >= 1024.0 && unit < units.lastIndex) {
    value /= 1024.0
    unit++
  }
  val pattern = if (unit == 0) "%.0f %s" else "%.1f %s"
  return String.format(Locale.US, pattern, value, units[unit])
}

fun formatDuration(ms: Long): String {
  if (ms <= 0L) return "0s"
  val totalSeconds = ms / 1000
  val h = totalSeconds / 3600
  val m = (totalSeconds % 3600) / 60
  val s = totalSeconds % 60
  return when {
    h > 0 -> String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else -> String.format(Locale.US, "%02d:%02d", m, s)
  }
}

/** Short badge used on thumbnails: 4s / 10s / 21s / 1m. */
fun formatDurationBadge(ms: Long): String {
  val totalSeconds = ms / 1000
  return when {
    totalSeconds >= 3600 -> "${totalSeconds / 3600}h"
    totalSeconds >= 60 -> "${totalSeconds / 60}m"
    else -> "${totalSeconds}s"
  }
}

class MediaRepository(private val context: Context) {

  suspend fun loadVideos(): List<VideoItem> = withContext(Dispatchers.IO) {
    val result = mutableListOf<VideoItem>()
    val projection = arrayOf(
      MediaStore.Video.Media._ID,
      MediaStore.Video.Media.DISPLAY_NAME,
      MediaStore.Video.Media.BUCKET_ID,
      MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
      MediaStore.Video.Media.RELATIVE_PATH,
      MediaStore.Video.Media.SIZE,
      MediaStore.Video.Media.DURATION,
      MediaStore.Video.Media.DATE_ADDED,
    )
    val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
    } else {
      MediaStore.Video.Media.EXTERNAL_CONTENT_URI
    }
    runCatching {
      context.contentResolver.query(
        collection,
        projection,
        null,
        null,
        "${MediaStore.Video.Media.DATE_ADDED} DESC",
      )?.use { cursor ->
        while (cursor.moveToNext()) {
          val id = cursor.getLong(0)
          result += VideoItem(
            id = id,
            uri = ContentUris.withAppendedId(collection, id),
            name = cursor.getString(1) ?: "video-$id.mp4",
            bucketId = cursor.getLong(2),
            bucketName = cursor.getString(3) ?: "Unknown",
            relativePath = cursor.getString(4) ?: "",
            sizeBytes = cursor.getLong(5),
            durationMs = cursor.getLong(6),
            dateAdded = cursor.getLong(7),
          )
        }
      }
    }
    result
  }

  suspend fun loadFolders(): List<FolderItem> {
    val videos = loadVideos()
    return videos
      .groupBy { it.bucketId }
      .map { (bucketId, items) ->
        val first = items.first()
        val segments = first.relativePath.trim('/').split('/').filter { it.isNotEmpty() }
        val parentPath = if (segments.size > 1) segments.dropLast(1).joinToString("/") else first.relativePath.trim('/')
        FolderItem(
          bucketId = bucketId,
          name = first.bucketName,
          displayPath = "/storage/emulated/0/$parentPath",
          videoCount = items.size,
          totalBytes = items.sumOf { it.sizeBytes },
        )
      }
      .sortedBy { it.name.lowercase(Locale.US) }
  }
}
