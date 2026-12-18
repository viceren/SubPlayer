package com.replica.app.player

import com.replica.app.ui.UiVideoFile

/**
 * 播放命令出口。ViewModel 只面向这个接口，测试里用假实现即可覆盖全部交互逻辑；
 * 真实实现是 Activity 侧的 [MediaControllerGateway]（连接 MediaPlaybackService 的 MediaSession）。
 */
interface PlaybackGateway {
    /** 载入并播放播放列表里的第 [index] 项（0 基）。 */
    fun play(index: Int)

    fun togglePlayPause()
    fun next()
    fun previous()
    fun seekTo(positionMs: Long)
    fun seekBy(deltaMs: Long)

    /** 倍速循环：0.5 → 0.75 → 1.0 → 1.25 → 1.5 → 2.0 → 回到 0.5。 */
    fun cycleSpeed()

    /** 画面适配：fit → fill → crop → 回到 fit。 */
    fun cycleResizeMode()

    fun toggleRepeat()

    val isPlaying: Boolean
    val positionMs: Long
    val durationMs: Long

    /** 当前倍速（用于 UI 回显）。 */
    val speed: Float

    /** 当前循环模式（REPEAT_MODE_OFF / ONE / ALL）。 */
    val repeatMode: Int

    /** 当前画面适配模式，对应 ExoPlayer 的 resizeMode。 */
    val resizeMode: Int

    /** 恢复进度：命中已记录的播放位置就 seek 过去，没有就从 0 开始。 */
    fun restoreState(positionMs: Long)

    // ------------------------------------------------------- 音轨 / 字幕轨

    /** 当前文件的音轨（文本轨 [isText] 为 true 时取字幕轨）。 */
    fun availableTracks(isText: Boolean): List<TrackChoice>

    /** 切换音轨或字幕轨。 */
    fun selectTrack(choice: TrackChoice)

    companion object {
        const val SEEK_STEP_MS = 10_000L
        val SPEED_STEPS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
    }
}

/** 跨界面共享的“正在播放”状态（主界面底部迷你条用；同进程内存态）。 */
object PlaybackBus {
    data class NowPlaying(
        val active: Boolean = false,
        val title: String = "",
        val index: Int = 0,
        val count: Int = 0,
        val isPlaying: Boolean = false,
        val positionMs: Long = 0,
        val durationMs: Long = 0,
        val isLocalVideo: Boolean = true,
    )

    @Volatile
    var current: NowPlaying = NowPlaying()
        private set

    fun update(transform: (NowPlaying) -> NowPlaying) {
        current = transform(current)
    }
}

/** 播放列表：进入播放器时的入参，UI 与网关都从这里取当前项。 */
data class PlaybackQueue(
    val items: List<UiVideoFile>,
    val startIndex: Int = 0,
) {
    val size: Int get() = items.size
    val currentIndex: Int get() = startIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))

    fun current(): UiVideoFile? = items.getOrNull(currentIndex)
}
