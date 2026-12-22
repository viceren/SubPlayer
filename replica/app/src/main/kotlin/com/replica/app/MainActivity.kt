package com.replica.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.replica.app.player.PathsPayload
import com.replica.app.player.PlayerActivity
import com.replica.app.player.RemotePlaybackController
import com.replica.app.ui.FolderContentsScreen
import com.replica.app.ui.FolderContentsViewModel
import com.replica.app.ui.MainScreen
import com.replica.app.ui.UiVideoFile
import com.replica.app.ui.network.ConnectionFormScreen
import com.replica.app.ui.network.NetworkBrowserScreen
import com.replica.app.ui.network.NetworkViewModel
import com.replica.app.ui.theme.SubPlayerTheme
import org.koin.androidx.compose.koinViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val darkTheme = com.replica.app.settings.AppPrefs.isDarkTheme(this)
        setContent {
            SubPlayerTheme(darkTheme = darkTheme) {
                AppRoot()
            }
        }
    }
}

/** 主界面 → 目录内容 → 播放器 / 网络向导 → 网络目录。 */
@Composable
private fun AppRoot() {
    var folderKey by rememberSaveable { mutableStateOf<String?>(null) }
    var folderName by rememberSaveable { mutableStateOf<String?>(null) }
    var showConnectionForm by rememberSaveable { mutableStateOf(false) }
    var networkConnectionId by rememberSaveable { mutableStateOf<Long?>(null) }
    var showSubtitleSources by rememberSaveable { mutableStateOf(false) }
    var showDownloads by rememberSaveable { mutableStateOf(false) }
    var showAsrModels by rememberSaveable { mutableStateOf(false) }
    var showMpvKernel by rememberSaveable { mutableStateOf(false) }
    var showAbout by rememberSaveable { mutableStateOf(false) }
    var showAiSubtitle by rememberSaveable { mutableStateOf(false) }
    var showDanmaku by rememberSaveable { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showMediaInfo by rememberSaveable { mutableStateOf(false) }
    var showClip by rememberSaveable { mutableStateOf(false) }
    var showScan by rememberSaveable { mutableStateOf(false) }
    var showDiagnostics by rememberSaveable { mutableStateOf(false) }
    var showLuaScripts by rememberSaveable { mutableStateOf(false) }
    var showDeveloperOptions by rememberSaveable { mutableStateOf(false) }
    var showMediaServer by rememberSaveable { mutableStateOf(false) }
    var showWallpaper by rememberSaveable { mutableStateOf(false) }
    var showPrivacy by rememberSaveable { mutableStateOf(false) }
    var showPrivacyFolder by rememberSaveable { mutableStateOf(false) }
    var showVideoEffects by rememberSaveable { mutableStateOf(false) }
    var showLiveCaption by rememberSaveable { mutableStateOf(false) }
    var showWordBook by rememberSaveable { mutableStateOf(false) }
    var lyricsSong by remember { mutableStateOf<com.replica.app.ui.music.UiAudioFile?>(null) }
    var lyricsPosition by remember { mutableStateOf<() -> Long>({ 0L }) }
    var lyricsSeek by remember { mutableStateOf<(Long) -> Unit>({}) }
    val context = LocalContext.current

    val openPlayer: (List<UiVideoFile>, Int) -> Unit = { files, index ->
        if (files.isNotEmpty()) {
            context.startActivity(
                Intent(context, PlayerActivity::class.java)
                    .putExtra(PlayerActivity.EXTRA_PATHS, PathsPayload.encode(files))
                    .putExtra(PlayerActivity.EXTRA_INDEX, index.coerceIn(0, files.size - 1)),
            )
        }
    }

    // 网络浏览需要一个 ViewModel 才能列目录
    val networkViewModel: NetworkViewModel = koinViewModel()
    val remoteController: RemotePlaybackController =
        org.koin.core.context.GlobalContext.get().get()
    val formState by networkViewModel.form.collectAsState()
    val connections by networkViewModel.connections.collectAsState()
    val browserState by networkViewModel.browser.collectAsState()

    // 深链接/分享预填：host extra 存在时直接开向导并带上参数
    LaunchedEffect(Unit) {
        val intent = (context as? android.app.Activity)?.intent ?: return@LaunchedEffect
        val host = intent.getStringExtra("host") ?: return@LaunchedEffect
        networkViewModel.openCreateForm(
            displayName = intent.getStringExtra("displayName"),
            host = host,
            port = intent.getIntExtra("port", 0).takeIf { it > 0 },
            username = intent.getStringExtra("username"),
            protocol = intent.getStringExtra("protocol"),
        )
        showConnectionForm = true
    }

    val key = folderKey
    when {
        showWordBook -> {
            BackHandler { showWordBook = false }
            com.replica.app.ui.wordbook.WordBookScreen(onBack = { showWordBook = false })
        }

        showLiveCaption -> {
            BackHandler { showLiveCaption = false }
            com.replica.app.ui.livecaption.LiveCaptionScreen(onBack = { showLiveCaption = false })
        }

        showVideoEffects -> {
            BackHandler { showVideoEffects = false }
            com.replica.app.ui.effects.VideoEffectsScreen(onBack = { showVideoEffects = false })
        }

        showPrivacyFolder -> {
            BackHandler { showPrivacyFolder = false }
            com.replica.app.ui.privacyfolder.PrivacyFolderScreen(onBack = { showPrivacyFolder = false })
        }

        showPrivacy -> {
            BackHandler { showPrivacy = false }
            com.replica.app.ui.privacy.PrivacyScreen(onBack = { showPrivacy = false })
        }

        showWallpaper -> {
            BackHandler { showWallpaper = false }
            com.replica.app.settings.WallpaperScreen(onBack = { showWallpaper = false })
        }

        lyricsSong != null -> {
            BackHandler { lyricsSong = null }
            val song = lyricsSong!!
            com.replica.app.ui.music.LyricsScreen(
                title = song.title,
                artist = song.artist,
                album = song.album,
                durationSec = (song.durationMs / 1000).toInt(),
                positionMs = lyricsPosition,
                onSeek = lyricsSeek,
                onBack = { lyricsSong = null },
            )
        }

        showMediaServer -> {
            BackHandler { showMediaServer = false }
            com.replica.app.ui.music.MediaServerScreen(onBack = { showMediaServer = false })
        }

        showDeveloperOptions -> {
            BackHandler { showDeveloperOptions = false }
            com.replica.app.settings.DeveloperOptionsScreen(onBack = { showDeveloperOptions = false })
        }

        showLuaScripts -> {
            BackHandler { showLuaScripts = false }
            com.replica.app.ui.lua.LuaScriptScreen(onBack = { showLuaScripts = false })
        }

        showDiagnostics -> {
            BackHandler { showDiagnostics = false }
            com.replica.app.ui.diagnose.DiagnosticScreen(onBack = { showDiagnostics = false })
        }

        showScan -> {
            BackHandler { showScan = false }
            com.replica.app.ui.scan.ScanScreen(
                onBack = { showScan = false },
                onScanned = { conn ->
                    networkViewModel.openCreateForm(
                        displayName = conn.displayName,
                        host = conn.host,
                        port = conn.port,
                        username = conn.username,
                        password = conn.password,
                        basePath = conn.path,
                        protocol = conn.protocol,
                    )
                    showScan = false
                    showConnectionForm = true
                },
            )
        }

        showClip -> {
            BackHandler { showClip = false }
            val scope = rememberCoroutineScope()
            val scanner: com.replica.app.ui.LocalMediaScanner = org.koin.core.context.GlobalContext.get().get()
            var clipVideo by remember { mutableStateOf<com.replica.app.ui.UiVideoFile?>(null) }
            var clipBusy by remember { mutableStateOf(false) }
            var clipMessage by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(Unit) { clipVideo = scanner.scanAllVideos().firstOrNull() }
            com.replica.app.ui.clip.ClipScreen(
                videoName = clipVideo?.displayName.orEmpty(),
                videoPath = clipVideo?.path.orEmpty(),
                busy = clipBusy,
                message = clipMessage,
                onBack = { showClip = false },
                onExport = { s, e ->
                    val v = clipVideo ?: return@ClipScreen
                    clipBusy = true
                    clipMessage = null
                    scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                        val out = java.io.File(context.filesDir, "clips")
                        out.mkdirs()
                        val target = java.io.File(out, "${v.displayName.substringBeforeLast('.')}_clip.mp4")
                        val result = runCatching {
                            com.replica.app.ui.clip.ClipExporter.clip(
                                com.replica.app.ui.clip.ClipExporter.ClipRequest(
                                    v.path, target.absolutePath,
                                    (s * 1000).toLong(), (e * 1000).toLong(),
                                ),
                            )
                        }
                        clipBusy = false
                        clipMessage = result.fold(
                            { "导出成功：${it.outputFile.name}（${it.sizeBytes} 字节）" },
                            { "导出失败：${it.message ?: "未知错误"}" },
                        )
                    }
                },
            )
        }

        showMediaInfo -> {
            BackHandler { showMediaInfo = false }
            val scanner: com.replica.app.ui.LocalMediaScanner = org.koin.core.context.GlobalContext.get().get()
            var info by remember { mutableStateOf<com.replica.app.ui.mediainfo.MediaInfo?>(null) }
            var loading by remember { mutableStateOf(true) }
            LaunchedEffect(Unit) {
                val first = scanner.scanAllVideos().firstOrNull()
                info = if (first != null) com.replica.app.ui.mediainfo.MediaInfoReader.read(first.path) else null
                loading = false
            }
            com.replica.app.ui.mediainfo.MediaInfoScreen(info = info, loading = loading, onBack = { showMediaInfo = false })
        }

        showSettings -> {
            BackHandler { showSettings = false }
            val settingsVm: com.replica.app.settings.SettingsViewModel = koinViewModel()
            val settingsState by settingsVm.state.collectAsState()
            com.replica.app.settings.SettingsScreen(
                state = settingsState,
                onBack = { showSettings = false },
                onDarkThemeChange = { enabled ->
                    settingsVm.setDarkTheme(enabled)
                    (context as? android.app.Activity)?.recreate()
                },
                onOpenSubtitleKeys = { showSubtitleSources = true },
                onOpenMpvKernel = { showMpvKernel = true },
                onOpenDeveloperOptions = { showDeveloperOptions = true },
                onOpenVideoEffects = { showVideoEffects = true },
                onOpenWordBook = { showWordBook = true },
                onOpenPrivacyFolder = { showPrivacyFolder = true },
                onOpenDefaultPlayer = {
                    runCatching {
                        context.startActivity(
                            android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = android.net.Uri.parse("package:${context.packageName}")
                                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                            },
                        )
                    }
                },
            )
        }

        showDanmaku -> {
            BackHandler { showDanmaku = false }
            val dmVm: com.replica.app.ui.danmu.DanmakuViewModel = koinViewModel()
            val dmState by dmVm.state.collectAsState()
            val scanner: com.replica.app.ui.LocalMediaScanner = org.koin.core.context.GlobalContext.get().get()
            var dmVideo by remember { mutableStateOf("") }
            LaunchedEffect(Unit) { dmVideo = scanner.scanAllVideos().firstOrNull()?.displayName.orEmpty() }
            com.replica.app.ui.danmu.DanmakuScreen(
                state = dmState,
                videoName = dmVideo.ifBlank { "未找到本地视频" },
                onBack = { showDanmaku = false },
                onSearch = { dmVm.search(dmVideo) },
            )
        }

        showAiSubtitle -> {
            BackHandler { showAiSubtitle = false }
            val aiVm: com.replica.app.ui.ai.AiSubtitleViewModel = koinViewModel()
            val aiState by aiVm.state.collectAsState()
            val scanner: com.replica.app.ui.LocalMediaScanner = org.koin.core.context.GlobalContext.get().get()
            var videos by remember { mutableStateOf<List<com.replica.app.ui.UiVideoFile>>(emptyList()) }
            LaunchedEffect(Unit) {
                videos = scanner.scanAllVideos()
                aiVm.refreshStatus()
            }
            com.replica.app.ui.ai.AiSubtitleScreen(
                state = aiState,
                videos = videos,
                onBack = { showAiSubtitle = false },
                onGenerate = { video -> aiVm.generate(video.path, language = null) },
                onOpenKeySettings = { showSubtitleSources = true },
                onOpenAsrModels = { showAsrModels = true },
            )
        }

        showAbout -> {
            BackHandler { showAbout = false }
            com.replica.app.ui.about.AboutScreen(onBack = { showAbout = false })
        }

        showMpvKernel -> {
            BackHandler { showMpvKernel = false }
            val mpvViewModel: com.replica.app.ui.mpv.MpvKernelViewModel = koinViewModel()
            val mpvState by mpvViewModel.state.collectAsState()
            com.replica.app.ui.mpv.MpvKernelScreen(
                state = mpvState,
                onBack = { showMpvKernel = false },
                onRefresh = mpvViewModel::refresh,
                onPlay = { video ->
                    context.startActivity(
                        Intent(context, com.replica.app.player.MpvPlayerActivity::class.java)
                            .putExtra(com.replica.app.player.MpvPlayerActivity.EXTRA_PATH, video.path)
                            .putExtra(com.replica.app.player.MpvPlayerActivity.EXTRA_TITLE, video.displayName),
                    )
                },
            )
        }

        showAsrModels -> {
            BackHandler { showAsrModels = false }
            val asrViewModel: com.replica.app.ui.asr.AsrModelsViewModel = koinViewModel()
            val asrState by asrViewModel.state.collectAsState()
            com.replica.app.ui.asr.AsrModelsScreen(
                state = asrState,
                onBack = { showAsrModels = false },
                onDownload = asrViewModel::download,
                onCancel = asrViewModel::cancel,
                onDelete = asrViewModel::delete,
            )
        }

        showDownloads -> {
            BackHandler { showDownloads = false }
            val downloadViewModel: com.replica.app.ui.download.DownloadViewModel = koinViewModel()
            val downloadState by downloadViewModel.state.collectAsState()
            com.replica.app.ui.download.DownloadCenterScreen(
                state = downloadState,
                onBack = { showDownloads = false },
                onOpenAdd = downloadViewModel::openAdd,
                onCloseAdd = downloadViewModel::closeAdd,
                onUrlChange = downloadViewModel::updateUrl,
                onSubmit = downloadViewModel::submit,
                onRetry = downloadViewModel::retry,
                onPause = downloadViewModel::pause,
                onRemove = downloadViewModel::remove,
                onConsumeMessage = downloadViewModel::consumeMessage,
            )
        }

        showSubtitleSources -> {
            BackHandler { showSubtitleSources = false }
            com.replica.app.ui.subtitle.SubtitleSourcesScreen(
                keyStore = org.koin.core.context.GlobalContext.get().get(),
                onBack = { showSubtitleSources = false },
            )
        }

        key != null -> {
            BackHandler { folderKey = null }
            FolderRoute(
                bucketKey = key,
                folderName = folderName,
                onBack = { folderKey = null; folderName = null },
                onPlay = openPlayer,
                onOpenPrivacy = { showPrivacy = true },
                onOpenSettings = { showSettings = true },
            )
        }

        showConnectionForm -> {
            BackHandler { showConnectionForm = false }
            LaunchedEffect(formState.saved) {
                if (formState.saved) {
                    networkViewModel.consumeSaved()
                    showConnectionForm = false
                }
            }
            ConnectionFormScreen(
                state = formState,
                onProtocolChange = networkViewModel::updateProtocol,
                onTlsChange = networkViewModel::updateTls,
                onEdit = networkViewModel::editForm,
                onSubmit = networkViewModel::submitForm,
                onBack = { showConnectionForm = false },
            )
        }

        networkConnectionId != null -> {
            BackHandler { networkViewModel.exitBrowser() }
            LaunchedEffect(browserState.connectionId) {
                if (browserState.connectionId == 0L) networkConnectionId = null
            }
            NetworkBrowserScreen(
                state = browserState,
                onBack = { networkViewModel.exitBrowser() },
                onRefresh = { networkViewModel.refresh() },
                onEnterDirectory = { path -> networkViewModel.enterDirectory(path) },
                onPlayFile = { file ->
                    // 经 LocalStreamProxy（只绑回环 + 支持 Range）喂给播放器
                    remoteController.play(networkConnectionId!!, file)
                },
            )
        }

        else -> MainScreen(
            initialDestination = if ((context as? android.app.Activity)?.intent?.getBooleanExtra("open_music", false) == true)
                com.replica.app.ui.NeoDestination.MUSIC
            else com.replica.app.ui.NeoDestination.LOCAL_FILES,
            onOpenFolder = { path, name -> folderKey = path; folderName = name },
            onAddConnection = {
                networkViewModel.openCreateForm()
                showConnectionForm = true
            },
            onPlayAll = { files -> openPlayer(files, 0) },
            onPlayRecent = { files, index -> openPlayer(files, index) },
            networkConnections = connections,
            onOpenConnection = { id ->
                val connection = connections.firstOrNull { it.id == id }
                if (connection != null) {
                    networkViewModel.openConnection(id, connection.displayName, connection.basePath)
                    networkConnectionId = id
                }
            },
            onOpenSubtitleSources = { showSubtitleSources = true },
            onOpenDownloads = { showDownloads = true },
            onOpenAsrModels = { showAsrModels = true },
            onOpenMpvKernel = { showMpvKernel = true },
            onOpenAbout = { showAbout = true },
            onOpenAiSubtitle = { showAiSubtitle = true },
            onOpenDanmaku = { showDanmaku = true },
            onOpenSettings = { showSettings = true },
            onOpenMediaInfo = { showMediaInfo = true },
            onOpenClip = { showClip = true },
            onOpenScan = { showScan = true },
            onOpenMediaServer = { showMediaServer = true },
            onOpenLyrics = { song, position, seek ->
                lyricsSong = song
                lyricsPosition = position
                lyricsSeek = seek
            },
            onOpenDiagnostics = { showDiagnostics = true },
            onOpenLuaScripts = { showLuaScripts = true },
            onOpenWallpaper = { showWallpaper = true },
            onOpenPrivacy = { showPrivacy = true },
            onOpenPrivacyFolder = { showPrivacyFolder = true },
            onOpenLiveCaption = { showLiveCaption = true },
            onOpenWordBook = { showWordBook = true },
        )
    }
}

/** 目录内容页宿主：绑定 ViewModel 与 MediaStore 扫描。 */
@Composable
fun FolderRoute(
    bucketKey: String,
    folderName: String?,
    onBack: () -> Unit,
    onPlay: (List<UiVideoFile>, Int) -> Unit,
    onOpenPrivacy: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    viewModel: FolderContentsViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsState()
    LaunchedEffect(bucketKey) { viewModel.open(bucketKey, folderName) }
    FolderContentsScreen(
        state = state,
        onBack = onBack,
        onOpenPrivacy = onOpenPrivacy,
        onOpenSettings = onOpenSettings,
        onPlay = { file ->
            val index = state.files.indexOfFirst { it.path == file.path }.coerceAtLeast(0)
            onPlay(state.files, index)
        },
    )
}
