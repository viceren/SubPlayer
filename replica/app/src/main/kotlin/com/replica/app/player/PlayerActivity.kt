package com.replica.app.player

import android.content.Intent
import android.provider.OpenableColumns
import android.os.Bundle
import android.view.WindowInsets
import android.view.WindowInsetsController
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.positionChanged
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.replica.app.ui.UiVideoFile
import com.replica.app.ui.theme.SubPlayerTheme
import com.replica.app.ui.player.PlayerScreen
import com.replica.app.ui.player.PlayerSurface
import com.replica.app.ui.player.MpvPlayerSurface
import com.replica.core.common.AppDispatchers
import com.replica.core.common.AppLog
import com.replica.core.common.GlobalScopeHolder
import com.replica.core.data.local.dao.PlaybackDao
import com.replica.core.data.local.entity.PreferenceEntity
import com.replica.core.mpv.MPVLib
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.koin.android.ext.android.inject
import org.koin.androidx.compose.koinViewModel
import java.io.File

/** 竖滑手势：按下点区分左右半屏（左=亮度，右=音量），拖动位移换算成目标值。 */
/**
 * 双指同向竖滑：左侧亮度、右侧音量。
 *
 * 之所以不用单指竖滑：这台荣耀平板上单指竖滑会被系统当作返回手势直接消费掉
 * （播放器被退出，系统还顺带把后台应用带到前台，真机实测）。双指同向是
 * 系统不会认领的组合，留给应用处理。
 */
internal suspend fun PointerInputScope.playerVerticalDrag(viewModel: PlayerViewModel) {
    awaitEachGesture {
        // 第一根手指落下，但先不动：必须等到第二根手指也按下才接管。
        // 只用一根手指竖滑时这台 OEM 会把它当系统返回手势，播放器直接被退出（真机实测）。
        val first = awaitFirstDown(requireUnconsumed = false)
        var second: androidx.compose.ui.input.pointer.PointerInputChange? = null
        while (second == null) {
            val event = awaitPointerEvent()
            val pressed = event.changes.filter { it.pressed }
            if (pressed.size >= 2) {
                second = pressed.firstOrNull { it.id != first.id }
            } else if (pressed.isEmpty()) {
                return@awaitEachGesture
            }
        }
        val startX = (first.position.x + second.position.x) / 2f
        val startY = (first.position.y + second.position.y) / 2f
        val height = size.height.toFloat()
        if (startX < EDGE_GUARD || startX > size.width - EDGE_GUARD) return@awaitEachGesture

        while (true) {
            val event = awaitPointerEvent()
            val pressed = event.changes.filter { it.pressed }
            if (pressed.size < 2) break
            val currentY = (pressed[0].position.y + pressed[1].position.y) / 2f
            if (kotlin.math.abs(currentY - startY) >= TWO_FINGER_SWIPE_MIN_PX) {
                viewModel.onVerticalDrag(
                    isLeftSide = startX < size.width / 2f,
                    fraction = dragFractionToTarget(startY, currentY, height),
                )
            }
        }
    }
}

/** 双指缩放：用两指间距的比值驱动缩放倍率。 */
internal suspend fun PointerInputScope.playerPinchZoom(viewModel: PlayerViewModel) {
    awaitEachGesture {
        var previousDistance = 0f
        while (true) {
            val event = awaitPointerEvent()
            val pressed = event.changes.filter { it.pressed }
            if (pressed.size < 2) {
                previousDistance = 0f
                continue
            }
            val a = pressed[0].position
            val b = pressed[1].position
            val distance = (a - b).getDistance()
            // 间距太小容易和单击/双击混淆，先攒到门槛再开始缩放
            if (previousDistance == 0f && distance < PINCH_THRESHOLD_PX) continue
            if (previousDistance > 0f) {
                viewModel.onZoom(nextZoom(1f, distance, previousDistance))
            }
            previousDistance = distance
        }
    }
}

/** 竖滑安全边距：避开系统侧滑热区。 */
private const val EDGE_GUARD = 96f

/** 多指手势的起手门槛（用来区分双指缩放、双指竖滑）。 */
private const val PINCH_THRESHOLD_PX = 80f

