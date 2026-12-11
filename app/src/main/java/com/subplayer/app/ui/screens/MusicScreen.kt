package com.subplayer.app.ui.screens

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.subplayer.app.data.AlbumGroup
import com.subplayer.app.data.ArtistGroup
import com.subplayer.app.data.AudioRepository
import com.subplayer.app.data.addToPlaylist
import com.subplayer.app.data.createPlaylist
import com.subplayer.app.data.deletePlaylist
import com.subplayer.app.data.favoriteTracks
import com.subplayer.app.data.MusicPlaylist
import com.subplayer.app.data.recordPlay
import com.subplayer.app.data.toggleFavorite
import com.subplayer.app.data.FolderGroup
import com.subplayer.app.data.GenreGroup
import com.subplayer.app.data.TrackItem
import com.subplayer.app.data.formatDuration
import com.subplayer.app.ui.MusicPlaybackState
import com.subplayer.app.ui.components.AlbumArt
import com.subplayer.app.ui.components.EmptyState
import com.subplayer.app.ui.components.RoundIconButton
import com.subplayer.app.ui.components.ScreenTitle
import com.subplayer.app.ui.theme.Tokens

private val MUSIC_TABS = listOf("歌曲", "专辑", "歌手", "流派", "歌单", "收藏", "文件夹")

/** Sort orders for the track list. */
private enum class MusicSort(val label: String) {
  TITLE("按标题"),
  ARTIST("按艺人"),
  DURATION("按时长"),
}

