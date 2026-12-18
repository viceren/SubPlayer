package com.replica.app.player

import android.content.ComponentName
import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.replica.app.ui.UiVideoFile
import com.replica.app.ui.videoUriOf
import com.replica.core.common.AppLog

/**
 * 真实的播放命令出口：连到 [com.replica.app.player.MediaPlaybackService] 的 MediaSession，
 * 由服务内的 ExoPlayer 实际解码渲染。UI/ViewModel 只面向 [PlaybackGateway]。
 */
class MediaControllerGateway(
    private val context: Context,
) : PlaybackGateway {

    @Volatile
    var controller: MediaController? = null
        private set

    /** Compose 可观察的控制器状态：连上/断开都会触发 UI 重组（解决画面区停在“正在连接”）。 */
    val controllerState = mutableStateOf<MediaController?>(null)

    private var connectionCallback: (() -> Unit)? = null

    /** 播放列表：index → uri，供 play(index) 与单文件重复判断使用。 */
    private var items: List<UiVideoFile> = emptyList()

    fun connect(onReady: () -> Unit) {
        val token = SessionToken(
            context,
            ComponentName(context, com.replica.app.player.MediaPlaybackService::class.java),
        )
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener({
            controller = runCatching { future.get() }.getOrNull()
            if (controller != null) {
                AppLog.i(TAG, "media controller connected")
                controllerState.value = controller
                connectionCallback?.invoke()
                onReady()
            } else {
                AppLog.w(TAG, "media controller unavailable")
                controllerState.value = null
            }
        }, mainExecutor)
    }

    fun release() {
        controllerState.value = null
        controller?.release()
        controller = null
    }

    fun setConnectionCallback(callback: () -> Unit) {
        connectionCallback = callback
    }

    fun attachItems(list: List<UiVideoFile>) {
        items = list
    }

    override fun play(index: Int) {
        val player = controller ?: return
        val item = items.getOrNull(index) ?: return
        val uri = item.streamUrl?.let { android.net.Uri.parse(it) } ?: videoUriOf(item.id)
        player.setMediaItem(MediaItem.fromUri(uri))
        player.prepare()
        player.playWhenReady = true
    }

    override fun togglePlayPause() {
        val player = controller ?: return
        if (player.isPlaying) player.pause() else player.play()
    }

    override fun next() {
        controller?.seekToNextMediaItem()
    }

    override fun previous() {
        controller?.seekToPreviousMediaItem()
    }

    override fun seekTo(positionMs: Long) {
        controller?.seekTo(positionMs)
    }

    override fun seekBy(deltaMs: Long) {
        controller?.let {
            it.seekTo((it.currentPosition + deltaMs).coerceIn(0, it.duration.coerceAtLeast(0)))
        }
    }

    override fun cycleSpeed() {
        val player = controller ?: return
        val current = if (player.playbackParameters.speed in PlaybackGateway.SPEED_STEPS) {
            player.playbackParameters.speed
        } else {
            1.0f
        }
        val next = PlaybackGateway.SPEED_STEPS[
            (PlaybackGateway.SPEED_STEPS.indexOf(current) + 1) % PlaybackGateway.SPEED_STEPS.size,
        ]
        player.playbackParameters = player.playbackParameters.withSpeed(next)
    }

    override fun cycleResizeMode() {
        resizeMode = (resizeMode + 1) % RESIZE_STEPS
    }

    override fun toggleRepeat() {
        val player = controller ?: return
        player.repeatMode = when (player.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ONE
            Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_ALL
            else -> Player.REPEAT_MODE_OFF
        }
    }

    override val isPlaying: Boolean
        get() = controller?.isPlaying ?: false

    override val positionMs: Long
        get() = controller?.currentPosition ?: 0L

    override val durationMs: Long
        get() = controller?.duration?.takeIf { it > 0 } ?: 0L

    override val speed: Float
        get() = controller?.playbackParameters?.speed ?: 1.0f

    override val repeatMode: Int
        get() = controller?.repeatMode ?: Player.REPEAT_MODE_OFF

    /** 画面适配：0=fit 1=fill 2=crop，PlayerView 读取后映射到 RESIZE_MODE_*。 */
    override var resizeMode: Int = 0
        private set

    // ------------------------------------------------------- 手势

    override val zoomScale: Float
        get() = zoom

    private var zoom: Float = PlaybackGateway.MIN_ZOOM

    override fun applyZoom(factor: Float): Float {
        zoom = (zoom * factor)
            .coerceIn(PlaybackGateway.MIN_ZOOM, PlaybackGateway.MAX_ZOOM)
        return zoom
    }

    override fun setZoom(scale: Float) {
        zoom = scale.coerceIn(PlaybackGateway.MIN_ZOOM, PlaybackGateway.MAX_ZOOM)
    }

    override fun resetZoom() = setZoom(PlaybackGateway.MIN_ZOOM)

    override fun setVolume(fraction: Float) {
        val player = controller ?: return
        player.volume = fraction.coerceIn(0f, 1f)
    }

    override fun setBrightness(fraction: Float): Boolean {
        val activity = context as? android.app.Activity ?: return false
        return runCatching {
            val layout = activity.window.attributes
            layout.screenBrightness = fraction.coerceIn(0.01f, 1f)
            activity.window.attributes = layout
            true
        }.getOrDefault(false)
    }

    override val volume: Float
        get() = controller?.volume ?: 1f

    override val brightness: Float
        get() = (context as? android.app.Activity)?.window?.attributes?.screenBrightness
            ?.takeIf { it >= 0f } ?: 0.5f

    override fun restoreState(positionMs: Long) {
        controller?.seekTo(positionMs)
    }

    // ------------------------------------------------------- 音轨 / 字幕轨

    override fun availableTracks(isText: Boolean): List<TrackChoice> {
        val player = controller ?: return emptyList()
        val wanted = if (isText) C.TRACK_TYPE_TEXT else C.TRACK_TYPE_AUDIO
        val out = mutableListOf<TrackChoice>()
        player.currentTracks.groups.forEachIndexed { groupIndex, group ->
            if (group.type != wanted || !group.isSupported) return@forEachIndexed
            for (i in 0 until group.length) {
                if (!group.isTrackSupported(i)) continue
                val format = group.getTrackFormat(i)
                out += TrackChoice(
                    groupIndex = groupIndex,
                    trackIndex = i,
                    label = formatTrackLabel(
                        languageTag = format.language,
                        channelCount = if (isText) 0 else format.channelCount,
                        codec = format.codecs ?: format.sampleMimeType,
                        isText = isText,
                    ),
                    selected = group.isTrackSelected(i),
                    isText = isText,
                )
            }
        }
        return out
    }

    override fun selectTrack(choice: TrackChoice) {
        val player = controller ?: return
        val wanted = if (choice.isText) C.TRACK_TYPE_TEXT else C.TRACK_TYPE_AUDIO
        val builder = player.trackSelectionParameters.buildUpon()
        // “关闭字幕”：直接禁用该类型的轨道，不再走 override
        if (choice.isOffChoice && choice.isText) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            player.trackSelectionParameters = builder.build()
            return
        }
        val group = player.currentTracks.groups.getOrNull(choice.groupIndex)
        if (group == null || group.type != wanted || !group.isSupported) return
        builder.setTrackTypeDisabled(wanted, false)
        builder.setOverrideForType(
            TrackSelectionOverride(group.mediaTrackGroup, listOf(choice.trackIndex)),
        )
        player.trackSelectionParameters = builder.build()
    }

    /**
     * 挂载外部字幕：取当前 MediaItem，追加 [MediaItem.SubtitleConfiguration]，用
     * replaceMediaItem 原地替换（Media3 会保留播放位置），替换后重新准备并把字幕
     * 语言设为首选，让新挂的字幕立即显示。
     */
    override fun attachExternalSubtitle(
        path: String,
        mimeType: String,
        languageTag: String?,
        label: String,
    ): Boolean {
        val player = controller ?: return false
        val index = player.currentMediaItemIndex
        val current = player.currentMediaItem ?: return false
        return runCatching {
            val subtitle = MediaItem.SubtitleConfiguration.Builder(android.net.Uri.fromFile(java.io.File(path)))
                .setMimeType(mimeType)
                .setLanguage(languageTag)
                .setLabel(label)
                .build()
            val existing = current.localConfiguration?.subtitleConfigurations.orEmpty()
            // 同路径重复挂载时去重
            val merged = existing.filterNot { it.uri == subtitle.uri } + subtitle
            val replaced = current.buildUpon()
                .setSubtitleConfigurations(merged)
                .build()
            player.replaceMediaItem(index, replaced)
            player.prepare()
            // 立即选中刚挂上的字幕轨
            if (!languageTag.isNullOrBlank()) {
                val params = player.trackSelectionParameters.buildUpon()
                    .setPreferredTextLanguage(languageTag)
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    .build()
                player.trackSelectionParameters = params
            }
            true
        }.onFailure { AppLog.w(TAG, "挂载外部字幕失败：$path", it) }.getOrDefault(false)
    }

    // ------------------------------------------------------- 解码档位

    /**
     * 从 PlayerHolder 读当前生效档位（Service 已从持久化恢复并建好播放器），
     * 否则重启后 UI 永远显示「自动」，与真正在用的档位不符（模拟器实测）。
     */
    override val decoderPreference: DecoderPreference
        get() = PlayerHolder.decoderPreference

    /**
     * 切解码档位：通过自定义会话命令让服务重建 ExoPlayer（Media3 没有运行时
     * 指定的 API），服务换好播放器后把新的 player 挂回 session，已连接的控制器继续可用。
     */
    override fun setDecoderPreference(preference: DecoderPreference): Boolean {
        val c = controller ?: return false
        val args = android.os.Bundle().apply {
            putString(PlayerCommands.ARG_DECODER_KEY, preference.key)
        }
        // 记录档位（服务确认后也可以从 PlayerHolder 读）
        val future = c.sendCustomCommand(PlayerCommands.DECODER_COMMAND, args)
        return runCatching {
            val result = future.get(4, java.util.concurrent.TimeUnit.SECONDS)
            val ok = result.resultCode == androidx.media3.session.SessionResult.RESULT_SUCCESS &&
                result.extras?.getBoolean(PlayerCommands.ARG_SWAPPED) == true
            // 档位真相在 PlayerHolder（服务端 switchDecoder 已更新），这里不用再写
            AppLog.i(TAG, "setDecoder ${preference.key} ok=$ok")
            ok
        }.onFailure { AppLog.w(TAG, "setDecoder failed", it) }.getOrDefault(false)
    }

    private val mainExecutor by lazy { androidx.core.content.ContextCompat.getMainExecutor(context) }

    companion object {
        private const val TAG = "MediaControllerGateway"
        const val RESIZE_STEPS = 3
    }
}