/** 双指竖滑的最小累计位移。 */
private const val TWO_FINGER_SWIPE_MIN_PX = 60f

/**
 * 全屏播放器。
 *
 * 入参是「播放队列」：把 [UiVideoFile] 列表序列化后随 Intent 传入（重启 Activity 也能还原列表），
 * 网关拿到列表再按 index 取 MediaStore content uri 交给服务内的 ExoPlayer。
 */
class PlayerActivity : ComponentActivity() {

    private val exoGateway = MediaControllerGateway(this)
    private var mpvGateway: MpvPlaybackGateway? = null
    private var activeGateway: PlaybackGateway = exoGateway
    private var kernel: PlaybackKernel = PlaybackKernel.EXOPLAYER
    private val playbackDao: PlaybackDao by inject()
    private val dispatchers: AppDispatchers by inject()
    private val subtitleRepository: com.replica.core.subtitle.SubtitleRepository by inject()
    private val subtitleSource: OnlineSubtitleSource by lazy {
        RepositoryOnlineSubtitleSource(subtitleRepository)
    }
    private val dlnaController: com.replica.core.network.dlna.DlnaController by inject()
    private val castController: CastController by lazy { DlnaCastController(dlnaController) }

    private var queue: List<UiVideoFile> = emptyList()
    private var currentIndex: Int = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val paths = PathsPayload.decode(intent.getStringExtra(EXTRA_PATHS))
        currentIndex = intent.getIntExtra(EXTRA_INDEX, 0)
        if (paths.isEmpty()) {
            AppLog.w(TAG, "empty queue, nothing to play")
            finish()
            return
        }
        queue = paths
        kernel = resolveKernel()
        exoGateway.attachItems(queue)
        if (kernel == PlaybackKernel.MPV) {
            val initialDecoder = savedDecoder()
            val mpv = MpvPlaybackGateway(this, initialDecoder)
            mpv.attachItems(queue)
            mpv.setStartIndex(currentIndex)
            mpvGateway = mpv
            activeGateway = mpv
        } else {
            activeGateway = exoGateway
        }
        val startIndex = currentIndex