@Composable
fun MusicScreen(
  tracks: List<TrackItem>,
  playback: MusicPlaybackState,
  onRescan: () -> Unit,
  onOpenSettings: () -> Unit,
) {
  var tab by remember { mutableIntStateOf(0) }
  var searching by remember { mutableStateOf(false) }
  var query by remember { mutableStateOf("") }
  var sort by remember { mutableStateOf(MusicSort.TITLE) }
  // Full-screen lyrics (also pushed to the lock screen via MediaSession metadata).
  var showLyrics by remember { mutableStateOf(false) }
  var lyricPosition by remember { mutableStateOf(0L) }
  var activeLyricLine by remember { mutableStateOf("") }
  val context = androidx.compose.ui.platform.LocalContext.current
  val libraryStore = remember { com.subplayer.app.data.MusicLibraryStore(context) }
  var library by remember { mutableStateOf(libraryStore.load()) }

  // Poll the player while the lyrics view is open; 300ms keeps the active line smooth.
  LaunchedEffect(showLyrics, playback.isPlaying) {
    while (showLyrics && playback.isPlaying) {
      lyricPosition = playback.player?.currentPosition ?: 0L
      delay(300)
    }
  }

  // Load same-stem lyrics for the current track.
  val lyricLines = remember(playback.current?.id, showLyrics) {
    val track = playback.current
    if (showLyrics && track != null && track.filePath.isNotBlank()) {
      com.subplayer.app.data.SidecarLyrics.loadFor(java.io.File(track.filePath))
    } else {
      emptyList()
    }
  }

  val visible = remember(tracks, query, sort) {
    val matched = if (query.isBlank()) {
      tracks
    } else {
      tracks.filter {
        it.title.contains(query, ignoreCase = true) ||
          it.artist.contains(query, ignoreCase = true) ||
          it.album.contains(query, ignoreCase = true)
      }
    }
    when (sort) {
      MusicSort.TITLE -> matched.sortedBy { it.title.lowercase() }
      MusicSort.ARTIST -> matched.sortedWith(
        compareBy({ it.artist.lowercase() }, { it.title.lowercase() }),
      )
      MusicSort.DURATION -> matched.sortedByDescending { it.durationMs }
    }
  }
  val albums = remember(visible) { AudioRepository.groupByAlbum(visible) }
  val artists = remember(visible) { AudioRepository.groupByArtist(visible) }
  val genres = remember(visible) { AudioRepository.groupByGenre(visible) }
  val folders = remember(visible) { AudioRepository.groupByFolder(visible) }

  Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
      Spacer(Modifier.height(18.dp))
      Row(verticalAlignment = Alignment.CenterVertically) {
        ScreenTitle("本地音乐")
        Spacer(Modifier.weight(1f))
        RoundIconButton(
          Icons.Filled.Tune,
          "Sort ${sort.label}",
          onClick = {
            sort = when (sort) {
              MusicSort.TITLE -> MusicSort.ARTIST
              MusicSort.ARTIST -> MusicSort.DURATION
              MusicSort.DURATION -> MusicSort.TITLE
            }
          },
          size = 24,
        )
        RoundIconButton(
          Icons.Filled.Search,
          "Search",
          onClick = {
            searching = !searching
            if (!searching) query = ""
          },
          size = 24,
        )
        RoundIconButton(
          Icons.Filled.Lyrics,
          "Lyrics",
          onClick = { showLyrics = !showLyrics },
          size = 24,
        )
        RoundIconButton(Icons.Filled.Settings, "Settings", onClick = onOpenSettings, size = 24)
      }
      if (searching) {
        Spacer(Modifier.height(8.dp))
        val focusRequester = remember { FocusRequester() }
        LaunchedEffect(Unit) { focusRequester.requestFocus() }
        OutlinedTextField(
          value = query,
          onValueChange = { query = it },
          placeholder = { Text("搜索歌曲、艺人或专辑") },
          singleLine = true,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
        )
      }
      Spacer(Modifier.height(10.dp))
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(26.dp)) {
        MUSIC_TABS.forEachIndexed { i, label ->
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.clickable { tab = i },
          ) {
            Text(
              label,
              color = if (i == tab) Tokens.Title else Tokens.TextTertiary,
              fontSize = 16.sp,
              fontWeight = if (i == tab) FontWeight.SemiBold else FontWeight.Normal,
            )
            Spacer(Modifier.height(8.dp))
            Box(
              Modifier
                .width(26.dp)
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(
                  if (i == tab) Tokens.Title else androidx.compose.ui.graphics.Color.Transparent,
                ),
            )
          }
        }
      }
      Spacer(Modifier.height(8.dp))

      Box(Modifier.weight(1f).fillMaxWidth()) {
        when {
          tracks.isEmpty() -> EmptyState(
            icon = Icons.Filled.LibraryMusic,
            title = "暂无歌曲",
            body = "暂无本地音乐内容，可点击下方按钮重新扫描曲库。",
            actionLabel = "扫描曲库",
            actionIcon = Icons.Filled.Refresh,
            onAction = onRescan,
          )
          tab == 0 -> TrackList(
            tracks = visible,
            playback = playback,
            library = library,
            onLibraryChange = { next ->
              libraryStore.save(next)
              library = next
            },
            favoriteIds = library.favoriteIds,
            onToggleFavorite = { id ->
              val state = toggleFavorite(library, id)
              libraryStore.save(state)
              library = state
            },
            onAddToPlaylist = { id ->
              // Add to the first playlist; if none exists, create "默认歌单" and use it.
              val state = if (library.playlists.isEmpty()) {
                val created = createPlaylist(library, "默认歌单", libraryStore.nextPlaylistId(), System.currentTimeMillis())
                addToPlaylist(created, created.playlists.first().id, id)
              } else {
                addToPlaylist(library, library.playlists.first().id, id)
              }
              libraryStore.save(state)
              library = state
            },
          )
          visible.isEmpty() -> EmptyState(
            icon = Icons.Filled.Search,
            title = "没有匹配结果",
            body = "换个关键词再试，或清空搜索框。",
          )
          tab == 1 -> AlbumList(albums) { album -> playback.play(album.tracks, 0) }
          tab == 2 -> ArtistList(artists) { artist -> playback.play(artist.tracks, 0) }
          tab == 3 -> GenreList(genres) { genre -> playback.play(genre.tracks, 0) }
          tab == 4 -> PlaylistTab(
            playlists = library.playlists,
            allTracks = tracks,
            onPlay = { list -> playback.play(list, 0) },
            onCreate = { name ->
              val state = createPlaylist(library, name, libraryStore.nextPlaylistId(), System.currentTimeMillis())
              libraryStore.save(state)
              library = state
            },
            onDelete = { id ->
              val state = deletePlaylist(library, id)
              libraryStore.save(state)
              library = state
            },
            onAddTrack = { pid, tid ->
              val state = addToPlaylist(library, pid, tid)
              libraryStore.save(state)
              library = state
            },
          )
          tab == 5 -> FavoritesTab(
            tracks = favoriteTracks(library, tracks),
            onPlay = { list -> playback.play(list, 0) },
            onUnfavorite = { id ->
              val state = toggleFavorite(library, id)
              libraryStore.save(state)
              library = state
            },
          )
          tab == 6 -> EmptyState(
            icon = Icons.Filled.QueueMusic,
            title = "还没有播放列表",
            body = "创建的播放列表会显示在这里。",
          )
          else -> FolderList(folders) { folder -> playback.play(folder.tracks, 0) }
        }
      }

      // Sidecar lyrics for the playing track (same-stem .lrc / .qrc).
      val lyricTrack = playback.current
      var lyricLines by remember {
        mutableStateOf<List<com.subplayer.app.data.LyricLine>>(emptyList())
      }
      var lyricPos by remember { mutableStateOf(0L) }
      LaunchedEffect(lyricTrack?.id) {
        lyricLines = lyricTrack?.filePath
          ?.takeIf { it.isNotBlank() }
          ?.let { java.io.File(it) }
          ?.let { com.subplayer.app.data.SidecarLyrics.loadFor(it) }
          .orEmpty()
      }
      LaunchedEffect(playback.isPlaying, lyricTrack?.id) {
        while (playback.isPlaying) {
          lyricPos = playback.player?.currentPosition ?: 0L
          delay(300)
        }
      }
      if (lyricLines.isNotEmpty()) {
        com.subplayer.app.ui.components.LyricsView(lyricLines, lyricPos)
        Spacer(Modifier.height(6.dp))
      }
      MiniPlayerBar(playback)
      if (showLyrics) {
        com.subplayer.app.ui.components.LyricsOverlay(
          lines = lyricLines,
          positionMs = lyricPosition,
          albumId = playback.current?.albumId ?: 0L,
          trackUri = playback.current?.uri,
          onBack = { showLyrics = false },
          onActiveLine = { line ->
            activeLyricLine = line
            playback.updateLyrics(line)
          },
        )
      }
      Spacer(Modifier.height(10.dp))
    }
  }
}

