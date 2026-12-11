package com.subplayer.app.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.subplayer.app.data.AudioRepository
import com.subplayer.app.data.FolderItem
import com.subplayer.app.data.MediaRepository
import com.subplayer.app.data.RemoteConnection
import com.subplayer.app.data.RemoteStore
import com.subplayer.app.data.SettingsStore
import com.subplayer.app.data.ThemeMode
import com.subplayer.app.data.VideoEngine
import com.subplayer.app.data.TrackItem
import com.subplayer.app.data.VideoItem
import com.subplayer.app.data.WebDavClient
import com.subplayer.app.data.RemoteAccess
import com.subplayer.app.ui.components.AppMark
import com.subplayer.app.ui.screens.AddConnectionDialog
import com.subplayer.app.ui.screens.FolderScreen
import com.subplayer.app.ui.screens.DownloadScreen
import com.subplayer.app.ui.screens.HomeScreen
import com.subplayer.app.ui.screens.IptvScreen
import com.subplayer.app.ui.screens.MpvPlayerScreen
import com.subplayer.app.ui.screens.MpvConfigScreen
import com.subplayer.app.ui.screens.MusicScreen
import com.subplayer.app.ui.screens.NetworkScreen
import com.subplayer.app.ui.screens.PlayerScreen
import com.subplayer.app.ui.screens.ProfileScreen
import com.subplayer.app.ui.screens.RemoteBrowserScreen
import com.subplayer.app.ui.screens.ServerScreen
import com.subplayer.app.ui.screens.SettingsScreen
import com.subplayer.app.ui.screens.SyncScreen
import com.subplayer.app.ui.theme.SubPlayerTheme
import com.subplayer.app.ui.theme.Tokens

private data class RailTab(val icon: ImageVector, val label: String)

private val RailTabs = listOf(
  RailTab(Icons.Filled.Home, "视频"),
  RailTab(Icons.Filled.LibraryMusic, "音乐"),
  RailTab(Icons.Filled.Public, "网络"),
  RailTab(Icons.Filled.VideoLibrary, "媒体库"),
  RailTab(Icons.Filled.LiveTv, "IPTV"),
  RailTab(Icons.Filled.Download, "下载"),
  RailTab(Icons.Filled.Person, "我的"),
)

private fun contentPermissions(): Array<String> =
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
    arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO)
  } else {
    arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
  }

private fun hasMediaPermission(context: Context): Boolean =
  contentPermissions().all {
    ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
  }

@Composable
fun SubPlayerApp() {
  val context = LocalContext.current
  val settings = remember { SettingsStore(context) }
  val darkTheme = when (settings.themeMode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
  }
  SubPlayerTheme(darkTheme = darkTheme) {
    SubPlayerContent(settings)
  }
}

