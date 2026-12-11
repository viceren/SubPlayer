package com.subplayer.app.ui.screens

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import android.os.Build
import android.provider.OpenableColumns
import android.provider.Settings
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicNone
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Loop
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPicture
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.SurroundSound
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.text.CueGroup
import androidx.media3.exoplayer.ExoPlayer
import com.subplayer.app.data.PlaybackPrefs
import com.subplayer.app.data.SidecarSubtitles
import com.subplayer.app.data.VideoItem
import com.subplayer.app.data.formatDuration
import com.subplayer.app.ui.theme.Tokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

/** Short-lived feedback for quick toggles that have no other visible affordance. */
private fun showToast(context: android.content.Context, message: String) {
  android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
}

private enum class SheetMode { None, Subtitle, Audio, Playlist }

/** How the video fills the surface: fit inside, fill (stretch), or crop to fill. */
private enum class ZoomMode(val label: String) {
  FIT("适应屏幕"),
  FILL("拉伸填充"),
  CROP("裁剪填充"),
}

/**
 * Full-screen player. Mirrors the reference layout: top bar with
 * "index/total • filename", a timeline, a centred transport row, and a
 * scrollable tool row underneath.
 *
 * P2 additions: external subtitle loading (SAF), subtitle/audio track
 * selection, and per-file resume.
 */