@Composable
private fun TrackList(
  tracks: List<TrackItem>,
  playback: MusicPlaybackState,
  library: com.subplayer.app.data.MusicLibraryState = com.subplayer.app.data.MusicLibraryState(),
  onLibraryChange: (com.subplayer.app.data.MusicLibraryState) -> Unit = {},
  favoriteIds: List<Long> = emptyList(),
  onToggleFavorite: (Long) -> Unit = {},
  onAddToPlaylist: (Long) -> Unit = {},
) {
  LazyColumn(Modifier.fillMaxSize()) {
    items(tracks.size) { i ->
      val track = tracks[i]
      val playing = playback.current?.id == track.id
      TrackRow(
        track = track,
        playing = playing,
        isFavorite = track.id in favoriteIds,
        onToggleFavorite = { onToggleFavorite(track.id) },
        onAddToPlaylist = { onAddToPlaylist(track.id) },
        onClick = {
          onLibraryChange(recordPlay(library, track.id, System.currentTimeMillis()))
          playback.play(tracks, i)
        },
      )
    }
  }
}

@Composable
private fun TrackRow(
  track: TrackItem,
  playing: Boolean,
  isFavorite: Boolean = false,
  onToggleFavorite: () -> Unit = {},
  onAddToPlaylist: () -> Unit = {},
  onClick: () -> Unit,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(12.dp))
      .clickable(onClick = onClick)
      .padding(vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    AlbumArt(albumId = track.albumId, size = 44, trackUri = track.uri, cornerRadius = 12)
    Spacer(Modifier.width(14.dp))
    Column(Modifier.weight(1f)) {
      Text(
        track.title,
        fontSize = 16.sp,
        color = if (playing) Tokens.AccentDeep else Tokens.TextPrimary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Spacer(Modifier.height(3.dp))
      Text(
        "${track.artist} · ${track.album}",
        fontSize = 12.sp,
        color = Tokens.TextTertiary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    Icon(
      imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
      contentDescription = "收藏",
      tint = if (isFavorite) Color(0xFFFF6B81) else Tokens.TextTertiary,
      modifier = Modifier
        .size(22.dp)
        .clickable(onClick = onToggleFavorite),
    )
    Spacer(Modifier.width(10.dp))
    Icon(
      imageVector = Icons.Filled.PlaylistAdd,
      contentDescription = "加入歌单",
      tint = Tokens.TextTertiary,
      modifier = Modifier
        .size(22.dp)
        .clickable(onClick = onAddToPlaylist),
    )
    if (track.durationMs > 0) {
      Spacer(Modifier.width(10.dp))
      Text(formatDuration(track.durationMs), fontSize = 12.sp, color = Tokens.TextTertiary)
    }
  }
}

@Composable
private fun AlbumList(albums: List<AlbumGroup>, onPlay: (AlbumGroup) -> Unit) {
  LazyColumn(Modifier.fillMaxSize()) {
    items(albums, key = { it.albumId }) { album ->
      GroupRow(
        icon = Icons.Filled.Album,
        title = album.album,
        subtitle = "${album.artist} · ${album.tracks.size} 首",
        onClick = { onPlay(album) },
        albumId = album.tracks.firstOrNull()?.albumId,
        trackUri = album.tracks.firstOrNull()?.uri,
      )
    }
  }
}

@Composable
private fun ArtistList(artists: List<ArtistGroup>, onPlay: (ArtistGroup) -> Unit) {
  LazyColumn(Modifier.fillMaxSize()) {
    items(artists, key = { it.artist }) { artist ->
      GroupRow(
        icon = Icons.Filled.Person,
        title = artist.artist,
        subtitle = "${artist.tracks.size} 首",
        onClick = { onPlay(artist) },
        circular = true,
      )
    }
  }
}

@Composable
private fun GenreList(genres: List<GenreGroup>, onPlay: (GenreGroup) -> Unit) {
  LazyColumn(Modifier.fillMaxSize()) {
    items(genres, key = { it.genre }) { genre ->
      GroupRow(
        icon = Icons.Filled.QueueMusic,
        title = genre.genre,
        subtitle = "${genre.tracks.size} 首",
        onClick = { onPlay(genre) },
      )
    }
  }
}

@Composable
private fun FolderList(folders: List<FolderGroup>, onPlay: (FolderGroup) -> Unit) {
  LazyColumn(Modifier.fillMaxSize()) {
    items(folders, key = { it.folder }) { folder ->
      GroupRow(
        icon = Icons.Filled.Folder,
        title = folder.folder,
        subtitle = "${folder.tracks.size} 首",
        onClick = { onPlay(folder) },
      )
    }
  }
}

@Composable
private fun GroupRow(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  title: String,
  subtitle: String,
  onClick: () -> Unit,
  circular: Boolean = false,
  albumId: Long? = null,
  trackUri: android.net.Uri? = null,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(12.dp))
      .clickable(onClick = onClick)
      .padding(vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (albumId != null && albumId > 0L) {
      AlbumArt(albumId = albumId, size = 48, trackUri = trackUri, cornerRadius = 14)
    } else {
      Box(
        Modifier
          .size(48.dp)
          .clip(if (circular) CircleShape else RoundedCornerShape(14.dp))
          .background(Tokens.FolderIconBg),
        contentAlignment = Alignment.Center,
      ) {
        Icon(icon, null, tint = Tokens.FolderIcon, modifier = Modifier.size(24.dp))
      }
    }
    Spacer(Modifier.width(16.dp))
    Column(Modifier.weight(1f)) {
      Text(title, fontSize = 16.sp, color = Tokens.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Spacer(Modifier.height(3.dp))
      Text(subtitle, fontSize = 12.sp, color = Tokens.TextTertiary)
    }
    Icon(
      Icons.Filled.PlayArrow,
      null,
      tint = Tokens.TextTertiary,
      modifier = Modifier.size(22.dp),
    )
  }
}

@Composable
private fun MiniPlayerBar(playback: MusicPlaybackState) {
  val current = playback.current
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(28.dp))
      .background(Tokens.ChipBg)
      .padding(horizontal = 14.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      Modifier.size(40.dp).clip(CircleShape).background(Tokens.AccentSoft),
      contentAlignment = Alignment.Center,
    ) {
      if (current != null) {
        AlbumArt(albumId = current.albumId, size = 40, trackUri = current.uri, circular = true)
      } else {
        Icon(Icons.Filled.MusicNote, null, tint = Tokens.AccentDeep, modifier = Modifier.size(20.dp))
      }
    }
    Spacer(Modifier.width(12.dp))
    Column(Modifier.weight(1f)) {
      Text(
        current?.title ?: "未在播放",
        fontSize = 14.sp,
        color = Tokens.TextPrimary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Spacer(Modifier.height(2.dp))
      Text(
        current?.artist ?: "选择一首歌开始播放",
        fontSize = 11.sp,
        color = Tokens.TextTertiary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    Icon(
      Icons.Filled.SkipNext,
      "Next",
      tint = Tokens.IconIdle,
      modifier = Modifier
        .clip(CircleShape)
        .clickable { playback.next() }
        .padding(6.dp)
        .size(20.dp),
    )
    Spacer(Modifier.width(6.dp))
    Icon(
      imageVector = if (playback.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
      contentDescription = "PlayPause",
      tint = Tokens.IconIdle,
      modifier = Modifier
        .clip(CircleShape)
        .clickable { playback.toggle() }
        .padding(6.dp)
        .size(26.dp),
    )
  }
}

/** Playlists tab: create / delete / open a playlist and add the playing track to it. */
@Composable
private fun PlaylistTab(
  playlists: List<com.subplayer.app.data.MusicPlaylist>,
  allTracks: List<TrackItem>,
  onPlay: (List<TrackItem>) -> Unit,
  onCreate: (String) -> Unit,
  onDelete: (Long) -> Unit,
  onAddTrack: (Long, Long) -> Unit,
) {
  var showCreate by remember { mutableStateOf(false) }
  var newName by remember { mutableStateOf("") }
  var expanded by remember { mutableStateOf<Long?>(null) }

  Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
      Row(
        Modifier
          .fillMaxWidth()
          .clickable { showCreate = true }
          .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(Icons.Filled.Add, "新建", tint = Tokens.AccentDeep, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Text("新建歌单", color = Tokens.Title, fontSize = 15.sp)
      }
      LazyColumn(Modifier.fillMaxSize()) {
        items(playlists.size) { i ->
          val list = playlists[i]
          val tracks = list.trackIds.mapNotNull { id -> allTracks.firstOrNull { it.id == id } }
          Column(
            Modifier
              .fillMaxWidth()
              .clickable { expanded = if (expanded == list.id) null else list.id }
              .padding(vertical = 10.dp),
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(Icons.Filled.QueueMusic, null, tint = Tokens.TextTertiary, modifier = Modifier.size(22.dp))
              Spacer(Modifier.width(12.dp))
              Text(
                "${list.name}（${list.trackIds.size}）",
                color = Tokens.Title,
                fontSize = 15.sp,
                modifier = Modifier.weight(1f),
              )
              Icon(
                Icons.Filled.PushPin,
                "播放",
                tint = Tokens.AccentDeep,
                modifier = Modifier
                  .size(22.dp)
                  .clickable { if (tracks.isNotEmpty()) onPlay(tracks) },
              )
              Spacer(Modifier.width(10.dp))
              Icon(
                Icons.Filled.Delete,
                "删除",
                tint = Tokens.TextTertiary,
                modifier = Modifier
                  .size(22.dp)
                  .clickable { onDelete(list.id) },
              )
            }
            if (expanded == list.id) {
              tracks.forEach { track ->
                Text(
                  "${track.title} — ${track.artist}",
                  fontSize = 12.sp,
                  color = Tokens.TextTertiary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.padding(start = 34.dp, top = 6.dp),
                )
              }
              lyricsNotUsedPlaceholder(tracks.firstOrNull()?.id ?: 0L, list.id, onAddTrack)
            }
          }
        }
      }
    }
    if (showCreate) {
      androidx.compose.material3.AlertDialog(
        onDismissRequest = { showCreate = false },
        title = { Text("新建歌单") },
        text = {
          OutlinedTextField(
            value = newName,
            onValueChange = { newName = it },
            singleLine = true,
            label = { Text("歌单名称") },
          )
        },
        confirmButton = {
          TextButton(onClick = {
            onCreate(newName.trim()); newName = ""; showCreate = false
          }) { Text("创建") }
        },
        dismissButton = {
          TextButton(onClick = { showCreate = false }) { Text("取消") }
        },
      )
    }
  }
}

/**
 * "Add current track" shortcut shown when a playlist is expanded. Hidden unless a track
 * is actually playing, so it never adds a bogus id.
 */
@Composable
private fun lyricsNotUsedPlaceholder(
  currentTrackId: Long,
  playlistId: Long,
  onAddTrack: (Long, Long) -> Unit,
) {
  if (currentTrackId <= 0L) return
  Row(
    Modifier
      .padding(start = 34.dp, top = 8.dp)
      .clickable { onAddTrack(playlistId, currentTrackId) },
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(Icons.Filled.PlaylistAdd, null, tint = Tokens.AccentDeep, modifier = Modifier.size(18.dp))
    Spacer(Modifier.width(8.dp))
    Text("把当前歌曲加入本歌单", color = Tokens.AccentDeep, fontSize = 12.sp)
  }
}

/** Favourites tab. */
@Composable
private fun FavoritesTab(
  tracks: List<TrackItem>,
  onPlay: (List<TrackItem>) -> Unit,
  onUnfavorite: (Long) -> Unit,
) {
  if (tracks.isEmpty()) {
    EmptyState(
      icon = Icons.Filled.FavoriteBorder,
      title = "还没有收藏",
      body = "在歌曲列表里点心形图标即可收藏。",
    )
    return
  }
  Box(Modifier.fillMaxSize()) {
    LazyColumn(Modifier.fillMaxSize()) {
      items(tracks.size) { i ->
        TrackRow(
          track = tracks[i],
          playing = false,
          isFavorite = true,
          onToggleFavorite = { onUnfavorite(tracks[i].id) },
          onClick = { onPlay(tracks) },
        )
      }
    }
  }
}
