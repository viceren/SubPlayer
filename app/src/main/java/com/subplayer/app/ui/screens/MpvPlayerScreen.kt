package com.subplayer.app.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.SurroundSound
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.subplayer.app.data.VideoItem
import com.subplayer.app.data.formatDuration
import com.subplayer.app.playback.MpvVideoView
import com.subplayer.app.ui.theme.Tokens
import kotlinx.coroutines.delay

/**
 * MPV playback page — the second engine. Kept separate from [PlayerScreen] so the
 * already-verified Media3 path stays untouched: MPV needs file paths (not
 * content:// URIs) and owns its own surface, controls and progress polling.
 */
@Composable
fun MpvPlayerScreen(
  videos: List<VideoItem>,
  startIndex: Int,
  settings: com.subplayer.app.data.SettingsStore,
  onBack: () -> Unit,
) {
  val context = LocalContext.current
  val prefs = remember { com.subplayer.app.data.PlaybackPrefs(context) }
  var index by remember { mutableStateOf(startIndex.coerceIn(0, (videos.size - 1).coerceAtLeast(0))) }
  var position by remember { mutableLongStateOf(0L) }
  var duration by remember { mutableLongStateOf(0L) }
  var isPaused by remember { mutableStateOf(false) }
  var view by remember { mutableStateOf<MpvVideoView?>(null) }
  var danmakuEnabled by remember { mutableStateOf(true) }
  // Panorama (360) viewer: drag rotates, pinch zooms,  2 taps reset the view.
  var panoramaOn by remember { mutableStateOf(false) }
  var panorama by remember { mutableStateOf(com.subplayer.app.playback.Mpv360Controller.State()) }
  var danmakuItems by remember {
    mutableStateOf<List<com.subplayer.app.data.DanmakuItem>>(emptyList())
  }
  var trackPanel by remember { mutableStateOf<String?>(null) }
  var showCastSheet by remember { mutableStateOf(false) }
  val bookmarks = remember { com.subplayer.app.data.Bookmarks(context) }
  var bookmarksForThisVideo by remember {
    mutableStateOf<List<com.subplayer.app.data.VideoBookmark>>(emptyList())
  }

  // mpv cannot open content:// — copy the picked file to cache, then sub-add it.
  val subtitlePicker = androidx.activity.compose.rememberLauncherForActivityResult(
    contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
  ) { uri ->
    if (uri != null) {
      runCatching {
        val name = "picked-${System.currentTimeMillis()}.srt"
        val target = java.io.File(context.cacheDir, name)
        context.contentResolver.openInputStream(uri)?.use { input ->
          target.outputStream().use { output -> input.copyTo(output) }
        }
        target.takeIf { it.isFile }?.let { view?.addSubtitle(it.absolutePath) }
      }
    }
  }

  BackHandler { onBack() }

  /** MPV needs a filesystem path or a URL; content:// is not supported. */
  fun sourceFor(item: VideoItem): String? {
    val scheme = item.uri.scheme.orEmpty()
    if (scheme == "http" || scheme == "https") return item.uri.toString()
    if (scheme == "file") return item.uri.path
    val relative = item.relativePath.trim('/')
    val candidate = if (relative.isEmpty()) {
      "/storage/emulated/0/${item.name}"
    } else {
      "/storage/emulated/0/$relative/${item.name}"
    }
    return java.io.File(candidate).takeIf { it.isFile }?.absolutePath
  }

  /** Same-stem sidecar subtitle + danmaku discovery, mirroring the Media3 page. */
  fun sidecar(item: VideoItem, extension: String): java.io.File? {
    if (!com.subplayer.app.data.SidecarSubtitles.hasAllFilesAccess()) return null
    val relative = item.relativePath.trim('/')
    val base = item.name.substringBeforeLast('.', item.name)
    val path = if (relative.isEmpty()) {
      "/storage/emulated/0/$base.$extension"
    } else {
      "/storage/emulated/0/$relative/$base.$extension"
    }
    return java.io.File(path).takeIf { it.isFile && it.canRead() }
  }

  LaunchedEffect(index, view) {
    val target = view ?: return@LaunchedEffect
    val item = videos.getOrNull(index) ?: return@LaunchedEffect
    val source = sourceFor(item) ?: return@LaunchedEffect
    target.open(source)

    // Resume (same preference store as the Media3 engine).
    if (settings.resumeEnabled) {
      val resumeAt = prefs.positionOf(item.uri.toString())
      if (resumeAt > 1_000L) target.seekWhenReady(resumeAt / 1000.0)
    }

    // External subtitle: let mpv pick up the sidecar directly.
    if (settings.autoSubtitleEnabled) {
      listOf("srt", "ass", "ssa", "vtt").firstNotNullOfOrNull { ext -> sidecar(item, ext) }?.let { file ->
        target.addSubtitle(file.absolutePath)
      }
      danmakuItems = sidecar(item, "xml")?.let { file ->
        runCatching { com.subplayer.app.data.DanmakuParser.parse(file.readText()) }.getOrDefault(emptyList())
      } ?: emptyList()
    } else {
      danmakuItems = emptyList()
    }
  }

  LaunchedEffect(view) {
    while (true) {
      val target = view
      if (target != null) {
        position = target.position()
        duration = target.duration()
        isPaused = target.isPaused()
      }
      delay(400L)
    }
  }

  DisposableEffect(Unit) {
    onDispose {
      val item = videos.getOrNull(index)
      val ms = view?.position() ?: 0L
      if (item != null && ms > 0L) {
        prefs.savePosition(item.uri.toString(), ms, view?.duration() ?: 0L)
      }
      view?.shutdown()
      view = null
    }
  }

  val current = videos.getOrNull(index)

  // Refresh the bookmark badge whenever the playing item changes.
  LaunchedEffect(current?.uri) {
    bookmarksForThisVideo = bookmarks.forVideo(current?.uri?.toString().orEmpty())
  }

  Box(Modifier.fillMaxSize().background(Color.Black)) {
    if (panoramaOn) {
      Box(
        Modifier
          .align(Alignment.TopCenter)
          .statusBarsPadding()
          .padding(top = 96.dp)
          .clip(RoundedCornerShape(8.dp))
          .background(Color(0x99000000))
          .padding(horizontal = 10.dp, vertical = 5.dp),
      ) {
        Text(
          "yaw %.0f  pitch %.0f  fov %.0f\n拖动旋转·双指缩放·双击重置".format(
            com.subplayer.app.playback.Mpv360Controller.wrapDegrees(panorama.yawDegrees),
            panorama.pitchDegrees,
            panorama.fov,
          ),
          color = Color.White,
          fontSize = 12.sp,
        )
      }
      com.subplayer.app.ui.components.PanoramaGestureLayer(
        state = panorama,
        onStateChange = { next ->
          panorama = next
          view?.setPanoramaState(next)
        },
      )
    }
    AndroidView(
      factory = { ctx ->
        MpvVideoView(ctx).also { created ->
          created.motionInterpolation = settings.mpvInterpolation
          created.hdrPassthrough = settings.mpvHdrHint
          created.deband = settings.mpvDeband
          created.anime4kQuality = settings.mpvAnime4kQuality
          // mpv reads the track gain itself when replaygain is enabled.
          when (settings.replayGainMode) {
            com.subplayer.app.data.ReplayGainMode.TRACK ->
              com.subplayer.app.playback.MPVLibCompat.setOption("replaygain", "track")
            com.subplayer.app.data.ReplayGainMode.ALBUM ->
              com.subplayer.app.playback.MPVLibCompat.setOption("replaygain", "album")
            com.subplayer.app.data.ReplayGainMode.OFF ->
              com.subplayer.app.playback.MPVLibCompat.setOption("replaygain", "no")
          }
          created.hdrToneMapping = settings.hdrToneMapping
          created.hwDecodeMode = settings.hwDecodeMode
          created.start(ctx.filesDir.path, ctx.cacheDir.path)
          created.setSpeed(settings.playbackSpeed)
          created.applyFilterPreset(settings.videoFilter)
          created.setSubtitleDelay(settings.subtitleDelayMs / 1000.0)
          created.setAudioDelay(settings.audioDelayMs / 1000.0)
          view = created
        }
      },
      modifier = Modifier.fillMaxSize(),
    )

    // Danmaku overlay (Compose layer, independent of which engine renders video).
    com.subplayer.app.ui.components.DanmakuOverlay(
      items = danmakuItems,
      positionMs = position,
      enabled = danmakuEnabled,
        config = settings.danmakuConfig,
      modifier = Modifier.fillMaxSize(),
    )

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
        "${index + 1}/${videos.size} • ${current?.name.orEmpty()}",
        color = Color(0xFFD9DCE8),
        fontSize = 15.sp,
      )
      Spacer(Modifier.weight(1f))
      Icon(
        imageVector = if (danmakuEnabled) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
        contentDescription = "Danmaku",
        tint = Color(0xFFDCE0EC),
        modifier = Modifier
          .clip(CircleShape)
          .clickable { danmakuEnabled = !danmakuEnabled }
          .padding(6.dp)
          .size(22.dp),
      )
      Spacer(Modifier.width(8.dp))
      Box(
        Modifier
          .clip(RoundedCornerShape(6.dp))
          .background(Tokens.AccentSoft)
          .padding(horizontal = 8.dp, vertical = 3.dp),
      ) {
        Text("MPV", color = Tokens.AccentDeep, fontSize = 11.sp, fontWeight = FontWeight.Bold)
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
          onValueChange = { view?.seekTo(it / 1000.0) },
          valueRange = 0f..(if (duration > 0L) duration.toFloat() else 1f),
          colors = SliderDefaults.colors(
            thumbColor = Tokens.AccentSoft,
            activeTrackColor = Tokens.PlayerAccent,
            inactiveTrackColor = Color(0xFF2C3247),
          ),
          modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
        )
        Text(formatDuration(duration), color = Color.White, fontSize = 13.sp)
      }

      Spacer(Modifier.size(6.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          Icons.Filled.SkipPrevious,
          "Previous",
          tint = Color(0xFFDCE0EC),
          modifier = Modifier
            .clip(CircleShape)
            .clickable { index = if (index > 0) index - 1 else videos.lastIndex.coerceAtLeast(0) }
            .padding(6.dp)
            .size(24.dp),
        )
        Spacer(Modifier.width(36.dp))
        Icon(
          imageVector = if (isPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
          contentDescription = "PlayPause",
          tint = Color.White,
          modifier = Modifier
            .clip(CircleShape)
            .clickable { view?.setPaused(!isPaused) }
            .padding(6.dp)
            .size(34.dp),
        )
        Spacer(Modifier.width(36.dp))
        Icon(
          Icons.Filled.SkipNext,
          "Next",
          tint = Color(0xFFDCE0EC),
          modifier = Modifier
            .clip(CircleShape)
            .clickable { index = if (index < videos.lastIndex) index + 1 else 0 }
            .padding(6.dp)
            .size(24.dp),
        )
      }

      Spacer(Modifier.size(4.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(22.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          Icons.Filled.SurroundSound,
          "Audio track",
          tint = Color(0xFFDCE0EC),
          modifier = Modifier
            .clip(CircleShape)
            .clickable { trackPanel = "audio" }
            .padding(6.dp)
            .size(24.dp),
        )
        Icon(
          Icons.Filled.Subtitles,
          "Subtitle",
          tint = Color(0xFFDCE0EC),
          modifier = Modifier
            .clip(CircleShape)
            .clickable { trackPanel = "sub" }
            .padding(6.dp)
            .size(24.dp),
        )
        Icon(
          Icons.Filled.Cast,
          "Cast",
          tint = Color(0xFFDCE0EC),
          modifier = Modifier
            .clip(CircleShape)
            .clickable { showCastSheet = true }
            .padding(6.dp)
            .size(24.dp),
        )
        Icon(
          Icons.Filled.Bookmark,
          "Bookmark",
          tint = if (bookmarksForThisVideo.isNotEmpty()) Color(0xFFFFD54F) else Color(0xFFDCE0EC),
          modifier = Modifier
            .clip(CircleShape)
            .clickable {
              val at = (position * 1000).toLong()
              bookmarks.add(current?.uri?.toString().orEmpty(), at)
              bookmarksForThisVideo =
                bookmarks.forVideo(current?.uri?.toString().orEmpty())
            }
            .padding(6.dp)
            .size(24.dp),
        )
      }
    }

    if (trackPanel != null) {
      val type = trackPanel!!
      val list = view?.tracks().orEmpty().filter { it.type == type }
      Box(Modifier.fillMaxSize().background(Color(0x99000000)).clickable { trackPanel = null })
      Column(
        Modifier
          .align(Alignment.BottomCenter)
          .fillMaxWidth()
          .navigationBarsPadding()
          .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
          .background(Color(0xFF17171F))
          .padding(vertical = 14.dp),
      ) {
        Text(
          if (type == "audio") "音轨" else "字幕",
          color = Color.White,
          fontSize = 17.sp,
          fontWeight = FontWeight.SemiBold,
          modifier = Modifier.padding(horizontal = 22.dp, vertical = 8.dp),
        )
        if (type == "sub") {
          Row(
            Modifier.fillMaxWidth()
              .clickable { view?.selectTrack("sub", -1); trackPanel = null }
              .padding(horizontal = 22.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              "关闭字幕",
              color = Color(0xFFE2E5EF),
              fontSize = 15.sp,
              modifier = Modifier.weight(1f),
            )
            if (list.none { it.selected }) {
              Icon(Icons.Filled.Check, null, tint = Tokens.AccentSoft, modifier = Modifier.size(18.dp))
            }
          }
        }
        if (list.isEmpty()) {
          Text(
            "没有可切换的轨道",
            color = Color(0xFF9AA0B4),
            fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 10.dp),
          )
        }
        list.forEach { track ->
          Row(
            Modifier.fillMaxWidth()
              .clickable {
                view?.selectTrack(if (type == "audio") "audio" else "sub", track.id)
                trackPanel = null
              }
              .padding(horizontal = 22.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              buildString {
                append(track.title ?: track.lang ?: "轨道 ${track.id}")
                if (track.external) append("（外挂）")
              },
              color = Color(0xFFE2E5EF),
              fontSize = 15.sp,
              modifier = Modifier.weight(1f),
            )
            if (track.selected) {
              Icon(Icons.Filled.Check, null, tint = Tokens.AccentSoft, modifier = Modifier.size(18.dp))
            }
          }
        }
        if (type == "sub") {
          Row(
            Modifier.fillMaxWidth()
              .clickable {
                trackPanel = null
                subtitlePicker.launch(
                  arrayOf(
                    "application/x-subrip",
                    "text/vtt",
                    "text/x-ssa",
                    "application/octet-stream",
                    "*/*",
                  ),
                )
              }
              .padding(horizontal = 22.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(Icons.Filled.Subtitles, null, tint = Tokens.AccentSoft, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Text("选择字幕文件…", color = Tokens.AccentSoft, fontSize = 14.sp)
          }
        }
      }
    }

    if (showCastSheet) {
      // Renderers can only fetch HTTP: local files go through the LAN bridge.
      // Publish once per (sheet, item) — recomposition must not register again.
      val item = videos.getOrNull(index)
      val castUrl: String? = remember(showCastSheet, index) {
        if (!showCastSheet) return@remember null
        val source = item?.let { sourceFor(it) } ?: return@remember null
        if (source.startsWith("http")) {
          source
        } else {
          val file = java.io.File(source)
          if (file.isFile) com.subplayer.app.data.LocalMediaServer.publish(file, file.name) else null
        }
      }
      com.subplayer.app.ui.components.CastSheet(
        mediaUrl = castUrl.orEmpty(),
        mediaTitle = item?.name.orEmpty(),
        onDismiss = { showCastSheet = false },
        onCast = { device ->
          showCastSheet = false
          val url = castUrl
          if (!url.isNullOrBlank()) {
            android.util.Log.d("MpvPlayerScreen", "cast to ${device.friendlyName}: $url")
            com.subplayer.app.data.DlnaClient.play(device, url, item?.name.orEmpty())
          } else {
            android.util.Log.w("MpvPlayerScreen", "cast skipped: no playable URL")
          }
        },
      )
    }
  }
}