@Composable
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
fun PlayerScreen(
  videos: List<VideoItem>,
  startIndex: Int,
  headers: Map<String, String> = emptyMap(),
  remoteSubtitles: Map<String, String> = emptyMap(),
  resumeEnabled: Boolean = true,
  autoSubtitleEnabled: Boolean = true,
  settings: com.subplayer.app.data.SettingsStore,
  onBack: () -> Unit,
) {
  val context = LocalContext.current
  val prefs = remember { PlaybackPrefs(context) }

  var index by remember { mutableStateOf(startIndex.coerceIn(0, (videos.size - 1).coerceAtLeast(0))) }
  val currentIndex by rememberUpdatedState(index)

  var isPlaying by remember { mutableStateOf(false) }
  var position by remember { mutableLongStateOf(0L) }
  var duration by remember { mutableLongStateOf(0L) }
  var videoAspect by remember { mutableFloatStateOf(16f / 9f) }
  var externalSubtitle by remember { mutableStateOf<Uri?>(null) }
  var sidecarFile by remember { mutableStateOf<File?>(null) }
  var tracks by remember { mutableStateOf(Tracks.EMPTY) }
  var cueText by remember { mutableStateOf("") }
  var sheet by remember { mutableStateOf(SheetMode.None) }
  var danmakuEnabled by remember { mutableStateOf(true) }
  var danmakuItems by remember { mutableStateOf<List<com.subplayer.app.data.DanmakuItem>>(emptyList()) }
  var showCastSheet by remember { mutableStateOf(false) }
  var aiSubtitleOn by remember { mutableStateOf(false) }
  var offlineGenBusy by remember { mutableStateOf(false) }
  var offlineGenProgress by remember { mutableStateOf(0f) }
  var aiSubtitleText by remember { mutableStateOf("") }
  var repeatMode by remember { mutableStateOf(com.subplayer.app.data.RepeatMode.OFF) }
  val repeatModeRef = rememberUpdatedState(repeatMode)
  var zoomMode by remember { mutableStateOf(ZoomMode.FIT) }
  var audioOnly by remember { mutableStateOf(false) }
  var showMediaInfo by remember { mutableStateOf(false) }
  var surfaceViewRef by remember { mutableStateOf<android.view.SurfaceView?>(null) }
  val aiEngine = remember { com.subplayer.app.playback.AiSubtitleEngine(context) }

  // Offline ASR: download weights on demand, then transcribe and attach as a subtitle.
  val offlineScope = rememberCoroutineScope()
  fun generateOfflineSubtitles() {
    if (offlineGenBusy) return
    val item = videos.getOrNull(index) ?: return
    offlineGenBusy = true
    offlineGenProgress = 0f
    offlineScope.launch {
      val model = com.subplayer.app.ai.SENSE_VOICE_MODEL
      val store = com.subplayer.app.ai.AsrModelStore(context)
      val downloader = com.subplayer.app.ai.AsrModelDownloader(context, store)
      val engine = com.subplayer.app.ai.OfflineSubtitleEngine(context, store)

      if (!store.isReady(model)) {
        showToast(context, "正在下载语音模型（约 ${model.approxSizeMB}MB）")
        val dl = downloader.download(model) { offlineGenProgress = it * 0.5f }
        if (dl.isFailure) {
          offlineGenBusy = false
          showToast(context, "模型下载失败：${dl.exceptionOrNull()?.message}")
          return@launch
        }
      }
      showToast(context, "正在识别语音（可继续播放）")
      val result = engine.transcribe(item.uri, model) { offlineGenProgress = 0.5f + it * 0.5f }
      offlineGenBusy = false
      result.onSuccess { cues ->
        if (cues.isEmpty()) {
          showToast(context, "未识别到语音")
        } else {
          val srt = engine.writeSrt(cues, "offline_${System.currentTimeMillis()}.srt")
          externalSubtitle = Uri.fromFile(srt)
          showToast(context, "已生成 ${cues.size} 条字幕")
        }
      }.onFailure { showToast(context, "识别失败：${it.message}") }
    }
  }

  val audioPermissionLauncher = rememberLauncherForActivityResult(
    contract = androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
  ) { granted ->
    if (granted) {
      aiSubtitleOn = true
      aiEngine.start()
    }
  }

  fun toggleAiSubtitle() {
    if (!aiSubtitleOn) {
      val granted = android.content.pm.PackageManager.PERMISSION_GRANTED ==
        androidx.core.content.ContextCompat.checkSelfPermission(
          context,
          android.Manifest.permission.RECORD_AUDIO,
        )
      if (!granted) {
        audioPermissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
        return
      }
      aiSubtitleOn = true
      aiEngine.start()
    } else {
      aiSubtitleOn = false
      aiEngine.stop()
      aiSubtitleText = ""
    }
  }

  LaunchedEffect(aiEngine.text) {
    aiSubtitleText = aiEngine.text.value
  }

  // Auto-load a same-stem .xml/.json danmaku file sitting next to the video.
  LaunchedEffect(index) {
    val item = videos.getOrNull(index)
    danmakuItems = if (item != null && com.subplayer.app.data.SidecarSubtitles.hasAllFilesAccess()) {
      val base = item.name.substringBeforeLast('.', item.name)
      val candidates = listOf("$base.xml", "$base.json", "danmaku.xml")
      val found = candidates.firstNotNullOfOrNull { filename ->
        val relative = item.relativePath.trim('/')
        val path = if (relative.isEmpty()) "/storage/emulated/0/$filename"
                   else "/storage/emulated/0/$relative/$filename"
        val file = java.io.File(path)
        if (file.isFile && file.canRead()) runCatching { file.readText() }.getOrNull() else null
      }
      found?.let { com.subplayer.app.data.DanmakuParser.parse(it) } ?: emptyList()
    } else {
      emptyList()
    }
  }

  val player = remember {
    val httpFactory = androidx.media3.datasource.DefaultHttpDataSource.Factory()
      .setAllowCrossProtocolRedirects(true)
    if (headers.isNotEmpty()) httpFactory.setDefaultRequestProperties(headers)
    // DefaultDataSource picks per-URI (content://, file://, http(s)://); a bare
    // HTTP factory would reject local MediaStore URIs with "unknown protocol: content".
    val dataSourceFactory = androidx.media3.datasource.DefaultDataSource.Factory(context, httpFactory)
    ExoPlayer.Builder(context)
      .setMediaSourceFactory(
        androidx.media3.exoplayer.source.DefaultMediaSourceFactory(dataSourceFactory),
      )
      .build()
  }

  val subtitlePicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri ->
    if (uri != null) {
      runCatching {
        context.contentResolver.takePersistableUriPermission(
          uri,
          Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )
      }
      externalSubtitle = uri
      prefs.setLastExternalSubtitle(uri.toString())
    }
  }

  // Persisted playback speed preference.
  LaunchedEffect(settings.playbackSpeed) {
    player.setPlaybackSpeed(settings.playbackSpeed)
  }
  DisposableEffect(Unit) {
    val listener = object : Player.Listener {
      override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_ENDED) {
          videos.getOrNull(currentIndex)?.let { prefs.clearPosition(it.uri.toString()) }
          when (repeatModeRef.value) {
            com.subplayer.app.data.RepeatMode.ONE -> {
              // Replay the current item from the start.
              player.seekTo(0)
              player.play()
            }
            com.subplayer.app.data.RepeatMode.ALL -> {
              if (videos.isNotEmpty()) index = (index + 1) % videos.size
            }
            com.subplayer.app.data.RepeatMode.OFF -> {
              if (index + 1 < videos.size) index += 1
            }
          }
        }
      }

      override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
        if (videoSize.height > 0 && videoSize.width > 0) {
          videoAspect = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
        }
      }

      override fun onTracksChanged(tracksSnapshot: Tracks) {
        tracks = tracksSnapshot
      }

      override fun onCues(cueGroup: CueGroup) {
        cueText = cueGroup.cues.joinToString("\n") { it.text?.toString().orEmpty() }.trim()
      }
    }
    player.addListener(listener)
    onDispose {
      runCatching {
        val uri = videos.getOrNull(index)?.uri?.toString()
        if (uri != null && player.currentPosition > 0L) {
          prefs.savePosition(uri, player.currentPosition, player.duration)
        }
      }
      player.removeListener(listener)
      player.release()
      aiEngine.release()
    }
  }

  // (Re)load whenever the item or the chosen external subtitle changes.
  LaunchedEffect(index, externalSubtitle) {
    val item = videos.getOrNull(index) ?: return@LaunchedEffect
    val found = if (autoSubtitleEnabled) {
      withContext(Dispatchers.IO) { SidecarSubtitles.findFor(item) }
    } else {
      null
    }
    android.util.Log.d(
      "SubPlayer",
      "sidecar item=${item.name} rel=${item.relativePath} access=${SidecarSubtitles.hasAllFilesAccess()} found=$found",
    )
    sidecarFile = found
    val remoteSubtitle = if (autoSubtitleEnabled) {
      remoteSubtitles[item.uri.toString()]?.let { it.toUri() }
    } else {
      null
    }
    val subtitleUri = externalSubtitle ?: remoteSubtitle ?: found?.let { Uri.fromFile(it) }
    val mediaItem = buildMediaItem(context, item, subtitleUri)
    val resume = if (resumeEnabled) prefs.positionOf(item.uri.toString()) else 0L
    player.setMediaItem(mediaItem)
    player.prepare()
    if (resume > 1_000L) player.seekTo(resume)
    player.playWhenReady = true
    prefs.setLastUri(item.uri.toString())
  }

  LaunchedEffect(player) {
    while (true) {
      isPlaying = player.isPlaying
      position = player.currentPosition.coerceAtLeast(0L)
      val reported = player.duration
      duration = if (reported > 0L) reported else 0L
      val uri = videos.getOrNull(currentIndex)?.uri?.toString()
      if (uri != null && position > 0L) prefs.savePosition(uri, position, duration)
      delay(1_000L)
    }
  }

  val current = videos.getOrNull(index)
  val textGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
  val audioGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }

  // Hardware BACK must leave the player instead of closing the activity.
  BackHandler { onBack() }

  // Technical info page replaces the player UI while open.
  if (showMediaInfo) {
    val infoItem = videos.getOrNull(index)
    if (infoItem != null) {
      MediaInfoScreen(
        uri = infoItem.uri,
        displayName = infoItem.name,
        onBack = { showMediaInfo = false },
      )
      return
    }
  }

  Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
    AndroidView(
      factory = { ctx ->
        SurfaceView(ctx).also { player.setVideoSurfaceView(it); surfaceViewRef = it }
      },
      modifier = when (zoomMode) {
        ZoomMode.FIT -> Modifier.aspectRatio(videoAspect, matchHeightConstraintsFirst = videoAspect < 1f)
        // FILL/CROP: take the whole surface and let the surface scale the picture.
        ZoomMode.FILL -> Modifier.fillMaxSize()
        ZoomMode.CROP -> Modifier.fillMaxSize()
      },
    )

    // Danmaku overlay above the video, below the controls.
    com.subplayer.app.ui.components.DanmakuOverlay(
      items = danmakuItems,
      positionMs = position,
      enabled = danmakuEnabled,
        config = settings.danmakuConfig,
      modifier = Modifier.fillMaxSize(),
    )

    // AI real-time subtitle overlay (SpeechRecognizer result).
    if (aiSubtitleOn && aiSubtitleText.isNotBlank()) {
      Box(
        modifier = Modifier
          .align(Alignment.BottomCenter)
          .fillMaxWidth()
          .padding(bottom = 268.dp, start = 32.dp, end = 32.dp),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = aiSubtitleText,
          color = Color.White,
          fontSize = 20.sp,
          lineHeight = 27.sp,
          textAlign = androidx.compose.ui.text.style.TextAlign.Center,
          modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0x59000000))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        )
      }
    }

    Row(
      modifier = Modifier
        .align(Alignment.TopCenter)
        .fillMaxWidth()
        .statusBarsPadding()
        .padding(horizontal = 16.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        Icons.AutoMirrored.Filled.ArrowBack,
        "Back",
        tint = Color.White,
        modifier = Modifier
          .clip(CircleShape)
          .clickable(onClick = onBack)
          .padding(8.dp)
          .size(26.dp),
      )
      Spacer(Modifier.width(12.dp))
      Text(
        text = "${index + 1}/${videos.size} • ${current?.name ?: ""}",
        color = Color(0xFFD9DCE8),
        fontSize = 15.sp,
      )
    }

    // Subtitle overlay: media3 renders cues only through its own SubtitleView, so a
    // bare SurfaceView needs this layer to show external/sidecar text tracks.
    if (cueText.isNotEmpty()) {
      Box(
        modifier = Modifier
          .align(Alignment.BottomCenter)
          .fillMaxWidth()
          .padding(bottom = 268.dp, start = 32.dp, end = 32.dp),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = cueText,
          color = Color.White,
          fontSize = 19.sp,
          lineHeight = 26.sp,
          textAlign = androidx.compose.ui.text.style.TextAlign.Center,
          style = androidx.compose.ui.text.TextStyle(
            shadow = androidx.compose.ui.graphics.Shadow(
              color = Color.Black,
              offset = androidx.compose.ui.geometry.Offset(0f, 2f),
              blurRadius = 6f,
            ),
          ),
          modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0x59000000))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        )
      }
    }

    Column(
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .fillMaxWidth()
        .navigationBarsPadding()
        .background(Color(0xE6000000))
        .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(formatDuration(position), color = Color.White, fontSize = 13.sp)
        Slider(
          value = if (duration > 0L) position.toFloat().coerceIn(0f, duration.toFloat()) else 0f,
          onValueChange = { player.seekTo(it.toLong()) },
          valueRange = 0f..(if (duration > 0L) duration.toFloat() else 1f),
          colors = SliderDefaults.colors(
            thumbColor = Tokens.AccentSoft,
            activeTrackColor = Tokens.PlayerAccent,
            inactiveTrackColor = Color(0xFF2C3247),
          ),
          modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
        )
        Text(
          formatDuration(if (duration > 0L) duration else (current?.durationMs ?: 0L)),
          color = Color.White,
          fontSize = 13.sp,
        )
      }

      Spacer(Modifier.height(6.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        PlayerTool(Icons.Filled.SkipPrevious, "Previous") {
          index = if (index > 0) index - 1 else videos.lastIndex.coerceAtLeast(0)
        }
        Spacer(Modifier.width(36.dp))
        Icon(
          imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
          contentDescription = "PlayPause",
          tint = Color.White,
          modifier = Modifier
            .clip(CircleShape)
            .clickable {
              if (player.isPlaying) player.pause() else player.play()
            }
            .padding(6.dp)
            .size(34.dp),
        )
        Spacer(Modifier.width(36.dp))
        PlayerTool(Icons.Filled.SkipNext, "Next") {
          index = if (index < videos.lastIndex) index + 1 else 0
        }
      }

      Spacer(Modifier.height(4.dp))

      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(22.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        PlayerTool(Icons.Filled.PlaylistPlay, "Playlist") { sheet = SheetMode.Playlist }
        PlayerTool(Icons.Filled.ZoomOutMap, "Zoom") {
          zoomMode = when (zoomMode) {
            ZoomMode.FIT -> ZoomMode.FILL
            ZoomMode.FILL -> ZoomMode.CROP
            ZoomMode.CROP -> ZoomMode.FIT
          }
          showToast(context, zoomMode.label)
        }
        PlayerTool(Icons.Filled.VideoLibrary, "Decoder") { showMediaInfo = true }
        PlayerTool(Icons.Filled.PictureInPicture, "PiP") {
          val activity = context as? android.app.Activity
          if (activity == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            showToast(context, "画中画不可用")
          } else {
            runCatching {
              val ratio = if (videoAspect >= 1f) {
                android.util.Rational(videoAspect.toInt().coerceAtLeast(1), 1)
              } else {
                android.util.Rational(1, (1f / videoAspect).toInt().coerceAtLeast(1))
              }
              val params = android.app.PictureInPictureParams.Builder()
                .setAspectRatio(ratio)
                .build()
              if (!activity.enterPictureInPictureMode(params)) {
                showToast(context, "进入画中画失败")
              }
            }.onFailure { showToast(context, "画中画不可用") }
          }
        }
        PlayerTool(Icons.Filled.Cast, "Cast") { showCastSheet = true }
        PlayerTool(Icons.Filled.SurroundSound, "Audio track") { sheet = SheetMode.Audio }
        PlayerTool(Icons.Filled.Subtitles, "Subtitle") { sheet = SheetMode.Subtitle }
        PlayerTool(
          if (danmakuEnabled) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
          "Danmaku",
        ) { danmakuEnabled = !danmakuEnabled }
        PlayerTool(
          if (aiSubtitleOn) Icons.Filled.Mic else Icons.Filled.MicNone,
          if (offlineGenBusy) "AI Subtitle ${(offlineGenProgress * 100).toInt()}%" else "AI Subtitle",
        ) {
          // Tap toggles live captions; when live is off and a track is loaded the same
          // control starts an offline transcription pass instead.
          if (aiSubtitleOn) toggleAiSubtitle() else generateOfflineSubtitles()
        }
        PlayerTool(
          if (repeatMode == com.subplayer.app.data.RepeatMode.ONE) {
            Icons.Filled.RepeatOne
          } else {
            Icons.Filled.Loop
          },
          "Loop",
        ) {
          repeatMode = when (repeatMode) {
            com.subplayer.app.data.RepeatMode.OFF -> com.subplayer.app.data.RepeatMode.ALL
            com.subplayer.app.data.RepeatMode.ALL -> com.subplayer.app.data.RepeatMode.ONE
            com.subplayer.app.data.RepeatMode.ONE -> com.subplayer.app.data.RepeatMode.OFF
          }
          showToast(
            context,
            when (repeatMode) {
              com.subplayer.app.data.RepeatMode.OFF -> "不循环"
              com.subplayer.app.data.RepeatMode.ALL -> "列表循环"
              com.subplayer.app.data.RepeatMode.ONE -> "单曲循环"
            },
          )
        }
        PlayerTool(
          if (audioOnly) Icons.Filled.Headphones else Icons.Filled.VolumeUp,
          "Audio mode",
        ) {
          audioOnly = !audioOnly
          player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, audioOnly)
            .build()
          showToast(context, if (audioOnly) "仅音频播放" else "恢复视频")
        }
        PlayerTool(Icons.Filled.ContentCut, "Screenshot") {
          val target = surfaceViewRef
          if (target == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            showToast(context, "截图不可用")
          } else {
            captureSurface(target, context) { ok ->
              showToast(context, if (ok) "已保存到相册" else "截图失败")
            }
          }
        }
      }
    }

    when (sheet) {
      SheetMode.None -> Unit
      SheetMode.Subtitle -> TrackSheet(
        title = "字幕",
        onDismiss = { sheet = SheetMode.None },
        rows = buildList {
          add(TrackRow("关闭字幕", textGroups.none { group -> group.isSelected }))
          textGroups.forEach { group ->
            for (i in 0 until group.length) {
              val label = trackLabel(group.getTrackFormat(i), i, "字幕轨")
              add(TrackRow(label, group.isSelected && group.isTrackSelected(i)))
            }
          }
        },
        onSelect = { rowIndex ->
          if (rowIndex == 0) {
            disableTrackType(player, C.TRACK_TYPE_TEXT, true)
          } else {
            var cursor = 0
            textGroups.forEach { group ->
              for (i in 0 until group.length) {
                cursor++
                if (cursor == rowIndex) overrideTrack(player, C.TRACK_TYPE_TEXT, group, i)
              }
            }
          }
          sheet = SheetMode.None
        },
        extras = run {
          val list = mutableListOf<Pair<String, () -> Unit>>()
          list += "选择字幕文件…" to {
            sheet = SheetMode.None
            subtitlePicker.launch(
              arrayOf(
                MimeTypes.APPLICATION_SUBRIP,
                MimeTypes.TEXT_VTT,
                MimeTypes.TEXT_SSA,
                "application/octet-stream",
                "*/*",
              ),
            )
          }
          sidecarFile?.let { file ->
            list += "已自动加载：${file.name}" to { sheet = SheetMode.None }
          }
          if (!SidecarSubtitles.hasAllFilesAccess()) {
            list += "授予文件访问权限（自动加载同名字幕）" to {
              sheet = SheetMode.None
              runCatching {
                val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                  Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    "package:${context.packageName}".toUri(),
                  )
                } else {
                  Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())
                }
                context.startActivity(intent)
              }
            }
          }
          list
        },
      )

      SheetMode.Audio -> TrackSheet(
        title = "音轨",
        onDismiss = { sheet = SheetMode.None },
        rows = buildList {
          audioGroups.forEach { group ->
            for (i in 0 until group.length) {
              val label = trackLabel(group.getTrackFormat(i), i, "音轨")
              add(TrackRow(label, group.isSelected && group.isTrackSelected(i)))
            }
          }
        },
        onSelect = { rowIndex ->
          var cursor = 0
          audioGroups.forEach { group ->
            for (i in 0 until group.length) {
              if (cursor == rowIndex) overrideTrack(player, C.TRACK_TYPE_AUDIO, group, i)
              cursor++
            }
          }
          sheet = SheetMode.None
        },
        extras = emptyList(),
      )
      SheetMode.Playlist -> TrackSheet(
        title = "播放列表 · ${index + 1}/${videos.size}",
        onDismiss = { sheet = SheetMode.None },
        rows = videos.mapIndexed { i, item ->
          val playing = i == index
          TrackRow(
            (if (playing) "▶ " else "") + item.name,
            playing,
          )
        },
        onSelect = { rowIndex ->
          if (rowIndex in videos.indices && rowIndex != index) index = rowIndex
          sheet = SheetMode.None
        },
        extras = emptyList(),
      )
    }

    if (showCastSheet) {
      // Renderers can only fetch HTTP; local MediaStore items go through the LAN bridge.
      val castItem = current
      val castUrl: String = remember(showCastSheet, index) {
        if (!showCastSheet || castItem == null) {
          ""
        } else {
          val uri = castItem.uri
          val scheme = uri.scheme.orEmpty()
          if (scheme == "http" || scheme == "https") {
            uri.toString()
          } else {
            val relative = castItem.relativePath.trim('/')
            val path = if (relative.isEmpty()) {
              "/storage/emulated/0/${castItem.name}"
            } else {
              "/storage/emulated/0/$relative/${castItem.name}"
            }
            val file = java.io.File(path)
            if (file.isFile) {
              com.subplayer.app.data.LocalMediaServer.publish(file, file.name).orEmpty()
            } else {
              ""
            }
          }
        }
      }
      com.subplayer.app.ui.components.CastSheet(
        mediaUrl = castUrl,
        mediaTitle = current?.name.orEmpty(),
        onDismiss = { showCastSheet = false },
        onCast = { device ->
          showCastSheet = false
          if (castUrl.isNotBlank()) {
            android.util.Log.d("SubPlayer", "cast to ${device.friendlyName}: $castUrl")
            runCatching { com.subplayer.app.data.DlnaClient.play(device, castUrl, current?.name.orEmpty()) }
          }
        },
      )
    }
  }
}

