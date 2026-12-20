package com.replica.app.ui.player

import android.view.ViewGroup
import android.widget.FrameLayout
import android.view.Surface
import android.view.TextureView
import android.graphics.SurfaceTexture
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.draw.scale
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.replica.app.player.MediaControllerGateway
import com.replica.app.player.MpvPlaybackGateway
import com.replica.app.player.PlayerViewModel
import com.replica.app.player.TrackChoice
import com.replica.app.ui.formatClock

/** 手势 HUD：缩放/亮度/音量提示，位置对齐原版——屏幕中上方一小块胶囊。 */
@Composable
fun GestureHud(
    text: String?,
    visible: Boolean,
    modifier: Modifier = Modifier,
) {
    androidx.compose.animation.AnimatedVisibility(
        visible = visible && !text.isNullOrBlank(),
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier,
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Color(0xB3000000))
                .padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            Text(text = text ?: "", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/**
 * 视频画面。PlayerView 绑的是连接服务端会话的 [androidx.media3.session.MediaController]，
 * 因此通知栏/锁屏控制与画面是同一个播放器实例。
 */
@Composable
fun PlayerSurface(
    gateway: MediaControllerGateway,
    resizeMode: Int,
    zoomScale: Float = 1f,
    modifier: Modifier = Modifier,
) {
    val controller by gateway.controllerState
    if (controller == null) {
        Box(modifier = modifier.background(Color.Black), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = Color.White)
                Spacer(Modifier.height(12.dp))
                Text("正在连接播放服务…", color = Color.White, fontSize = 13.sp)
            }
        }
        return
    }
    val mode = when (resizeMode) {
        1 -> AspectRatioFrameLayout.RESIZE_MODE_FILL
        2 -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
        else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
    }
    AndroidView(
        modifier = modifier.background(Color.Black).scale(zoomScale),
        factory = { context ->
            PlayerView(context).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                setBackgroundColor(android.graphics.Color.BLACK)
                useController = false
                setShutterBackgroundColor(android.graphics.Color.BLACK)
                this.resizeMode = mode
                player = controller
            }
        },
        update = { view -> view.resizeMode = mode },
    )
}

/**
 * mpv 内核的视频画面：TextureView 的 SurfaceTexture 直接交给 libmpv 渲染。
 * 与 [PlayerSurface]（ExoPlayer 的 PlayerView）并列，由播放内核选择决定用哪个。
 */
@Composable
fun MpvPlayerSurface(
    gateway: MpvPlaybackGateway,
    resizeMode: Int,
    zoomScale: Float = 1f,
    modifier: Modifier = Modifier,
) {
    AndroidView(
        modifier = modifier.background(Color.Black).scale(zoomScale),
        factory = { context ->
            TextureView(context).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    private var surface: Surface? = null

                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                        val s = Surface(st)
                        surface = s
                        gateway.onSurfaceAvailable(s)
                    }

                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) = Unit

                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                        gateway.onSurfaceDestroyed()
                        runCatching { surface?.release() }
                        surface = null
                        return true
                    }

                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                }
            }
        },
    )
}

