package com.subplayer.app.data

import android.content.Context
import androidx.core.content.edit

/**
 * User music library: playlists, favourites and play history (NeoPlayer report §12.2).
 *
 * Track identity is the MediaStore id, which survives rescans. Everything here is a pure
 * function over `(id, ...)` pairs so ordering/dedupe/trimming rules are unit-testable.
 */

/** A user-created playlist. */
data class MusicPlaylist(
  val id: Long,
  val name: String,
  /** Track ids in explicit order (the user may reorder). */
  val trackIds: List<Long>,
  val createdAt: Long,
)

/** User library state, immutable snapshots of the persisted collections. */
data class MusicLibraryState(
  val playlists: List<MusicPlaylist> = emptyList(),
  val favoriteIds: List<Long> = emptyList(),
  /** Most recently played first, id -> epoch millis. */
  val history: List<Pair<Long, Long>> = emptyList(),
)

/** Create a playlist with [name]; empty ids when the name is blank (returns state unchanged). */
fun createPlaylist(state: MusicLibraryState, name: String, id: Long, nowMs: Long): MusicLibraryState {
  val trimmed = name.trim()
  if (trimmed.isEmpty()) return state
  return state.copy(
    playlists = state.playlists + MusicPlaylist(id, trimmed, trackIds = emptyList(), createdAt = nowMs),
  )
}

/** Rename a playlist; duplicate names are rejected so the UI stays unambiguous. */
fun renamePlaylist(state: MusicLibraryState, playlistId: Long, newName: String): MusicLibraryState {
  val trimmed = newName.trim()
  if (trimmed.isEmpty()) return state
  if (state.playlists.any { it.id != playlistId && it.name.equals(trimmed, ignoreCase = true) }) return state
  return state.copy(
    playlists = state.playlists.map {
      if (it.id == playlistId) it.copy(name = trimmed) else it
    },
  )
}

/** Delete a playlist. */
fun deletePlaylist(state: MusicLibraryState, playlistId: Long): MusicLibraryState =
  state.copy(playlists = state.playlists.filterNot { it.id == playlistId })

/**
 * Add [trackId] to a playlist, dropping duplicates and moving an existing entry to the end.
 */
fun addToPlaylist(state: MusicLibraryState, playlistId: Long, trackId: Long): MusicLibraryState =
  state.copy(
    playlists = state.playlists.map { list ->
      if (list.id != playlistId) list
      else list.copy(trackIds = moveToEnd(list.trackIds, trackId))
    },
  )

/** Remove a track from a playlist. */
fun removeFromPlaylist(state: MusicLibraryState, playlistId: Long, trackId: Long): MusicLibraryState =
  state.copy(
    playlists = state.playlists.map { list ->
      if (list.id != playlistId) list
      else list.copy(trackIds = list.trackIds.filterNot { it == trackId })
    },
  )

/** Move a track from [from] to [to] inside a playlist. */
fun moveInPlaylist(state: MusicLibraryState, playlistId: Long, from: Int, to: Int): MusicLibraryState {
  if (from !in 0 until Int.MAX_VALUE) return state
  return state.copy(
    playlists = state.playlists.map { list ->
      if (list.id != playlistId) list
      else {
        if (from !in list.trackIds.indices || to !in list.trackIds.indices) {
          list
        } else {
          val mutable = list.trackIds.toMutableList()
          mutable.add(to, mutable.removeAt(from))
          list.copy(trackIds = mutable)
        }
      }
    },
  )
}

/** Toggle the favourite state of [trackId]. */
fun toggleFavorite(state: MusicLibraryState, trackId: Long): MusicLibraryState {
  val ids = state.favoriteIds.toMutableList()
  if (!ids.remove(trackId)) ids.add(trackId)
  return state.copy(favoriteIds = ids)
}

/** True when [trackId] is currently a favourite. */
fun isFavorite(state: MusicLibraryState, trackId: Long): Boolean = trackId in state.favoriteIds