private data class TrackRow(val label: String, val selected: Boolean)

@Composable
private fun TrackSheet(
  title: String,
  rows: List<TrackRow>,
  onSelect: (Int) -> Unit,
  onDismiss: () -> Unit,
  extras: List<Pair<String, () -> Unit>>,
) {
  Box(Modifier.fillMaxSize()) {
    Box(
      Modifier
        .fillMaxSize()
        .background(Color(0x99000000))
        .clickable(onClick = onDismiss),
    )
    Column(
      Modifier
        .align(Alignment.BottomCenter)
        .fillMaxWidth()
        .navigationBarsPadding()
        .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
        .background(Color(0xFF17171F))
        .padding(vertical = 16.dp),
    ) {
      Text(
        title,
        color = Color.White,
        fontSize = 17.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(horizontal = 22.dp, vertical = 8.dp),
      )
      if (rows.isEmpty()) {
        Text(
          "没有可用的轨道",
          color = Color(0xFF9AA0B4),
          fontSize = 14.sp,
          modifier = Modifier.padding(horizontal = 22.dp, vertical = 10.dp),
        )
      }
      rows.forEachIndexed { i, row ->
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clickable { onSelect(i) }
            .padding(horizontal = 22.dp, vertical = 14.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(row.label, color = Color(0xFFE2E5EF), fontSize = 15.sp)
          Spacer(Modifier.weight(1f))
          if (row.selected) {
            Icon(Icons.Filled.Check, null, tint = Tokens.AccentSoft, modifier = Modifier.size(20.dp))
          }
        }
      }
      extras.forEach { (label, action) ->
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = action)
            .padding(horizontal = 22.dp, vertical = 14.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(Icons.Filled.Subtitles, null, tint = Tokens.AccentSoft, modifier = Modifier.size(20.dp))
          Spacer(Modifier.width(10.dp))
          Text(label, color = Tokens.AccentSoft, fontSize = 14.sp)
        }
      }
    }
  }
}

