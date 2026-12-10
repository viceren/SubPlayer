package com.subplayer.app.data

import androidx.core.content.edit

/**
 * Playback bookmarks (NeoPlayer report §7.3: `VideoBookmarkEntity`).
 * Lets the user jump back to a named position inside a video.
 */
data class VideoBookmark(
  /** Media URI of the video this bookmark belongs to. */
  val videoUri: String,
  /** Position inside the video, in milliseconds. */
  val positionMs: Long,
  /** User-facing label; blank means "auto" (derived from the timestamp). */
  val label: String = "",
  /** Creation time, used to keep a stable order. */
  val createdAt: Long = 0L,
) {
  /** Display label, falling back to a formatted timestamp. */
  val displayLabel: String get() = label.ifBlank { formatBookmarkTime(positionMs) }
}

/** `1:23:45` / `12:34` style label for a bookmark position. */
fun formatBookmarkTime(positionMs: Long): String {
  val total = (positionMs.coerceAtLeast(0L)) / 1000L
  val h = total / 3600
  val m = (total % 3600) / 60
  val s = total % 60
  return if (h > 0) "$h:${m.toString().padStart(2, '0')}:${s.toString().padStart(2, '0')}"
  else "$m:${s.toString().padStart(2, '0')}"
}

/** Serialize one bookmark to a storable line: `uri|positionMs|createdAt|label`. */
fun encodeBookmark(bookmark: VideoBookmark): String =
  listOf(
    bookmark.videoUri.replace("|", "%7C"),
    bookmark.positionMs.toString(),
    bookmark.createdAt.toString(),
    bookmark.label.replace("|", "%7C"),
  ).joinToString("|")

/** Parse a line produced by [encodeBookmark]; returns null when malformed. */
fun decodeBookmark(line: String): VideoBookmark? {
  val parts = line.split("|")
  if (parts.size < 4) return null
  val pos = parts[1].toLongOrNull() ?: return null
  val created = parts[2].toLongOrNull() ?: 0L
  return VideoBookmark(
    videoUri = parts[0].replace("%7C", "|"),
    positionMs = pos,
    createdAt = created,
    label = parts.drop(3).joinToString("|").replace("%7C", "|"),
  )
}

/**
 * Insert or replace a bookmark at the same video+position (within [toleranceMs]).
 * Returns a list sorted by position.
 */
fun addBookmark(
  existing: List<VideoBookmark>,
  bookmark: VideoBookmark,
  toleranceMs: Long = 1_000L,
): List<VideoBookmark> {
  val kept = existing.filterNot { other ->
    other.videoUri == bookmark.videoUri &&
      kotlin.math.abs(other.positionMs - bookmark.positionMs) <= toleranceMs
  }
  return (kept + bookmark).sortedBy { it.positionMs }
}

/** Bookmarks belonging to one video, sorted by position. */
fun bookmarksFor(bookmarks: List<VideoBookmark>, videoUri: String): List<VideoBookmark> =
  bookmarks.filter { it.videoUri == videoUri }.sortedBy { it.positionMs }

/** Drop bookmarks beyond [maxPerVideo] (oldest first), keeping the list tidy. */
fun trimBookmarks(
  bookmarks: List<VideoBookmark>,
  maxPerVideo: Int,
): List<VideoBookmark> {
  if (maxPerVideo < 0) return emptyList()
  return bookmarks
    .groupBy { it.videoUri }
    .flatMap { (_, group) ->
      group.sortedBy { it.createdAt }.takeLast(maxPerVideo)
    }
    .sortedBy { it.positionMs }
}

/** SharedPreferences-backed bookmark list (one encoded line per bookmark). */
class Bookmarks(private val context: android.content.Context) {

  private val prefs = context.getSharedPreferences("subplayer_bookmarks", android.content.Context.MODE_PRIVATE)

  fun all(): List<VideoBookmark> =
    prefs.getString(KEY, null)
      ?.lineSequence()
      ?.mapNotNull { decodeBookmark(it) }
      ?.toList()
      .orEmpty()

  fun forVideo(videoUri: String): List<VideoBookmark> = bookmarksFor(all(), videoUri)

  fun add(videoUri: String, positionMs: Long, label: String = ""): List<VideoBookmark> {
    val next = trimBookmarks(
      addBookmark(
        all(),
        VideoBookmark(
          videoUri = videoUri,
          positionMs = positionMs.coerceAtLeast(0L),
          label = label,
          createdAt = System.currentTimeMillis(),
        ),
      ),
      MAX_PER_VIDEO,
    )
    persist(next)
    return bookmarksFor(next, videoUri)
  }

  fun remove(videoUri: String, positionMs: Long, toleranceMs: Long = 1_000L) {
    val next = all().filterNot {
      it.videoUri == videoUri && kotlin.math.abs(it.positionMs - positionMs) <= toleranceMs
    }
    persist(next)
  }

  private fun persist(items: List<VideoBookmark>) {
    prefs.edit {
      putString(KEY, items.joinToString("\n") { encodeBookmark(it) })
    }
  }

  private companion object {
    const val KEY = "items"
    const val MAX_PER_VIDEO = 50
  }
}