        setContent {
            SubPlayerTheme {
                PlayerHost(
                    queue = queue,
                    startIndex = startIndex,
                    gateway = activeGateway,
                    exoGateway = exoGateway,
                    mpvGateway = mpvGateway,
                    kernel = kernel,
                    playbackDao = playbackDao,
                    dispatchers = dispatchers,
                    subtitleSource = subtitleSource,
                    castController = castController,
                    onIndexChanged = { currentIndex = it },
                    onCycleKernel = { cycleKernel() },
                    onExit = { finish() },
                )
            }
        }
        // 全屏播放器：隐藏状态栏与导航栏（贴边手势 + 从边缘滑出）。
        // 必须放在 setContent 之后：Android 11+ 在 decorView 创建前调用
        // window.insetsController 会抛 NullPointerException（模拟器实测崩溃）。
        window.decorView.post { enterImmersive() }
    }

    override fun onStart() {
        super.onStart()
        // 不要显式 startForegroundService：Media3 的 MediaSessionService 会由
        // MediaController 连接自动拉起，播放中由会话负责转前台。
        // 显式 startForegroundService 而服务未及时 startForeground，会触发
        // ForegroundServiceDidNotStartInTimeException / ANR（真机已验证，见 BUILD.md）。
        if (kernel == PlaybackKernel.EXOPLAYER) exoGateway.connect {}
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) enterImmersive()
    }

    private fun enterImmersive() {
        runCatching {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                window.setDecorFitsSystemWindows(false)
                val controller = window.insetsController ?: return
                controller.systemBarsBehavior =
                    WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsets.Type.systemBars())
            } else {
                @Suppress("DEPRECATION")
                window.decorView.systemUiVisibility = (
                    android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                        android.view.View.SYSTEM_UI_FLAG_FULLSCREEN or
                        android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                        android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                        android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                        android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    )
            }
        }.onFailure {
            AppLog.w(TAG, "immersive mode unavailable", it)
        }
    }

    /** 退到后台/离开界面时记住进度，下次进同一文件从原处继续。 */
    override fun onStop() {
        super.onStop()
        persistPosition()
        // mpv 不走 MediaSession 服务，退后台时主动暂停，避免音频继续播放
        mpvGateway?.pauseIfPlaying()
    }

    override fun onDestroy() {
        persistPosition()
        exoGateway.release()
        mpvGateway?.release()
        super.onDestroy()
    }

    private fun persistPosition() {
        val item = queue.getOrNull(currentIndex) ?: return
        val position = activeGateway.positionMs
        val duration = activeGateway.durationMs
        if (duration <= 0L) return
        com.replica.core.common.GlobalScopeHolder.appScope.launch {
            runCatching {
                playbackDao.upsertState(
                    com.replica.core.data.local.entity.PlaybackStateEntity(
                        sourceUri = item.path,
                        mediaTitle = item.displayName,
                        positionMs = position,
                        durationMs = duration,
                        updatedAt = System.currentTimeMillis(),
                    ),
                )
            }.onFailure { AppLog.w(TAG, "保存播放位置失败", it) }
        }
    }

    /** 读取主播放器内核偏好；mpv 不可用时回退 ExoPlayer。 */
    private fun resolveKernel(): PlaybackKernel {
        val saved = runBlocking(Dispatchers.IO) {
            runCatching { playbackDao.preference(PlaybackKernel.PREFERENCE_KEY)?.stringValue }.getOrNull()
        }
        val requested = PlaybackKernel.fromKey(saved)
        if (requested == PlaybackKernel.MPV && !MPVLib.loadNative()) {
            AppLog.w(TAG, "mpv native unavailable, fallback to ExoPlayer")
            return PlaybackKernel.EXOPLAYER
        }
        return requested
    }

    private fun savedDecoder(): DecoderPreference = DecoderPreference.fromKey(
        runBlocking(Dispatchers.IO) {
            runCatching { playbackDao.preference(PlayerHolder.KEY_DECODER)?.stringValue }.getOrNull()
        },
    )

    /** 设置面板点「播放内核」：保存偏好 + 同步落进度，然后重建 Activity 续播。 */
    private fun cycleKernel() {
        val next = kernel.next()
        // 先同步保存当前进度，避免重建 Activity 时 onStop 的异步落库还没完成
        val item = queue.getOrNull(currentIndex)
        val pos = activeGateway.positionMs
        val dur = activeGateway.durationMs
        runBlocking(Dispatchers.IO) {
            runCatching {
                playbackDao.putPreference(
                    PreferenceEntity(key = PlaybackKernel.PREFERENCE_KEY, stringValue = next.key),
                )
                if (item != null && dur > 0L) {
                    playbackDao.upsertState(
                        com.replica.core.data.local.entity.PlaybackStateEntity(
                            sourceUri = item.path,
                            mediaTitle = item.displayName,
                            positionMs = pos,
                            durationMs = dur,
                            updatedAt = System.currentTimeMillis(),
                        ),
                    )
                }
            }.onFailure { AppLog.w(TAG, "切换播放内核失败", it) }
        }
        AppLog.i(TAG, "switch playback kernel: $kernel -> $next")
        // recreate() 会保留 ViewModelStore；不清空的话 PlayerViewModel 仍是旧网关/旧内核，
        // 界面会停留在 ExoPlayer（模拟器实测）。清空后由新 Activity 重新创建。
        viewModelStore.clear()
        recreate()
    }

    companion object {
        const val EXTRA_PATHS = "paths"
        const val EXTRA_INDEX = "index"
        private const val TAG = "PlayerActivity"
    }
}