/** 控制层：顶部标题区 + 进度条 + 中部键 + 底部图标排。布局对齐原版 e004。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    state: PlayerViewModel.UiState,
    onToggleControls: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekBackward: () -> Unit,
    onSeekForward: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onCycleSpeed: () -> Unit,
    onCycleResize: () -> Unit,
    onToggleRepeat: () -> Unit,
    onCycleDecoder: () -> Unit = {},
    onToggleDanmaku: () -> Unit = {},
    onCycleKernel: () -> Unit = {},
    onOpenCast: () -> Unit = {},
    onCloseCast: () -> Unit = {},
    onDiscoverCast: () -> Unit = {},
    onCastTo: (com.replica.core.network.dlna.DlnaProtocol.DlnaDevice) -> Unit = {},
    onStopCast: () -> Unit = {},
    onToggleQueueSheet: () -> Unit,
    onPlayAt: (Int) -> Unit,
    onAudioSheet: () -> Unit = {},
    onSubtitleSheet: () -> Unit = {},
    onSettingsSheet: () -> Unit = {},
    onSelectAudioTrack: (TrackChoice) -> Unit = {},
    onSelectSubtitleTrack: (TrackChoice) -> Unit = {},
    onOpenSubtitleSearch: () -> Unit = {},
    onPickLocalSubtitle: () -> Unit = {},
    onCloseSubtitleSearch: () -> Unit = {},
    onSubtitleSearchQuery: (String) -> Unit = {},
    onSearchSubtitles: () -> Unit = {},
    onChooseSubtitleResult: (com.replica.core.subtitle.SubtitleResult) -> Unit = {},
    onCloseSheets: () -> Unit = {},
    onLaterMilestone: (String) -> Unit,
    onExit: () -> Unit,
) {
    // 注意：不要给根容器铺不透明背景，否则控制层显示时会盖住视频画面（真机验证发现）。
    Box(modifier = Modifier.fillMaxSize()) {
        // ---- 顶部：返回 + “8/15 • 文件名” ----
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 4.dp, end = 12.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButtonVector(
                icon = Icons.Rounded.ArrowBack,
                description = "返回",
                onClick = onExit,
            )
            Text(
                text = buildString {
                    if (state.header.isNotEmpty()) append("${state.header} • ")
                    append(state.title)
                },
                color = Color(0xFFCBD7F5),
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                modifier = Modifier.padding(start = 4.dp).weight(1f),
            )
        }

        // ---- 底部控制区 ----
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color(0xCC000000))
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = formatClock(state.positionMs),
                    color = Color.White,
                    fontSize = 13.sp,
                )
                Spacer(Modifier.width(10.dp))
                NeoSeekBar(
                    positionMs = state.positionMs,
                    durationMs = state.durationMs,
                    onSeekTo = onSeekTo,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = formatClock(state.durationMs),
                    color = Color.White,
                    fontSize = 13.sp,
                )
            }

            Spacer(Modifier.height(6.dp))

            // 中部三个键
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButtonVector(
                    icon = Icons.Rounded.SkipPrevious,
                    description = "上一个",
                    enabled = !state.isSingleFile,
                    onClick = onPrevious,
                )
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .background(Color(0x33FFFFFF), RoundedCornerShape(50))
                        .clickable { onTogglePlayPause() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (state.isPlaying) "暂停" else "播放",
                        tint = Color.White,
                        modifier = Modifier.size(34.dp),
                    )
                }
                IconButtonVector(
                    icon = Icons.Rounded.SkipNext,
                    description = "下一个",
                    enabled = !state.isSingleFile,
                    onClick = onNext,
                )
            }

            Spacer(Modifier.height(10.dp))

            // 底部图标排（顺序与原版 e004 一致）
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ActionIcon(Icons.Rounded.LibraryMusic, "播放列表", onToggleQueueSheet)
                ActionIcon(Icons.Rounded.ScreenRotation, "画面适配", onCycleResize)
                ActionIcon(
                    Icons.Rounded.HighQuality,
                    "硬件解码 ${state.decoderPreference.label}",
                    onCycleDecoder,
                )
                ActionIcon(Icons.Rounded.Cast, "投屏", onOpenCast)
                ActionIcon(Icons.Rounded.Subtitles, "弹幕", onToggleDanmaku)
                ActionIcon(Icons.Rounded.Subtitles, "字幕轨", onSubtitleSheet)
                ActionIcon(Icons.Rounded.Audiotrack, "音轨", onAudioSheet)
                ActionIcon(Icons.Rounded.Speed, "倍速 ${state.speed}x", onCycleSpeed)
                ActionIcon(
                    icon = if (state.repeatMode == 1) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    description = "循环",
                    onClick = onToggleRepeat,
                )
                ActionIcon(Icons.Rounded.MoreHoriz, "更多设置", onSettingsSheet)
            }
        }

        // ---- 字幕轨 / 音轨 / 更多设置 底表 ----
        if (state.subtitleSheetVisible) {
            ModalBottomSheet(
                onDismissRequest = onCloseSheets,
                sheetState = rememberModalBottomSheetState(),
            ) {
                Column(modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
                    TrackSheet(
                        title = "字幕轨",
                        tracks = state.subtitleTracks,
                        onSelect = onSelectSubtitleTrack,
                        onPickLocal = onPickLocalSubtitle,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0x1A2B5ACF))
                            .clickable { onOpenSubtitleSearch() }
                            .padding(vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = "在线检索字幕",
                            color = Color(0xFF93A8F8),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        if (state.subtitleSearchVisible) {
            SubtitleSearchSheet(
                state = state,
                onQueryChange = onSubtitleSearchQuery,
                onSearch = onSearchSubtitles,
                onChoose = onChooseSubtitleResult,
                onClose = onCloseSubtitleSearch,
            )
        }

        if (state.castSheetVisible) {
            CastSheet(
                state = state,
                onDiscover = onDiscoverCast,
                onCastTo = onCastTo,
                onStopCast = onStopCast,
                onClose = onCloseCast,
            )
        }

        if (state.audioSheetVisible) {
            ModalBottomSheet(
                onDismissRequest = onCloseSheets,
                sheetState = rememberModalBottomSheetState(),
            ) {
                TrackSheet(
                    title = "音轨",
                    tracks = state.audioTracks,
                    onSelect = onSelectAudioTrack,
                )
            }
        }

        if (state.settingsSheetVisible) {
            ModalBottomSheet(
                onDismissRequest = onCloseSheets,
                sheetState = rememberModalBottomSheetState(),
            ) {
                PlayerSettingsSheet(
                    state = state,
                    onCycleSpeed = onCycleSpeed,
                    onCycleResize = onCycleResize,
                    onToggleRepeat = onToggleRepeat,
                    onCycleKernel = onCycleKernel,
                )
            }
        }

        if (state.queueSheetVisible) {
            ModalBottomSheet(
                onDismissRequest = onToggleQueueSheet,
                sheetState = rememberModalBottomSheetState(),
            ) {
                Column(modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
                    Text(
                        text = "播放列表（${state.queue.currentIndex + 1}/${state.queue.size}）",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(12.dp))
                    LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                        items(state.queue.items) { item ->
                            val index = state.queue.items.indexOf(item)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onPlayAt(index) }
                                    .padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = item.displayName,
                                    color = if (index == state.queue.currentIndex) Color(0xFF2B5ACF) else Color.Unspecified,
                                    fontWeight = if (index == state.queue.currentIndex) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 14.sp,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 音轨/字幕轨选择底表：当前轨高亮，空列表给说明而不是空白面板。 */
