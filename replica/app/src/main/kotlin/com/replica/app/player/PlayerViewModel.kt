package com.replica.app.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.replica.core.common.AppDispatchers
import com.replica.core.data.local.dao.PlaybackDao
import com.replica.core.data.local.entity.PlaybackStateEntity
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

/**
 * 播放器状态与效果级行为（对齐原版 e003/e004 的控制条）：
 * 续播（记录并恢复 position）、最近播放入库、播放列表导航、倍速/循环/画面适配循环。
 */
class PlayerViewModel(
    private val gateway: PlaybackGateway,
    private val playbackDao: PlaybackDao,
    private val dispatchers: AppDispatchers,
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
        val audioSheetVisible: Boolean = false,
        val subtitleSheetVisible: Boolean = false,
        val settingsSheetVisible: Boolean = false,
        val audioTracks: List<TrackChoice> = emptyList(),
        val subtitleTracks: List<TrackChoice> = emptyList(),
        val message: String? = null,
    ) {
        val hasQueue: Boolean get() = queue.size > 0
        val isSingleFile: Boolean get() = queue.size <= 1
        val progress: Float
            get() = if (durationMs <= 0L) 0f else (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    }

    private val _state = MutableStateFlow(UiState())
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

    fun toggleRepeat() {
        gateway.toggleRepeat()
        _state.value = _state.value.copy(repeatMode = gateway.repeatMode)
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