/** 播放界面的 Compose 宿主：把真实网关与本地 dao 组装进 ViewModel。 */
@Composable
fun PlayerHost(
    queue: List<UiVideoFile>,
    startIndex: Int,
    gateway: PlaybackGateway,
    exoGateway: MediaControllerGateway,
    mpvGateway: MpvPlaybackGateway? = null,
    kernel: PlaybackKernel = PlaybackKernel.EXOPLAYER,
    playbackDao: PlaybackDao,
    dispatchers: AppDispatchers,
    subtitleSource: OnlineSubtitleSource? = null,
    castController: CastController? = null,
    onIndexChanged: (Int) -> Unit = {},
    onCycleKernel: () -> Unit = {},
    onExit: () -> Unit,
    viewModel: PlayerViewModel = viewModel(
        // 切换内核后 recreate()，必须用不同的 key 才能拿到绑定新网关的 ViewModel；
        // 否则会复用旧内核的 ViewModel（模拟器实测：界面仍显示 ExoPlayer 且 mpv 不启动）。
        key = "player-${kernel.key}",
        factory = object : ViewModelProvider.Factory {
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                @Suppress("UNCHECKED_CAST")
                return PlayerViewModel(
                    gateway, playbackDao, dispatchers, subtitleSource, castController, kernel,
                ) as T
            }
        },
    ),
) {
    val state by viewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    // 弹幕叠加层：独立 ViewModel，生命周期跟随播放器
    val danmakuVm: com.replica.app.ui.danmu.DanmakuOverlayViewModel = koinViewModel()
    val danmakuState by danmakuVm.state.collectAsState()
    val currentVideoName = state.queue.current()?.displayName.orEmpty()
    // 字幕轨面板「从本地选择字幕」：SAF 选文件 → 复制到缓存 → 交给网关挂载
    val localSubtitlePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                val displayName = context.contentResolver.query(
                    uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null,
                )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                    ?.takeIf { it.isNotBlank() }
                    ?: uri.lastPathSegment?.substringAfterLast('/')
                    ?: "subtitle.srt"
                val ext = displayName.substringAfterLast('.', "srt").lowercase()
                    .takeIf { it in setOf("srt", "ass", "ssa", "vtt", "sub") } ?: "srt"
                val dir = File(context.cacheDir, "local_subtitles").apply { mkdirs() }
                val target = File(dir, "local_${System.currentTimeMillis()}.$ext")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                } ?: error("字幕文件为空")
                viewModel.chooseLocalSubtitle(target.absolutePath, displayName)
            }.onFailure { AppLog.w("PlayerHost", "读取本地字幕失败", it) }
        }
    }

    // 控制器连上再起播，避免命令打到未就绪的会话上
    LaunchedEffect(Unit) {
        if (kernel == PlaybackKernel.MPV && mpvGateway != null) {
            // mpv：Surface 由 MpvPlayerSurface 异步就绪，gateway 会记住待播项
            viewModel.start(PlaybackQueue(queue, startIndex))
            viewModel.onPlayerReady()
        } else {
            while (exoGateway.controller == null) delay(50)
            exoGateway.attachItems(queue)
            viewModel.start(PlaybackQueue(queue, startIndex))
            viewModel.onPlayerReady()
        }
    }

    // 进度轮询：250ms 足够顺滑且不抢主线程
    LaunchedEffect(Unit) {
        while (true) {
            viewModel.onTick()
            delay(250)
        }
    }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

        LaunchedEffect(state.queue.currentIndex) {
            onIndexChanged(state.queue.currentIndex)
        }

        LaunchedEffect(danmakuState.message) {
            danmakuState.message?.let {
                snackbarHostState.showSnackbar(it)
                danmakuVm.consumeMessage()
            }
        }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        // 视频画面：ExoPlayer 用 PlayerView；mpv 用 TextureView 直接渲染
        if (kernel == PlaybackKernel.MPV && mpvGateway != null) {
            MpvPlayerSurface(
                gateway = mpvGateway,
                resizeMode = state.resizeMode,
                zoomScale = state.zoomScale,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            PlayerSurface(
                gateway = exoGateway,
                resizeMode = state.resizeMode,
                zoomScale = state.zoomScale,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // 弹幕叠加层：盖在视频上、不拦截手势
        com.replica.app.ui.danmu.DanmakuOverlay(
            danmaku = danmakuState.danmaku,
            positionMs = state.positionMs,
            enabled = danmakuState.enabled,
            modifier = Modifier.fillMaxSize(),
        )

        // 单击显隐控制层、左右双击快进快退、双指缩放、左右竖滑亮度/音量。
        // 手势区放在控制层之下，否则会抢走 PlayerScreen 内按钮/进度条的点击事件。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) { playerPinchZoom(viewModel) }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { viewModel.toggleControls() },
                        onDoubleTap = { offset ->
                            if (offset.x < size.width / 2f) viewModel.seekBackward() else viewModel.seekForward()
                        },
                    )
                }
                .pointerInput(Unit) { playerVerticalDrag(viewModel) },
        )

        AnimatedVisibility(visible = state.controlsVisible, enter = fadeIn(), exit = fadeOut()) {
            PlayerScreen(
                state = state,
                onToggleControls = viewModel::toggleControls,
                onTogglePlayPause = viewModel::togglePlayPause,
                onSeekTo = viewModel::seekTo,
                onSeekBackward = viewModel::seekBackward,
                onSeekForward = viewModel::seekForward,
                onNext = viewModel::next,
                onPrevious = viewModel::previous,
                onCycleSpeed = viewModel::cycleSpeed,
                onCycleResize = viewModel::cycleResizeMode,
                onToggleRepeat = viewModel::toggleRepeat,
                onCycleDecoder = viewModel::cycleDecoder,
                onToggleDanmaku = { danmakuVm.toggle(currentVideoName, state.durationMs) },
                onCycleKernel = onCycleKernel,
                onOpenCast = viewModel::openCastSheet,
                onCloseCast = viewModel::closeCastSheet,
                onDiscoverCast = viewModel::discoverCastDevices,
                onCastTo = viewModel::castTo,
                onStopCast = viewModel::stopCast,
                onToggleQueueSheet = viewModel::toggleQueueSheet,
                onPlayAt = viewModel::playAt,
                onAudioSheet = viewModel::openAudioSheet,
                onSubtitleSheet = viewModel::openSubtitleSheet,
                onSettingsSheet = viewModel::openSettingsSheet,
                onSelectAudioTrack = viewModel::selectAudio,
                onSelectSubtitleTrack = viewModel::selectSubtitle,
                onOpenSubtitleSearch = viewModel::openSubtitleSearch,
                onPickLocalSubtitle = { localSubtitlePicker.launch(arrayOf("*/*")) },
                onCloseSubtitleSearch = viewModel::closeSubtitleSearch,
                onSubtitleSearchQuery = viewModel::updateSubtitleSearchQuery,
                onSearchSubtitles = viewModel::searchSubtitles,
                onChooseSubtitleResult = viewModel::chooseSubtitleResult,
                onCloseSheets = viewModel::closeSheets,
                onLaterMilestone = viewModel::showLaterMilestone,
                onExit = onExit,
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter),
        )

        // 手势 HUD：缩放/亮度/音量提示，短暂出现后淡出
        com.replica.app.ui.player.GestureHud(
            text = state.gestureHint,
            visible = state.hintVisible,
            modifier = Modifier.align(Alignment.Center),
        )
    }
}

