package com.subplayer.app.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One local audio track. */
data class TrackItem(
  val id: Long,
  val uri: Uri,
  val title: String,
  val artist: String,
  val album: String,
  val albumId: Long,
  val durationMs: Long,
  val folder: String,
  val genre: String,
  /** Absolute file path from MediaStore `DATA`, used to find same-stem sidecar files. */
  val filePath: String = "",
)

data class AlbumGroup(val albumId: Long, val album: String, val artist: String, val tracks: List<TrackItem>)
data class ArtistGroup(val artist: String, val tracks: List<TrackItem>)
data class GenreGroup(val genre: String, val tracks: List<TrackItem>)
data class FolderGroup(val folder: String, val tracks: List<TrackItem>)

class AudioRepository(private val context: Context) {

  suspend fun loadTracks(): List<TrackItem> = withContext(Dispatchers.IO) {
    val genresByAudioId = runCatching { loadGenreMap() }.getOrDefault(emptyMap())
    val tracks = mutableListOf<TrackItem>()

    val projection = arrayOf(
      MediaStore.Audio.Media._ID,
      MediaStore.Audio.Media.TITLE,
      MediaStore.Audio.Media.ARTIST,
      MediaStore.Audio.Media.ALBUM,
      MediaStore.Audio.Media.ALBUM_ID,
      MediaStore.Audio.Media.DURATION,
      MediaStore.Audio.Media.DATA,
      MediaStore.Audio.Media.IS_MUSIC,
    )
    val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} > 5000"

    runCatching {
      context.contentResolver.query(
        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
        projection,
        selection,
        null,
        "${MediaStore.Audio.Media.TITLE} ASC",
      )?.use { cursor ->
        while (cursor.moveToNext()) {
          val id = cursor.getLong(0)
          val data = cursor.getString(6) ?: ""
          tracks += TrackItem(
            id = id,
            uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id),
            title = cursor.getString(1) ?: data.substringAfterLast('/'),
            artist = cursor.getString(2)?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: "未知艺人",
            album = cursor.getString(3)?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: "未知专辑",
            albumId = cursor.getLong(4),
            durationMs = cursor.getLong(5),
            folder = data.substringBeforeLast('/', ""),
            genre = genresByAudioId[id] ?: "未知流派",
            filePath = data,
          )
        }
      }
    }
    tracks
  }

  /** MediaStore keeps genres in two tables; join them by audio id. */
  private fun loadGenreMap(): Map<Long, String> {
    val genreNames = mutableMapOf<Long, String>()
    context.contentResolver.query(
      MediaStore.Audio.Genres.EXTERNAL_CONTENT_URI,
      arrayOf(MediaStore.Audio.Genres._ID, MediaStore.Audio.Genres.NAME),
      null,
      null,
      null,
    )?.use { cursor ->
      while (cursor.moveToNext()) {
        val name = cursor.getString(1) ?: continue
        if (name.isNotBlank()) genreNames[cursor.getLong(0)] = name
      }
    }

    val result = mutableMapOf<Long, String>()
    genreNames.forEach { (genreId, name) ->
      val membersUri = MediaStore.Audio.Genres.Members.getContentUri(
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) MediaStore.VOLUME_EXTERNAL else "external",
        genreId,
      )
      runCatching {
        context.contentResolver.query(
          membersUri,
          arrayOf(MediaStore.Audio.Genres.Members._ID),
          null,
          null,
          null,
        )?.use { cursor ->
          while (cursor.moveToNext()) {
            result[cursor.getLong(0)] = name
          }
        }
      }
    }
    return result
  }

  companion object {
    fun groupByAlbum(tracks: List<TrackItem>): List<AlbumGroup> = tracks
      .groupBy { it.albumId }
      .map { (albumId, items) ->
        AlbumGroup(
          albumId = albumId,
          album = items.first().album,
          artist = items.map { it.artist }.distinct().joinToString("/"),
          tracks = items.sortedBy { it.title },
        )
      }
      .sortedBy { it.album }

    fun groupByArtist(tracks: List<TrackItem>): List<ArtistGroup> = tracks
      .groupBy { it.artist }
      .map { (artist, items) -> ArtistGroup(artist, items.sortedBy { it.title }) }
      .sortedByDescending { it.tracks.size }

    fun groupByGenre(tracks: List<TrackItem>): List<GenreGroup> = tracks
      .groupBy { it.genre }
      .map { (genre, items) -> GenreGroup(genre, items) }
      .sortedBy { it.genre }

    fun groupByFolder(tracks: List<TrackItem>): List<FolderGroup> = tracks
      .groupBy { it.folder }
      .map { (folder, items) ->
        val label = folder.trimEnd('/').substringAfterLast('/').ifBlank { "未知文件夹" }
        FolderGroup(label, items)
      }
      .sortedBy { it.folder }
  }
}