private fun trackLabel(format: androidx.media3.common.Format?, position: Int, kind: String): String {
  val label = format?.label?.takeIf { it.isNotBlank() }
  if (label != null) return label
  val language = format?.language?.takeIf { it.isNotBlank() && it != "und" }
  if (language != null) return "$kind · $language"
  return "$kind ${position + 1}"
}

private fun overrideTrack(
  player: ExoPlayer,
  trackType: Int,
  group: Tracks.Group,
  trackIndex: Int,
) {
  val builder = player.trackSelectionParameters.buildUpon()
    .setTrackTypeDisabled(trackType, false)
    .clearOverridesOfType(trackType)
    .addOverride(TrackSelectionOverride(group.mediaTrackGroup, trackIndex))
  player.trackSelectionParameters = builder.build()
}

private fun disableTrackType(player: ExoPlayer, trackType: Int, disabled: Boolean) {
  player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
    .clearOverridesOfType(trackType)
    .setTrackTypeDisabled(trackType, disabled)
    .build()
}

private fun buildMediaItem(
  context: android.content.Context,
  video: VideoItem,
  subtitle: Uri?,
): MediaItem {
  val builder = MediaItem.Builder().setUri(video.uri)
  if (subtitle != null) {
    builder.setSubtitleConfigurations(
      listOf(
        MediaItem.SubtitleConfiguration.Builder(subtitle)
          .setMimeType(subtitleMimeType(context.contentResolver, subtitle))
          .setLanguage("und")
          .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
          .build(),
      ),
    )
  }
  return builder.build()
}