/** Only favourites that still exist on disk, in the stored order. */
fun favoriteTracks(state: MusicLibraryState, allTracks: List<TrackItem>): List<TrackItem> {
  val byId = allTracks.associateBy { it.id }
  return state.favoriteIds.mapNotNull { byId[it] }
}

/**
 * Record a play of [trackId] at [nowMs]: moves it to the front and keeps at most
 * [limit] entries.
 */
fun recordPlay(state: MusicLibraryState, trackId: Long, nowMs: Long, limit: Int = 200): MusicLibraryState {
  if (trackId <= 0L) return state
  val kept = state.history.filterNot { it.first == trackId }
  return state.copy(history = (listOf(trackId to nowMs) + kept).take(limit.coerceAtLeast(1)))
}

/** Most recently played ids first. */
fun recentTrackIds(state: MusicLibraryState): List<Long> = state.history.map { it.first }

/** Drop history entries for tracks that no longer exist. */
fun pruneHistory(state: MusicLibraryState, existingIds: Set<Long>): MusicLibraryState =
  state.copy(history = state.history.filter { it.first in existingIds })

private fun moveToEnd(ids: List<Long>, id: Long): List<Long> {
  val without = ids.filterNot { it == id }
  return without + id
}


/**
 * SharedPreferences-backed [MusicLibraryState].
 *
 * Playlists keep their own line (`name` + comma-separated ids); favourites and history
 * share the compact `id,id,...` form because they only need order.
 */
class MusicLibraryStore(context: Context) {

  private val prefs = context.getSharedPreferences("subplayer_music_lib", Context.MODE_PRIVATE)

  fun load(): MusicLibraryState {
    val rawPlaylists = prefs.getString(KEY_PLAYLISTS, null).orEmpty()
    val rawFavorites = prefs.getString(KEY_FAVORITES, null).orEmpty()
    val rawHistory = prefs.getString(KEY_HISTORY, null).orEmpty()
    return MusicLibraryState(
      playlists = rawPlaylists
        .lineSequence()
        .mapNotNull { decodePlaylist(it) }
        .toList(),
      favoriteIds = rawFavorites
        .split(',')
        .mapNotNull { it.trim().toLongOrNull() },
      history = rawHistory
        .split(',')
        .mapNotNull { entry ->
          val id = entry.substringBefore(':').toLongOrNull() ?: return@mapNotNull null
          val at = entry.substringAfter(':', "0").toLongOrNull() ?: 0L
          id to at
        },
    )
  }

  fun save(state: MusicLibraryState) {
    prefs.edit {
      putString(
        KEY_PLAYLISTS,
        state.playlists.joinToString("\n") {
          it.name + "|" + it.trackIds.joinToString(",")
        },
      )
      putString(KEY_FAVORITES, state.favoriteIds.joinToString(","))
      putString(
        KEY_HISTORY,
        state.history.joinToString(",") { it.first.toString() + ":" + it.second.toString() },
      )
    }
  }

  /** Next playlist id; monotonically increasing so ids never collide after deletes. */
  fun nextPlaylistId(): Long =
    prefs.getLong(KEY_NEXT_ID, 1L).also {
      prefs.edit { putLong(KEY_NEXT_ID, it + 1) }
    }

  private fun decodePlaylist(line: String): MusicPlaylist? {
    val name = line.substringBefore('|')
    if (name.isBlank()) return null
    val ids = line.substringAfter('|', "")
      .split(',')
      .mapNotNull { it.trim().toLongOrNull() }
    return MusicPlaylist(
      id = nextPlaylistId(),
      name = name,
      trackIds = ids,
      // not preserved; ordering only matters for newly created lists.
      createdAt = 0L,
    )
  }
}

// Keys for the music library prefs; top-level so they resolve without a companion.
private const val KEY_PLAYLISTS = "playlists"
private const val KEY_FAVORITES = "favorites"
private const val KEY_HISTORY = "history"
private const val KEY_NEXT_ID = "next_playlist_id"