@Composable
private fun SubPlayerContent(settings: SettingsStore) {
  val context = LocalContext.current
  val repository = remember { MediaRepository(context) }
  val audioRepository = remember { AudioRepository(context) }

  var granted by remember { mutableStateOf(hasMediaPermission(context)) }
  val permissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestMultiplePermissions(),
  ) { result -> granted = result.values.all { it } || hasMediaPermission(context) }

  LaunchedEffect(Unit) {
    // Notification permission is required for the background playback control;
    // request it together with storage, but never gate content on it.
    val all = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      contentPermissions() + Manifest.permission.POST_NOTIFICATIONS
    } else {
      contentPermissions()
    }
    if (!granted) permissionLauncher.launch(all)
  }

  var folders by remember { mutableStateOf<List<FolderItem>>(emptyList()) }
  var videos by remember { mutableStateOf<List<VideoItem>>(emptyList()) }
  var tracks by remember { mutableStateOf<List<TrackItem>>(emptyList()) }
  var audioScanToken by remember { mutableStateOf(0) }

  LaunchedEffect(granted) {
    if (granted) {
      videos = repository.loadVideos()
      folders = repository.loadFolders()
    }
  }

  LaunchedEffect(granted, audioScanToken) {
    if (granted) tracks = audioRepository.loadTracks()
  }

  val musicPlayback = rememberMusicPlayback()

  var tabIndex by remember { mutableStateOf(0) }
  var openedFolderId by remember { mutableStateOf<Long?>(null) }
  var showSettings by remember { mutableStateOf(false) }
  var showSync by remember { mutableStateOf(false) }
  var playback by remember { mutableStateOf<Pair<List<VideoItem>, Int>?>(null) }
  var playbackHeaders by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
  var playbackSubtitles by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

  val remoteStore = remember { RemoteStore(context) }
  var connections by remember { mutableStateOf(remoteStore.load()) }
  var privateUnlocked by remember { mutableStateOf(false) }
  var privateFoldersVersion by remember { mutableIntStateOf(0) }
  var promptPrivate by remember { mutableStateOf(false) }
  var privatePinInput by remember { mutableStateOf("") }
  var showAddConnection by remember { mutableStateOf(false) }
  var showDownloads by remember { mutableStateOf(false) }
  var showMpvConfig by remember { mutableStateOf(false) }
  var downloadPlayback by remember { mutableStateOf<String?>(null) }
  val downloadManager = remember { com.subplayer.app.data.DownloadManager(context) }
  var browserConnection by remember { mutableStateOf<RemoteConnection?>(null) }

  val downloadPath = downloadPlayback
  if (downloadPath != null) {
    val item = com.subplayer.app.data.VideoItem(
      id = downloadPath.hashCode().toLong(),
      uri = android.net.Uri.parse(downloadPath),
      name = java.io.File(downloadPath).name,
      bucketId = 0L,
      bucketName = "下载",
      relativePath = "",
      sizeBytes = java.io.File(downloadPath).length(),
      durationMs = 0L,
      dateAdded = System.currentTimeMillis() / 1000L,
    )
    playback = listOf(item) to 0
    playbackHeaders = emptyMap()
    playbackSubtitles = emptyMap()
    downloadPlayback = null
    return
  }

  if (showMpvConfig) {
    MpvConfigScreen(onBack = { showMpvConfig = false })
    return
  }

  if (showDownloads) {
    DownloadScreen(
      manager = downloadManager,
      onBack = { showDownloads = false },
      onPlayDownload = { task ->
        // Completed -> file path; still downloading -> stream through the local proxy.
        val url = downloadManager.playbackUrl(task)
        if (url.isNotBlank()) downloadPlayback = url
      },
    )
    return
  }

  val currentPlayback = playback
  if (currentPlayback != null) {
    if (settings.videoEngine == VideoEngine.MPV) {
      MpvPlayerScreen(
        videos = currentPlayback.first,
        startIndex = currentPlayback.second,
        settings = settings,
        onBack = { playback = null },
      )
    } else {
      PlayerScreen(
        videos = currentPlayback.first,
        startIndex = currentPlayback.second,
        headers = playbackHeaders,
        remoteSubtitles = playbackSubtitles,
        resumeEnabled = settings.resumeEnabled,
        autoSubtitleEnabled = settings.autoSubtitleEnabled,
        settings = settings,
        onBack = { playback = null },
      )
    }
    return
  }

  Row(
    Modifier
      .fillMaxSize()
      .background(Tokens.Bg)
      .statusBarsPadding()
      .navigationBarsPadding(),
  ) {
    NavRail(
      selected = tabIndex,
      onSelect = { index ->
        tabIndex = index
        openedFolderId = null
        showSettings = false
        showSync = false
        browserConnection = null
      },
    )
    Box(Modifier.fillMaxSize()) {
      val folderId = openedFolderId
      val browsing = browserConnection
      when {
        showSettings -> SettingsScreen(
          settings = settings,
          onOpenMpvConfig = { showMpvConfig = true },
          onBack = { showSettings = false },
        )
        showSync -> SyncScreen(
          connections = connections,
          settings = settings,
          onBack = { showSync = false },
        )
        browsing != null -> RemoteBrowserScreen(
          connection = browsing,
          downloadManager = downloadManager,
          onBack = { browserConnection = null },
          onPlay = { list, startIndex, subtitles ->
            playbackHeaders = RemoteAccess.headers(browsing)
            playbackSubtitles = subtitles
            playback = list to startIndex
          },
        )
        folderId != null -> {
          val folder = folders.firstOrNull { it.bucketId == folderId }
          val folderVideos = videos.filter { it.bucketId == folderId }
          if (folder != null) {
            FolderScreen(
              folder = folder,
              videos = folderVideos,
              sort = settings.videoSort,
              onBack = { openedFolderId = null },
              onPlay = { list, startIndex ->
                playbackSubtitles = emptyMap()
                playback = list to startIndex
              },
              onOpenSettings = { showSettings = true },
            )
          }
        }
        else -> when (tabIndex) {
          0 -> HomeScreen(
            folders = folders,
            onOpenFolder = { openedFolderId = it.bucketId },
            onOpenSettings = { showSettings = true },
           privateFolders = remember(privateFoldersVersion) { settings.privateFolders() },
           privateUnlocked = privateUnlocked,
           onTogglePrivateFolder = { bucketId ->
             settings.togglePrivateFolder(bucketId)
             privateFoldersVersion++
           },
           onRequestPrivate = { promptPrivate = true },
          )
          1 -> MusicScreen(
            tracks = tracks,
            playback = musicPlayback,
            onRescan = { audioScanToken++ },
            onOpenSettings = { showSettings = true },
          )
          2 -> NetworkScreen(
            connections = connections,
            onAdd = { showAddConnection = true },
            onOpen = { connection -> browserConnection = connection },
            onDelete = { connection ->
              remoteStore.remove(connection.id)
              connections = remoteStore.load()
            },
            onRefresh = { connections = remoteStore.load() },
          )
          3 -> ServerScreen(
            onConnect = { connection ->
              remoteStore.add(connection)
              connections = remoteStore.load()
              browserConnection = connection
            },
          )
          4 -> IptvScreen(
            downloadManager = downloadManager,
            onPlay = { list, startIndex ->
              playbackSubtitles = emptyMap()
              playback = list to startIndex
            },
          )
          else -> ProfileScreen(
            recent = videos.take(4),
            onOpenSettings = { showSettings = true },
            onOpenSync = { showSync = true },
            onOpenDownloads = { showDownloads = true },
            onPlay = { startIndex ->
              playbackSubtitles = emptyMap()
              playback = videos to startIndex
            },
          )
        }
      }
    }
  }

  // Private folders: first run sets a PIN, later runs unlock with it.
  if (promptPrivate) {
    val hasPin = settings.privatePin.isNotBlank()
    androidx.compose.material3.AlertDialog(
      onDismissRequest = {
        promptPrivate = false
        privatePinInput = ""
      },
      title = { androidx.compose.material3.Text(if (hasPin) "解锁私密文件夹" else "设置私密 PIN") },
      text = {
        androidx.compose.foundation.layout.Column {
          androidx.compose.material3.Text(
            if (hasPin) "输入 4 位 PIN 查看被隐藏的文件夹" else "设置 4 位 PIN（仅本地保存）",
            fontSize = 13.sp,
          )
          androidx.compose.foundation.layout.Spacer(
            androidx.compose.ui.Modifier.height(8.dp),
          )
          androidx.compose.material3.OutlinedTextField(
            value = privatePinInput,
            onValueChange = { privatePinInput = it.filter { c -> c.isDigit() }.take(4) },
            singleLine = true,
            label = { androidx.compose.material3.Text("PIN") },
          )
        }
      },
      confirmButton = {
        androidx.compose.material3.TextButton(onClick = {
          if (privatePinInput.length == 4) {
            if (!hasPin) {
              settings.updatePrivatePin(privatePinInput)
              privateUnlocked = true
              promptPrivate = false
            } else if (privatePinInput == settings.privatePin) {
              privateUnlocked = true
              promptPrivate = false
            }
            privatePinInput = ""
          }
        }) { androidx.compose.material3.Text("确定") }
      },
      dismissButton = {
        androidx.compose.material3.TextButton(onClick = {
          promptPrivate = false
          privatePinInput = ""
        }) { androidx.compose.material3.Text("取消") }
      },
    )
  }

  if (showAddConnection) {
    AddConnectionDialog(
      onDismiss = { showAddConnection = false },
      onConfirm = { connection ->
        remoteStore.add(connection)
        connections = remoteStore.load()
        showAddConnection = false
      },
    )
  }
}

@Composable
private fun NavRail(selected: Int, onSelect: (Int) -> Unit) {
  Box(
    Modifier
      .width(72.dp)
      .fillMaxHeight(),
  ) {
    AppMark(
      modifier = Modifier.align(Alignment.TopCenter).padding(top = 34.dp),
      size = 40,
    )
    Column(
      modifier = Modifier.align(Alignment.Center).offset(y = 44.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      RailTabs.forEachIndexed { index, tab ->
        RailItem(
          icon = tab.icon,
          selected = index == selected,
          onClick = { onSelect(index) },
        )
      }
    }
  }
}

@Composable
private fun RailItem(icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
  Box(
    modifier = Modifier
      .size(56.dp)
      .clip(CircleShape)
      .background(if (selected) Tokens.AccentSoft else Color.Transparent)
      .clickable(onClick = onClick),
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = if (selected) Tokens.AccentText else Tokens.IconIdle,
      modifier = Modifier.size(26.dp),
    )
  }
}