/** 播放队列在 Intent 里的小型序列化（不引入额外依赖，字段稳定可回放）。 */
object PathsPayload {
    private const val SEP = ";;"
    private const val FIELD = "|"

    fun encode(items: List<UiVideoFile>): String =
        items.joinToString(SEP) { file ->
            listOf(
                file.id.toString(),
                file.path,
                file.displayName,
                file.durationMs.toString(),
                file.sizeBytes.toString(),
                file.streamUrl.orEmpty(),
            )
                .joinToString(FIELD)
        }

    fun decode(payload: String?): List<UiVideoFile> {
        if (payload.isNullOrBlank()) return emptyList()
        return payload.split(SEP).mapNotNull { entry ->
            val fields = entry.split(FIELD)
            // 兼容旧 5 字段格式（本地文件），第 6 段 streamUrl 缺省即本地
            if (fields.size < 5) return@mapNotNull null
            val id = fields[0].toLongOrNull() ?: return@mapNotNull null
        UiVideoFile(
            id = id,
            path = fields[1],
            displayName = fields[2],
            durationMs = fields[3].toLongOrNull() ?: 0L,
            sizeBytes = fields[4].toLongOrNull() ?: 0L,
            streamUrl = fields.getOrNull(5)?.takeIf { it.isNotBlank() },
        )
        }
    }
}