@Composable
private fun TrackSheet(
    title: String,
    tracks: List<TrackChoice>,
    onSelect: (TrackChoice) -> Unit,
    onPickLocal: (() -> Unit)? = null,
) {
    Column(modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        if (tracks.isEmpty()) {
            Text(
                text = "这个文件只有一个内置轨，无可切换项",
                color = Color(0xFF9AA3B2),
                fontSize = 13.sp,
            )
            return@Column
        }
        LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
            items(tracks) { track ->
                val highlight = track.selected || (track.isOffChoice && tracks.none { it.selected })
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(track) }
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = track.label,
                        color = if (highlight) Color(0xFF93A8F8) else Color.White,
                        fontWeight = if (highlight) FontWeight.Bold else FontWeight.Normal,
                        fontSize = 14.sp,
                        modifier = Modifier.weight(1f),
                    )
                    if (highlight) Text("当前", color = Color(0xFF93A8F8), fontSize = 12.sp)
                }
            }
        }
        if (onPickLocal != null) {
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF2B5ACF))
                    .clickable { onPickLocal() }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("从本地选择字幕…", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** 更多设置：把已经在控制条上能用的几项放进一个面板，并带一句状态说明。 */
@Composable
private fun PlayerSettingsSheet(
    state: PlayerViewModel.UiState,
    onCycleSpeed: () -> Unit,
    onCycleResize: () -> Unit,
    onToggleRepeat: () -> Unit,
    onCycleKernel: () -> Unit,
) {
    val resizeName = when (state.resizeMode) {
        1 -> "填充"
        2 -> "裁切"
        else -> "适应"
    }
    val repeatName = when (state.repeatMode) {
        1 -> "单个循环"
        2 -> "列表循环"
        else -> "不循环"
    }
    Column(modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
        Text("播放设置", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        SettingsRow("倍速", "${state.speed}x", onCycleSpeed)
        SettingsRow("画面", resizeName, onCycleResize)
        SettingsRow("循环", repeatName, onToggleRepeat)
        SettingsRow("播放内核", state.kernel.label, onCycleKernel)
        Spacer(Modifier.height(12.dp))
        Text(
            text = "播放内核可在 ExoPlayer（MediaSession，支持通知栏/锁屏控制）与 mpv 原生内核间切换；切换会重新打开播放器并从上次位置续播。",
            color = Color(0xFF9AA3B2),
            fontSize = 12.sp,
        )
    }
}

/**
 * 在线字幕检索面板：输入片名 → 查四源 → 点结果下载并挂到当前播放项。
 * 空结果/失败都给一句可执行提示，不显示空白面板。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SubtitleSearchSheet(
    state: PlayerViewModel.UiState,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onChoose: (com.replica.core.subtitle.SubtitleResult) -> Unit,
    onClose: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(),
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Text("在线检索字幕", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1B2333))
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = state.subtitleSearchQuery,
                    onValueChange = onQueryChange,
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    placeholder = { Text("片名关键词，如 流浪地球", fontSize = 14.sp) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    textStyle = androidx.compose.ui.text.TextStyle(fontSize = 14.sp),
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (state.subtitleSearching) Color(0xFFB9C3D6) else Color(0xFF2B5ACF))
                        .clickable(enabled = !state.subtitleSearching) { onSearch() }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (state.subtitleSearching) "搜索中…" else "搜索",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            if (state.subtitleSearching) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("正在检索字幕源…", fontSize = 13.sp, color = Color(0xFF6B7686))
                }
            }
            state.subtitleSearchMessage?.let { msg ->
                Text(msg, fontSize = 13.sp, color = Color(0xFF6B7686))
                Spacer(Modifier.height(8.dp))
            }
            if (state.subtitleResults.isNotEmpty()) {
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    items(state.subtitleResults) { result ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !state.subtitleSearching) { onChoose(result) }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = result.fileName,
                                    color = Color(0xFF1B2333),
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                )
                                Text(
                                    text = buildString {
                                        append(result.languageName)
                                        append(" · ")
                                        append(result.format.name)
                                        append(" · ")
                                        append(result.providerId)
                                        if (result.downloadCount > 0) append(" · ${result.downloadCount} 次下载")
                                    },
                                    color = Color(0xFF6B7686),
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                )
                            }
                            Text("使用", color = Color(0xFF2B5ACF), fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}

/** 投屏面板：发现 DLNA 设备 → 点设备把播放地址交给渲染端。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CastSheet(
    state: PlayerViewModel.UiState,
    onDiscover: () -> Unit,
    onCastTo: (com.replica.core.network.dlna.DlnaProtocol.DlnaDevice) -> Unit,
    onStopCast: () -> Unit,
    onClose: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(),
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Text("投屏（DLNA）", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1B2333))
            Spacer(Modifier.height(6.dp))
            Text(
                "把视频地址交给电视/盒子播放，手机不转码；设备需与手机在同一 Wi-Fi 并开启 DLNA 接收。",
                fontSize = 12.sp,
                color = Color(0xFF6B7686),
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (state.castDiscovering) Color(0xFFB9C3D6) else Color(0xFF2B5ACF))
                        .clickable(enabled = !state.castDiscovering) { onDiscover() }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (state.castDiscovering) "搜索中…" else "搜索设备",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                if (state.castActiveDevice != null) {
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "停止投屏",
                        color = Color(0xFFC0392B),
                        fontSize = 13.sp,
                        modifier = Modifier.clickable { onStopCast() }.padding(8.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            state.castMessage?.let { msg ->
                Text(msg, fontSize = 13.sp, color = Color(0xFF6B7686))
                Spacer(Modifier.height(6.dp))
            }
            state.castActiveDevice?.let { active ->
                Text("正在投屏到：${active.friendlyName}", fontSize = 13.sp, color = Color(0xFF2E7D32))
                Spacer(Modifier.height(6.dp))
            }
            if (state.castDevices.isNotEmpty()) {
                LazyColumn(modifier = Modifier.heightIn(max = 300.dp)) {
                    items(state.castDevices) { device ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onCastTo(device) }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(device.friendlyName, color = Color(0xFF1B2333), fontSize = 14.sp)
                                Text(
                                    text = device.baseUrl,
                                    color = Color(0xFF9AA3B2),
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text("投屏", color = Color(0xFF2B5ACF), fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsRow(label: String, value: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable { onClick() }.padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Text(value, color = Color(0xFF93A8F8), fontSize = 14.sp)
    }
}

/** 细进度条（可点可拖）：两端时间由调用方给，这里只画轨道、把手并接管手势。 */
@Composable
fun NeoSeekBar(
    positionMs: Long,
    durationMs: Long,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier,
    trackColor: Color = Color(0x66FFFFFF),
    playedColor: Color = Color(0xFF93A8F8),
    thumbColor: Color = Color(0xFF93A8F8),
) {
    val fraction = if (durationMs <= 0L) 0f else (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .height(24.dp)
            .fillMaxWidth()
            .pointerInput(durationMs) {
                detectTapAndDragSeek { f -> onSeekTo(fractionToMs(f, durationMs)) }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .background(trackColor, RoundedCornerShape(2.dp)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(4.dp)
                    .background(playedColor, RoundedCornerShape(2.dp)),
            )
        }
        // 把手：用 Spacer 权重把圆点推到当前进度处
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Spacer(modifier = Modifier.weight(if (fraction <= 0.001f) 0.001f else fraction))
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .background(thumbColor, RoundedCornerShape(50)),
            )
            Spacer(modifier = Modifier.weight((1f - fraction).coerceAtLeast(0.001f)))
        }
    }
}

/** 进度条手势：点击定位 + 横向拖动连续 seek（同一个循环里统一处理，避免相互抢占）。 */
private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.detectTapAndDragSeek(
    onFraction: (Float) -> Unit,
) {
    awaitPointerEventScope {
        while (true) {
            val down = awaitFirstDown()
            var pressed = true
            while (pressed) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: continue
                val width = size.width.toFloat()
                if (width > 0f) onFraction((change.position.x / width).coerceIn(0f, 1f))
                pressed = change.pressed
            }
        }
    }
}

@Composable
private fun IconButtonVector(
    icon: ImageVector,
    description: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = if (enabled) Color.White else Color(0x66FFFFFF),
            modifier = Modifier.size(26.dp),
        )
    }
}

@Composable
private fun ActionIcon(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = Color.White,
            modifier = Modifier.size(22.dp),
        )
    }
}

/** 供测试直接调用的纯逻辑：把像素位置转成毫秒。 */
internal fun fractionToMs(fraction: Float, durationMs: Long): Long =
    (fraction.coerceIn(0f, 1f) * durationMs.toFloat()).toLong()