private fun subtitleMimeType(resolver: ContentResolver, uri: Uri): String {
  val name = runCatching {
    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
      if (cursor.moveToFirst()) cursor.getString(0) else null
    }
  }.getOrNull()?.lowercase().orEmpty()

  return when {
    name.endsWith(".vtt") -> MimeTypes.TEXT_VTT
    name.endsWith(".ass") || name.endsWith(".ssa") -> MimeTypes.TEXT_SSA
    else -> MimeTypes.APPLICATION_SUBRIP
  }
}

@Composable
private fun PlayerTool(icon: ImageVector, description: String, onClick: () -> Unit) {
  Icon(
    imageVector = icon,
    contentDescription = description,
    tint = Color(0xFFDCE0EC),
    modifier = Modifier
      .clip(CircleShape)
      .clickable(onClick = onClick)
      .padding(6.dp)
      .size(24.dp),
  )
}
/**
 * Copy the current video frame out of a SurfaceView via PixelCopy and save it to the
 * gallery. Surfaces cannot be captured with `View.draw()`, so PixelCopy is required.
 */
private fun captureSurface(
  surfaceView: android.view.SurfaceView,
  context: android.content.Context,
  onDone: (Boolean) -> Unit,
) {
  val width = surfaceView.width
  val height = surfaceView.height
  if (width <= 0 || height <= 0) {
    onDone(false)
    return
  }
  val bitmap = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
  val handler = android.os.Handler(android.os.Looper.getMainLooper())
  android.view.PixelCopy.request(
    surfaceView,
    bitmap,
    { copyResult ->
      if (copyResult != android.view.PixelCopy.SUCCESS) {
        onDone(false)
        return@request
      }
      val saved = runCatching {
        val name = "subplayer_${System.currentTimeMillis()}.png"
        val values = android.content.ContentValues().apply {
          put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, name)
          put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/png")
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "Pictures/SubPlayer")
            put(android.provider.MediaStore.Images.Media.IS_PENDING, 1)
          }
        }
        val uri = context.contentResolver.insert(
          android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
          values,
        ) ?: return@runCatching false
        context.contentResolver.openOutputStream(uri)?.use { out ->
          bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
        } ?: return@runCatching false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          values.clear()
          values.put(android.provider.MediaStore.Images.Media.IS_PENDING, 0)
          context.contentResolver.update(uri, values, null, null)
        }
        true
      }.getOrDefault(false)
      bitmap.recycle()
      onDone(saved)
    },
    handler,
  )
}
