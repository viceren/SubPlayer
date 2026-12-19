package com.replica.app.player

import android.content.Context
import android.view.Surface
import com.replica.app.ui.UiVideoFile
import com.replica.core.common.AppLog
import com.replica.core.mpv.MpvConfig
import com.replica.core.mpv.MpvSession
import org.json.JSONArray

/**
 * 主播放器的 mpv 后端：把 [PlaybackGateway] 的命令翻译成 libmpv 调用。
 *
 * 与 [MediaControllerGateway]（Media3/ExoPlayer + MediaSession）并列，由
 * [PlaybackKernel] 选择。Surface 由 `PlayerHost` 的 `MpvPlayerSurface`（TextureView）
 * 通过 [onSurfaceAvailable]/[onSurfaceDestroyed] 交给这里；Surface 就绪前调用
 * [play] 会先记住待播项，就绪后自动起播。
 */
class MpvPlaybackGateway(
    private val context: Context,
    initialDecoder: DecoderPreference = DecoderPreference.AUTO,
) : PlaybackGateway {

    private var items: List<UiVideoFile> = emptyList()
    private var currentIndex: Int = 0
    private var surface: Surface? = null
    private var session: MpvSession? = null
    private var started = false
    private var playRequested = false
    private var released = false

    /** 还没起播时记下的续播位置（毫秒）。 */
    private var pendingStartMs: Long = 0L

    private var speedValue: Float = 1.0f
    private var repeatValue: Int = 0
    private var resizeValue: Int = 0
    private var zoomValue: Float = PlaybackGateway.MIN_ZOOM
    private var volumeValue: Float = 1.0f
    private var decoder: DecoderPreference = initialDecoder

    /** 上一次非空的 track-list：EOF/切轨瞬间 mpv 会给出 "[]"，此时回退到这里。 */
    private var lastTrackListJson: String = ""
    private var selectedAudioId: Int? = null
    private var selectedSubtitleId: Int? = null
    private var subtitleOff: Boolean = false

    fun attachItems(list: List<UiVideoFile>) {
        items = list
    }

    /** Surface 就绪前先记住起始下标，避免 mpv 抢先按第 0 项起播。 */
    fun setStartIndex(index: Int) {
        currentIndex = index.coerceIn(0, (items.size - 1).coerceAtLeast(0))
    }

    // ------------------------------------------------------- Surface 生命周期

    /** TextureView 的 Surface 就绪：创建 mpv 核心并起播。 */
    fun onSurfaceAvailable(s: Surface) {
        if (released) return
        surface = s
        val sess = session ?: MpvSession(
            context.applicationContext,
            MpvConfig(hwdec = hwdecFor(decoder)),
        ).also { session = it }
        if (!started) {
            if (!playRequested) return
            val item = items.getOrNull(currentIndex)
            if (item == null) {
                AppLog.w(TAG, "surface ready but no item to play")
                return
            }
            started = true
            sess.start(s, pathOf(item), pendingStartMs / 1000.0)
            pendingStartMs = 0L
            // 这些属性在 mpv init 之后、loadfile 之后排队执行也有效
            sess.setSpeed(speedValue.toDouble())
            sess.setVolume(volumeValue)
            sess.setResizeMode(resizeValue)
            applyRepeat(sess)
            sess.setHwdec(hwdecFor(decoder))
            AppLog.i(TAG, "mpv gateway started: ${item.displayName}")
        } else {
            sess.updateSurface(s)
        }
    }

    fun onSurfaceDestroyed() {
        surface = null
        session?.updateSurface(null)
    }

    /** 退到后台时暂停（避免 mpv 在后台继续出声）；已暂停/已结束时不做任何事。 */
    fun pauseIfPlaying() {
        if (isPlaying) session?.togglePause()
    }

    private fun pathOf(item: UiVideoFile): String =
        item.streamUrl?.takeIf { it.isNotBlank() } ?: item.path

    private fun startIfSurfaceReady() {
        val s = surface ?: return
        if (!started) onSurfaceAvailable(s)
    }

    // ------------------------------------------------------- PlaybackGateway

    override fun play(index: Int) {
        if (released) return
        currentIndex = index
        pendingStartMs = 0L
        playRequested = true
        lastTrackListJson = ""
        selectedAudioId = null
        selectedSubtitleId = null
        subtitleOff = false
        val item = items.getOrNull(index) ?: return
        if (!started) {
            startIfSurfaceReady()
            return
        }
        session?.load(pathOf(item))
    }

    override fun togglePlayPause() {
        val sess = session ?: return
        if (sess.state.value.eof) {
            // mpv 到达 EOF 后 cycle pause 不会重新起播；显式重载当前文件
            val item = items.getOrNull(currentIndex) ?: return
            sess.replay(pathOf(item))
            return
        }
        sess.togglePause()
    }

    override fun next() {
        val target = (currentIndex + 1).coerceAtMost((items.size - 1).coerceAtLeast(0))
        if (target != currentIndex) play(target)
    }

    override fun previous() {
        val target = (currentIndex - 1).coerceAtLeast(0)
        if (target != currentIndex) play(target)
    }

    override fun seekTo(positionMs: Long) {
        session?.seekTo(positionMs.coerceAtLeast(0L) / 1000.0)
    }

    override fun seekBy(deltaMs: Long) {
        session?.seekTo((positionMs + deltaMs).coerceAtLeast(0L) / 1000.0)
    }

    override fun cycleSpeed() {
        val steps = PlaybackGateway.SPEED_STEPS
        val current = if (speedValue in steps) speedValue else 1.0f
        val next = steps[(steps.indexOf(current) + 1) % steps.size]
        speedValue = next
        session?.setSpeed(next.toDouble())
    }

    override fun cycleResizeMode() {
        resizeValue = (resizeValue + 1) % 3
        session?.setResizeMode(resizeValue)
    }

    override fun toggleRepeat() {
        repeatValue = (repeatValue + 1) % 3
        session?.let { applyRepeat(it) }
    }

    private fun applyRepeat(sess: MpvSession) {
        when (repeatValue) {
            1 -> {
                sess.setLoopFile(true)
                sess.setLoopPlaylist(false)
            }
            2 -> {
                sess.setLoopFile(false)
                sess.setLoopPlaylist(true)
            }
            else -> {
                sess.setLoopFile(false)
                sess.setLoopPlaylist(false)
            }
        }
    }

    override val isPlaying: Boolean
        get() {
            val s = session?.state?.value ?: return false
            return s.ready && s.loaded && !s.paused && !s.eof
        }

    override val positionMs: Long
        get() = ((session?.state?.value?.positionSec ?: 0.0) * 1000.0).toLong()

    override val durationMs: Long
        get() = ((session?.state?.value?.durationSec ?: 0.0) * 1000.0).toLong()

    override val speed: Float get() = speedValue
    override val repeatMode: Int get() = repeatValue
    override val resizeMode: Int get() = resizeValue

    // ------------------------------------------------------- 手势

    override val zoomScale: Float get() = zoomValue

    override fun applyZoom(factor: Float): Float {
        zoomValue = (zoomValue * factor)
            .coerceIn(PlaybackGateway.MIN_ZOOM, PlaybackGateway.MAX_ZOOM)
        return zoomValue
    }

    override fun setZoom(scale: Float) {
        zoomValue = scale.coerceIn(PlaybackGateway.MIN_ZOOM, PlaybackGateway.MAX_ZOOM)
    }

    override fun resetZoom() = setZoom(PlaybackGateway.MIN_ZOOM)

    override fun setVolume(fraction: Float) {
        volumeValue = fraction.coerceIn(0f, 1f)
        session?.setVolume(volumeValue)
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
        get() {
            val v = session?.state?.value?.volume
            return if (v != null && v >= 0.0) (v / 100.0).toFloat().coerceIn(0f, 1f) else volumeValue
        }

    override val brightness: Float
        get() = (context as? android.app.Activity)?.window?.attributes?.screenBrightness
            ?.takeIf { it >= 0f } ?: 0.5f

    override fun restoreState(positionMs: Long) {
        if (positionMs <= 0L) return
        val sess = session
        if (sess == null || !started) {
            pendingStartMs = positionMs
            return
        }
        if (sess.state.value.loaded) sess.seekTo(positionMs / 1000.0)
        else sess.setPendingStart(positionMs / 1000.0)
    }

    // ------------------------------------------------------- 音轨 / 字幕轨

    override fun availableTracks(isText: Boolean): List<TrackChoice> {
        // 优先同步读：切音轨后观察事件可能先发来一个空的 "[]"，用状态缓存会丢字幕轨
        var json = session?.trackList().orEmpty()
        if (json.isBlank()) json = session?.state?.value?.trackListJson.orEmpty()
        if (json.isBlank() || json == "[]") json = lastTrackListJson
        if (json.isNotBlank() && json != "[]") lastTrackListJson = json
        AppLog.d(TAG, "availableTracks isText=$isText jsonLen=${json.length}")
        if (json.isBlank()) return emptyList()
        val arr = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        val wanted = if (isText) "sub" else "audio"
        val out = mutableListOf<TrackChoice>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optString("type") != wanted) continue
            val id = o.optInt("id", -1)
            if (id < 0) continue
            val lang = o.optString("lang").takeIf { it.isNotBlank() && it != "und" }
            val title = o.optString("title").takeIf { it.isNotBlank() }
            val codec = o.optString("codec").takeIf { it.isNotBlank() }
            val channels = o.optInt("demux-channel-count", 0)
            val base = formatTrackLabel(lang, channels, codec, isText)
            val label = if (title != null && title != base) "$title · $base" else base
            val jsonSelected = o.optBoolean("selected", false)
            val selected = if (isText) {
                if (subtitleOff) false else selectedSubtitleId?.let { it == id } ?: jsonSelected
            } else {
                selectedAudioId?.let { it == id } ?: jsonSelected
            }
            out += TrackChoice(
                groupIndex = i,
                trackIndex = id,
                label = label,
                selected = selected,
                isText = isText,
            )
        }
        return out
    }

    override fun selectTrack(choice: TrackChoice) {
        if (choice.isOffChoice) {
            subtitleOff = true
            selectedSubtitleId = null
            session?.setSubtitleTrack(null)
            return
        }
        if (choice.isText) {
            subtitleOff = false
            selectedSubtitleId = choice.trackIndex
            session?.setSubtitleTrack(choice.trackIndex)
        } else {
            selectedAudioId = choice.trackIndex
            session?.setAudioTrack(choice.trackIndex)
        }
    }

    override val decoderPreference: DecoderPreference get() = decoder

    override fun setDecoderPreference(preference: DecoderPreference): Boolean {
        decoder = preference
        session?.setHwdec(hwdecFor(preference))
        return true
    }

    override fun attachExternalSubtitle(
        path: String,
        mimeType: String,
        languageTag: String?,
        label: String,
    ): Boolean = session?.addSubtitle(path, label, languageTag) ?: false

    fun release() {
        if (released) return
        released = true
        started = false
        session?.release()
        session = null
        surface = null
    }

    private fun hwdecFor(preference: DecoderPreference): String = when (preference) {
        // 注意：auto / auto-safe 在模拟器上选了 mediacodec-copy，首播正常但重播后
        // 字幕仍显示、视频画面全黑（实测）；mediacodec 直通首播与重播都正常。
        // 与 Findroid 默认一致，自动档也用 mediacodec；软解档显式 hwdec=no。
        DecoderPreference.AUTO -> "mediacodec"
        DecoderPreference.HARDWARE -> "mediacodec"
        DecoderPreference.SOFTWARE -> "no"
    }

    private companion object {
        const val TAG = "MpvPlaybackGateway"
    }
}
