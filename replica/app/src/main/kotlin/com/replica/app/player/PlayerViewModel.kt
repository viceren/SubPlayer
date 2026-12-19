package com.replica.app.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.replica.core.common.AppDispatchers
import com.replica.core.data.local.dao.PlaybackDao
import com.replica.core.data.local.entity.PlaybackStateEntity
import com.replica.core.data.local.entity.PreferenceEntity
import com.replica.core.data.local.entity.RecentPlayEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.replica.app.ui.UiVideoFile
import com.replica.app.ui.playlistHeader
import com.replica.core.common.AppLog
import com.replica.core.subtitle.SubtitleResult

/**
 * 播放器状态与效果级行为（对齐原版 e003/e004 的控制条）：
 * 续播（记录并恢复 position）、最近播放入库、播放列表导航、倍速/循环/画面适配循环。
 */
class PlayerViewModel(
    private val gateway: PlaybackGateway,
    private val playbackDao: PlaybackDao,
    private val dispatchers: AppDispatchers,
    private val subtitleSource: OnlineSubtitleSource? = null,
    private val castController: CastController? = null,
    private val kernel: PlaybackKernel = PlaybackKernel.EXOPLAYER,
) : ViewModel() {

    data class UiState(
        val queue: PlaybackQueue = PlaybackQueue(emptyList()),
        val header: String = "",
        val title: String = "",
        val positionMs: Long = 0,
        val durationMs: Long = 0,
        val isPlaying: Boolean = false,
        val controlsVisible: Boolean = true,
        val speed: Float = 1.0f,
        val repeatMode: Int = 1,
        val resizeMode: Int = 0,
        val queueSheetVisible: Boolean = false,
        val zoomScale: Float = PlaybackGateway.MIN_ZOOM,
        val gestureHint: String? = null,
        val hintVisible: Boolean = false,
        val audioSheetVisible: Boolean = false,
        val subtitleSheetVisible: Boolean = false,
        val settingsSheetVisible: Boolean = false,
        val audioTracks: List<TrackChoice> = emptyList(),
        val subtitleTracks: List<TrackChoice> = emptyList(),
        // ---- 在线字幕检索 ----
        val subtitleSearchVisible: Boolean = false,
        val subtitleSearchQuery: String = "",
        val subtitleSearching: Boolean = false,
        val subtitleResults: List<SubtitleResult> = emptyList(),
        val subtitleSearchMessage: String? = null,
        // ---- 解码档位（硬件解码按钮） ----
        val decoderPreference: DecoderPreference = DecoderPreference.AUTO,
        // ---- 播放内核（ExoPlayer / mpv 原生） ----
        val kernel: PlaybackKernel = PlaybackKernel.EXOPLAYER,
        // ---- 投屏（DLNA）----
        val castSheetVisible: Boolean = false,
        val castDiscovering: Boolean = false,
        val castDevices: List<com.replica.core.network.dlna.DlnaProtocol.DlnaDevice> = emptyList(),
        val castMessage: String? = null,
        val castActiveDevice: com.replica.core.network.dlna.DlnaProtocol.DlnaDevice? = null,
        val message: String? = null,
    ) {
        val hasQueue: Boolean get() = queue.size > 0
        val isSingleFile: Boolean get() = queue.size <= 1
        val progress: Float
            get() = if (durationMs <= 0L) 0f else (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    }

    private val _state = MutableStateFlow(UiState(kernel = kernel))
    val state: StateFlow<UiState> = _state.asStateFlow()

    /** 由 Activity 在拿到参数后调用一次；读取已存播放位置并恢复。 */
    fun start(queue: PlaybackQueue) {
        if (queue.items.isEmpty()) return
        _state.value = _state.value.copy(
            queue = queue,
            header = playlistHeader(queue.currentIndex, queue.size),
            title = queue.current()?.displayName ?: "",
        )
        viewModelScope.launch {
            val item = queue.current() ?: return@launch
            val saved = runCatching { playbackDao.stateFor(item.path) }.getOrNull()
            val resumeAt = saved?.positionMs?.takeIf { it > 0L && it < (saved.durationMs - 1_000L) } ?: 0L
            withContext(dispatchers.main) {
                gateway.play(queue.currentIndex)
                if (resumeAt > 0L) gateway.restoreState(resumeAt)
                onPlayerReady()
            }
            recordRecent(item)
        }
        publishBus()
    }

    fun onPlayerReady() {
        _state.value = _state.value.copy(
            positionMs = gateway.positionMs,
            durationMs = gateway.durationMs,
            isPlaying = gateway.isPlaying,
            speed = gateway.speed,
            repeatMode = gateway.repeatMode,
            resizeMode = gateway.resizeMode,
            decoderPreference = gateway.decoderPreference,
        )
    }

    /** 周期性由 Activity 的 progress 轮询调用，驱动进度条与迷你条。 */
    fun onTick() {
        val s = _state.value
        _state.value = s.copy(
            positionMs = gateway.positionMs,
            durationMs = gateway.durationMs,
            isPlaying = gateway.isPlaying,
        )
        publishBus()
    }

    // ------------------------------------------------------- 手势

    private var hintJob: kotlinx.coroutines.Job? = null

    /** 双指缩放：返回夹紧后的倍率。 */
    fun onZoom(factor: Float): Float {
        val scale = gateway.applyZoom(factor)
        _state.value = _state.value.copy(zoomScale = scale)
        showHint(gestureHudText(scale))
        return scale
    }

    /** 竖滑：左侧亮度右侧音量，[fraction] 取 1 = 顶/最大。 */
    fun onVerticalDrag(isLeftSide: Boolean, fraction: Float) {
        if (isLeftSide) {
            val ok = gateway.setBrightness(fraction)
            showHint(if (ok) "亮度 ${percentText(fraction)}" else "亮度：系统限制")
        } else {
            gateway.setVolume(fraction)
            showHint("音量 ${percentText(gateway.volume)}")
        }
    }

    fun resetZoom() {
        gateway.applyZoom(0f)
        _state.value = _state.value.copy(zoomScale = PlaybackGateway.MIN_ZOOM)
    }

    private fun showHint(text: String) {
        hintJob?.cancel()
        _state.value = _state.value.copy(gestureHint = text, hintVisible = true)
        hintJob = viewModelScope.launch {
            kotlinx.coroutines.delay(900)
            _state.value = _state.value.copy(hintVisible = false)
        }
    }

    fun togglePlayPause() {
        gateway.togglePlayPause()
        onTick()
    }

    fun toggleControls() {
        _state.value = _state.value.copy(controlsVisible = !_state.value.controlsVisible)
    }

    fun seekTo(positionMs: Long) {
        val clamped = positionMs.coerceIn(0L, maxOf(gateway.durationMs, 0L))
        gateway.seekTo(clamped)
        _state.value = _state.value.copy(positionMs = clamped)
        publishBus()
    }

    fun seekBackward() {
        gateway.seekBy(-PlaybackGateway.SEEK_STEP_MS)
        onTick()
    }

    fun seekForward() {
        gateway.seekBy(PlaybackGateway.SEEK_STEP_MS)
        onTick()
    }

    fun next() {
        goto(_state.value.queue.run { PlaybackQueue(items, (currentIndex + 1).coerceAtMost(size - 1)) })
    }

    fun previous() {
        goto(_state.value.queue.run { PlaybackQueue(items, (currentIndex - 1).coerceAtLeast(0)) })
    }

    fun playAt(index: Int) {
        goto(PlaybackQueue(_state.value.queue.items, index))
    }

    private fun goto(queue: PlaybackQueue) {
        if (queue.items.isEmpty()) return
        if (queue.currentIndex == _state.value.queue.currentIndex) {
            _state.value = _state.value.copy(queueSheetVisible = false)
            return
        }
        _state.value = _state.value.copy(
            queue = queue,
            header = playlistHeader(queue.currentIndex, queue.size),
            title = queue.current()?.displayName ?: "",
            queueSheetVisible = false,
        )
        gateway.play(queue.currentIndex)
        publishBus()
        viewModelScope.launch {
            queue.current()?.let { item ->
                val saved = runCatching { playbackDao.stateFor(item.path) }.getOrNull()
                val resumeAt = saved?.positionMs?.takeIf { it > 0L && it < (saved.durationMs - 1_000L) } ?: 0L
                gateway.restoreState(resumeAt)
                recordRecent(item)
            }
        }
    }

    fun cycleSpeed() {
        val steps = PlaybackGateway.SPEED_STEPS
        val current = if (_state.value.speed in steps) _state.value.speed else 1.0f
        val nextValue = steps[(steps.indexOf(current) + 1) % steps.size]
        gateway.cycleSpeed()
        _state.value = _state.value.copy(speed = nextValue, message = "倍速 $nextValue")
    }

    fun cycleResizeMode() {
        gateway.cycleResizeMode()
        _state.value = _state.value.copy(resizeMode = gateway.resizeMode)
    }

    // ------------------------------------------------------- 音轨 / 字幕轨

    fun openAudioSheet() {
        _state.value = _state.value.copy(
            audioSheetVisible = true,
            subtitleSheetVisible = false,
            settingsSheetVisible = false,
            queueSheetVisible = false,
            audioTracks = gateway.availableTracks(isText = false),
        )
    }

    fun openSubtitleSheet() {
        _state.value = _state.value.copy(
            subtitleSheetVisible = true,
            audioSheetVisible = false,
            settingsSheetVisible = false,
            queueSheetVisible = false,
            subtitleTracks = withOffChoice(gateway.availableTracks(isText = true)),
        )
    }

    fun openSettingsSheet() {
        _state.value = _state.value.copy(
            settingsSheetVisible = true,
            audioSheetVisible = false,
            subtitleSheetVisible = false,
            queueSheetVisible = false,
        )
    }

    fun closeSheets() {
        _state.value = _state.value.copy(
            audioSheetVisible = false,
            subtitleSheetVisible = false,
            settingsSheetVisible = false,
        )
    }

    fun selectAudio(track: TrackChoice) {
        gateway.selectTrack(track)
        _state.value = _state.value.copy(
            audioTracks = gateway.availableTracks(isText = false),
            message = "音轨：${track.label}",
        )
    }

    fun selectSubtitle(track: TrackChoice) {
        gateway.selectTrack(track)
        _state.value = _state.value.copy(
            subtitleTracks = withOffChoice(gateway.availableTracks(isText = true)),
            message = if (track.isOffChoice) "已关闭字幕" else "字幕：${track.label}",
        )
    }

    // ------------------------------------------------------- 在线字幕检索

    /** 打开检索面板，默认用当前片名做关键词（去掉扩展名）。 */
    fun openSubtitleSearch() {
        val suggested = _state.value.title.let { searchTitleFromFileName(it) }
        _state.value = _state.value.copy(
            subtitleSheetVisible = false,
            subtitleSearchVisible = true,
            subtitleSearchQuery = _state.value.subtitleSearchQuery.ifBlank { suggested },
            subtitleSearchMessage = null,
        )
    }

    fun closeSubtitleSearch() {
        _state.value = _state.value.copy(subtitleSearchVisible = false, subtitleSearching = false)
    }

    fun updateSubtitleSearchQuery(query: String) {
        _state.value = _state.value.copy(subtitleSearchQuery = query)
    }

    /** 执行检索：并发查四源，单源失败已在仓储内吞掉。 */
    fun searchSubtitles() {
        val source = subtitleSource ?: run {
            _state.value = _state.value.copy(subtitleSearchMessage = "当前未接入字幕源")
            return
        }
        val query = _state.value.subtitleSearchQuery.trim()
        if (query.isEmpty()) {
            _state.value = _state.value.copy(subtitleSearchMessage = "请输入片名关键词")
            return
        }
        if (_state.value.subtitleSearching) return
        _state.value = _state.value.copy(
            subtitleSearching = true,
            subtitleResults = emptyList(),
            subtitleSearchMessage = null,
        )
        viewModelScope.launch {
            val result = runCatching { source.search(query) }
            val items = result.getOrDefault(emptyList())
            _state.value = _state.value.copy(
                subtitleSearching = false,
                subtitleResults = items,
                subtitleSearchMessage = when {
                    result.isFailure -> "检索失败：${result.exceptionOrNull()?.message ?: "网络错误"}"
                    items.isEmpty() -> "没找到匹配的字幕（可换个关键词，或到设置里填字幕源 API key）"
                    else -> "找到 ${items.size} 条字幕"
                },
            )
        }
    }

    /** 选中一条检索结果：下载 → 挂载到当前播放项 → 关闭面板。 */
    fun chooseSubtitleResult(result: SubtitleResult) {
        val source = subtitleSource ?: return
        val title = _state.value.title
        if (_state.value.subtitleSearching) return
        _state.value = _state.value.copy(subtitleSearching = true, subtitleSearchMessage = "正在下载字幕…")
        viewModelScope.launch {
            val obtained = runCatching { source.obtain(result, title) }
            val file = obtained.getOrNull()
            if (file == null) {
                _state.value = _state.value.copy(
                    subtitleSearching = false,
                    subtitleSearchMessage = "下载失败：${obtained.exceptionOrNull()?.message ?: "网络错误"}",
                )
                return@launch
            }
            val mime = subtitleMimeType(file.format) ?: run {
                _state.value = _state.value.copy(
                    subtitleSearching = false,
                    subtitleSearchMessage = "不支持的格式：${file.format}",
                )
                return@launch
            }
            val label = "${result.languageName} · ${result.fileName}"
            val mounted = gateway.attachExternalSubtitle(
                path = file.localPath,
                mimeType = mime,
                languageTag = file.language.takeIf { it.isNotBlank() && it != "unknown" },
                label = label,
            )
            _state.value = _state.value.copy(
                subtitleSearching = false,
                subtitleSearchVisible = false,
                subtitleTracks = withOffChoice(gateway.availableTracks(isText = true)),
                message = if (mounted) "已加载字幕：$label" else "字幕已下载，但挂载失败",
            )
        }
    }

    /**
     * 挂载用户从本地选择的字幕文件（SAF 选择后已复制到缓存目录）。
     * mpv 走 `sub-add`；ExoPlayer 走 MediaItem 的 SubtitleConfiguration。
     */
    fun chooseLocalSubtitle(path: String, displayName: String) {
        val ext = path.substringAfterLast('.', "srt").lowercase()
        val mime = when (ext) {
            "srt" -> "application/x-subrip"
            "ass", "ssa" -> "text/x-ssa"
            "vtt" -> "text/vtt"
            else -> "text/plain"
        }
        val mounted = gateway.attachExternalSubtitle(
            path = path,
            mimeType = mime,
            languageTag = null,
            label = displayName,
        )
        _state.value = _state.value.copy(
            subtitleSheetVisible = false,
            message = if (mounted) "已加载字幕：$displayName" else "字幕挂载失败",
        )
        if (mounted) {
            // mpv 的 sub-add 是异步命令，等 track-list 刷新后再更新底表
            viewModelScope.launch {
                kotlinx.coroutines.delay(400)
                _state.value = _state.value.copy(
                    subtitleTracks = withOffChoice(gateway.availableTracks(isText = true)),
                )
            }
        }
    }

    fun toggleRepeat() {
        gateway.toggleRepeat()
        _state.value = _state.value.copy(repeatMode = gateway.repeatMode)
    }

    // ------------------------------------------------------- 投屏（DLNA）

    /** 打开投屏面板并发起设备发现。 */
    fun openCastSheet() {
        _state.value = _state.value.copy(
            castSheetVisible = true,
            castMessage = null,
            castDevices = emptyList(),
        )
        discoverCastDevices()
    }

    fun closeCastSheet() {
        _state.value = _state.value.copy(castSheetVisible = false, castDiscovering = false)
    }

    fun discoverCastDevices() {
        val controller = castController ?: run {
            _state.value = _state.value.copy(castMessage = "当前未接入投屏")
            return
        }
        if (_state.value.castDiscovering) return
        _state.value = _state.value.copy(castDiscovering = true, castMessage = null)
        viewModelScope.launch {
            when (val r = controller.discover()) {
                is CastController.DiscoverResult.Success -> {
                    _state.value = _state.value.copy(
                        castDiscovering = false,
                        castDevices = r.devices,
                        castMessage = if (r.devices.isEmpty()) {
                            "没发现设备：请确认电视/盒子与手机在同一 Wi-Fi，且已开启 DLNA/投屏接收"
                        } else null,
                    )
                }
                is CastController.DiscoverResult.Failure -> {
                    _state.value = _state.value.copy(castDiscovering = false, castMessage = r.reason)
                }
            }
        }
    }

    /** 把当前媒体交给渲染端播放。 */
    fun castTo(device: com.replica.core.network.dlna.DlnaProtocol.DlnaDevice) {
        val controller = castController ?: return
        val item = _state.value.queue.current() ?: return
        // 远程来源直接用代理 URL；本地来源用 MediaStore content uri 的字符串形式。
        // 这里不调用 videoUriOf()（它依赖 MediaStore.EXTERNAL_CONTENT_URI，JVM 单测里是 null），
        // 只拼字符串，渲染端拿到的是同一条 uri。
        val mediaUrl = item.streamUrl ?: "content://media/external/video/media/${item.id}"
        if (_state.value.castDiscovering) return
        _state.value = _state.value.copy(castMessage = "正在连接 ${device.friendlyName}…")
        viewModelScope.launch {
            val ok = runCatching { controller.cast(device, mediaUrl, item.displayName) }
                .getOrDefault(false)
            _state.value = _state.value.copy(
                castActiveDevice = if (ok) device else _state.value.castActiveDevice,
                castMessage = if (ok) "已投屏到 ${device.friendlyName}" else "投屏失败，请检查设备是否支持 DLNA",
            )
        }
    }

    /** 停止投屏。 */
    fun stopCast() {
        val controller = castController ?: return
        val device = _state.value.castActiveDevice ?: return
        viewModelScope.launch {
            val ok = runCatching { controller.stop(device) }.getOrDefault(false)
            _state.value = _state.value.copy(
                // 停止成功后才清空当前设备；失败时保留，方便用户重试
                castActiveDevice = if (ok) null else _state.value.castActiveDevice,
                castMessage = if (ok) "已停止投屏" else "停止投屏失败",
            )
        }
    }

    fun toggleQueueSheet() {
        val now = !_state.value.queueSheetVisible
        _state.value = _state.value.copy(
            queueSheetVisible = now,
            audioSheetVisible = false,
            subtitleSheetVisible = false,
            settingsSheetVisible = false,
        )
    }

    // ------------------------------------------------------- 解码档位

    /** 点「硬件解码」按钮：自动 → 硬件优先 → 软件优先 → 自动。 */
    fun cycleDecoder() {
        val next = _state.value.decoderPreference.next()
        applyDecoder(next)
    }

    /** 直接设一个档位（供设置面板/测试）。 */
    fun applyDecoder(preference: DecoderPreference) {
        val ok = gateway.setDecoderPreference(preference)
        _state.value = _state.value.copy(
            decoderPreference = if (ok) preference else _state.value.decoderPreference,
            message = if (ok) "解码：${preference.label}" else "解码档位切换失败，已保持原档位",
        )
        if (ok) {
            viewModelScope.launch {
                runCatching {
                    playbackDao.putPreference(
                        PreferenceEntity(
                            key = PlayerHolder.KEY_DECODER,
                            stringValue = preference.key,
                        ),
                    )
                }.onFailure { AppLog.w(TAG, "保存解码档位失败", it) }
            }
        }
    }

    /** 未接入的能力统一给一句实话，而不是假装可用。 */
    fun showLaterMilestone(message: String) {
        _state.value = _state.value.copy(message = message)
    }

    fun consumeMessage() {
        _state.value = _state.value.copy(message = null)
    }

    /** 退出时落播放位置（效果级：重进同一文件从原处继续）。 */
    fun savePosition() {
        val s = _state.value
        val item = s.queue.current() ?: return
        val position = gateway.positionMs
        val duration = gateway.durationMs
        viewModelScope.launch {
            runCatching {
                playbackDao.upsertState(
                    PlaybackStateEntity(
                        sourceUri = item.path,
                        mediaTitle = item.displayName,
                        positionMs = position,
                        durationMs = duration,
                        updatedAt = System.currentTimeMillis(),
                    ),
                )
            }.onFailure { AppLog.w(TAG, "保存播放位置失败：${item.path}", it) }
        }
    }

    private suspend fun recordRecent(item: UiVideoFile) {
        runCatching {
            val existing = playbackDao.observeRecent(RECENT_LIMIT).first()
                .firstOrNull { it.sourceUri == item.path }
            playbackDao.upsertRecent(
                RecentPlayEntity(
                    id = existing?.id ?: 0,
                    sourceUri = item.path,
                    mediaTitle = item.displayName,
                    isNetwork = false,
                    lastPlayedAt = System.currentTimeMillis(),
                    playCount = (existing?.playCount ?: 0) + 1,
                ),
            )
        }.onFailure { AppLog.w(TAG, "最近播放入库失败", it) }
    }

    private fun publishBus() {
        val s = _state.value
        PlaybackBus.update { current ->
            current.copy(
                active = s.queue.items.isNotEmpty(),
                title = s.queue.current()?.displayName ?: "",
                index = s.queue.currentIndex,
                count = s.queue.size,
                isPlaying = s.isPlaying,
                positionMs = s.positionMs,
                durationMs = s.durationMs,
                isLocalVideo = true,
            )
        }
    }

    override fun onCleared() {
        PlaybackBus.update { it.copy(active = false) }
        super.onCleared()
    }

    private companion object {
        const val TAG = "PlayerViewModel"
        const val RECENT_LIMIT = 200
    }
}
