package com.subplayer.app.ui

import android.content.ComponentName
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.subplayer.app.data.TrackItem
import com.subplayer.app.playback.PlaybackService

/**
 * Session-scoped audio state. The actual ExoPlayer lives in [PlaybackService] so
 * playback survives leaving the app and can be controlled from the notification
 * and lock screen. This state connects to that service through a MediaController.
 */
class MusicPlaybackState(context: Context) {

  private val controllerFuture: ListenableFuture<MediaController>
  private var controller: MediaController? = null

  /** Exposed so UI can observe connection state and call Player methods when ready. */
  var player by mutableStateOf<Player?>(null)
    private set

  var queue by mutableStateOf<List<TrackItem>>(emptyList())
    private set
  var index by mutableIntStateOf(-1)
    private set
  var isPlaying by mutableStateOf(false)
    private set

  val current: TrackItem? get() = queue.getOrNull(index)

  private var pending: Pair<List<TrackItem>, Int>? = null
  private val listener = object : Player.Listener {
    override fun onIsPlayingChanged(playing: Boolean) {
      isPlaying = playing
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
      val active = player?.currentMediaItemIndex ?: -1
      if (active in queue.indices) index = active
    }
  }

  init {
    val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
    controllerFuture = MediaController.Builder(context, token).buildAsync()
    controllerFuture.addListener(
      {
        runCatching { controllerFuture.get() }.getOrNull()?.let { connected ->
          controller = connected
          connected.addListener(listener)
          player = connected
          isPlaying = connected.isPlaying
          pending?.let { (list, start) -> doPlay(list, start) }
          pending = null
        }
      },
      // Run the callback on the caller thread; Media3 hands us a completed future.
      java.util.concurrent.Executor { command -> command.run() },
    )
  }

  fun play(list: List<TrackItem>, startIndex: Int) {
    queue = list
    index = startIndex.coerceIn(0, list.lastIndex.coerceAtLeast(0))
    val active = player
    if (active == null) {
      pending = list to index
    } else {
      doPlay(list, index)
    }
  }

  private fun doPlay(list: List<TrackItem>, startIndex: Int) {
    val active = player ?: return
    if (list.isEmpty()) return
    val safe = startIndex.coerceIn(0, list.lastIndex)
    // Attach title/artist metadata so the MediaSession notification shows the
    // real track name instead of the generic app name.
    val items = list.map { track ->
      MediaItem.Builder()
        .setUri(track.uri)
        .setMediaMetadata(
          androidx.media3.common.MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .build(),
        )
        .build()
    }
    active.setMediaItems(items, safe, 0L)
    active.prepare()
    active.play()
  }

  fun toggle() {
    val active = player ?: return
    if (queue.isEmpty()) return
    if (active.isPlaying) active.pause() else active.play()
  }

  fun next() {
    val active = player ?: return
    if (queue.isEmpty()) return
    if (active.hasNextMediaItem()) {
      active.seekToNextMediaItem()
    } else {
      index = 0
      active.seekTo(0, 0L)
      active.play()
    }
  }

  /**
   * Push the current lyric line into the session metadata so the lock screen and
   * notification show live lyrics instead of the static track title.
   */
  fun updateLyrics(line: String) {
    val player = player ?: return
    val current = player.currentMediaItem ?: return
    val metadata = current.mediaMetadata
      .buildUpon()
      .setSubtitle(line.ifBlank { null })
      .build()
    player.replaceMediaItem(
      player.currentMediaItemIndex,
      current.buildUpon().setMediaMetadata(metadata).build(),
    )
  }

  fun release() {
    controller?.let { connected ->
      runCatching { connected.removeListener(listener) }
      MediaController.releaseFuture(controllerFuture)
    }
    controller = null
    player = null
  }
}

@Composable
fun rememberMusicPlayback(): MusicPlaybackState {
  val context = LocalContext.current
  val state = remember { MusicPlaybackState(context) }
  DisposableEffect(Unit) {
    onDispose { state.release() }
  }
  return state
}
