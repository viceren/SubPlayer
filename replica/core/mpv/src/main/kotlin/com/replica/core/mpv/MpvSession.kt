package com.replica.core.mpv

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Surface
import com.replica.core.common.AppLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * mpv 播放选项。默认值对齐 Findroid 的 Android 配置：
 * `vo=gpu` + `gpu-context=android`（GLES）+ `hwdec=mediacodec` + `ao=aaudio`。
 *
 * `config=no` 避免读取用户外部配置导致行为不可复现；`force-window=no` 配合
 * SurfaceView 外接 Surface（见 [MpvSession.start]）。
 */
data class MpvConfig(
    val vo: String = "gpu",
    val gpuContext: String = "android",
    val ao: String = "aaudio",
    val hwdec: String = "mediacodec",
    val hwdecCodecs: String = "h264,hevc,mpeg4,mpeg2video,vp8,vp9,av1",
    val extraOptions: Map<String, String> = emptyMap(),
) {
    fun toOptionMap(): Map<String, String> = linkedMapOf(
        "vo" to vo,
        "gpu-context" to gpuContext,
        "opengl-es" to "yes",
        "ao" to ao,
        "hwdec" to hwdec,
        "hwdec-codecs" to hwdecCodecs,
        "config" to "no",
        "force-window" to "no",
        "keep-open" to "no",
        "cache" to "yes",
        "demuxer-max-bytes" to "64MiB",
        "demuxer-max-back-bytes" to "16MiB",
        "sub-scale-with-window" to "yes",
        "sub-use-margins" to "no",
    ).apply { putAll(extraOptions) }
}

/** mpv 内核探测结果（不打开窗口/音频设备）。 */
data class MpvInfo(
    val nativeLoaded: Boolean,
    val mpvVersion: String? = null,
    val ffmpegVersion: String? = null,
    val error: String? = null,
)

/**
 * 探测 libmpv 是否可用及版本。内部会 create → init → 读属性 → destroy；
 * 不要在已有 [MpvSession] 播放时调用（同进程单核心）。
 */
object MpvProbe {
    suspend fun probe(context: Context): MpvInfo = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        if (!MPVLib.loadNative()) {
            return@withContext MpvInfo(false, error = "libmpv 原生库加载失败（设备 ABI 不匹配？）")
        }
        try {
            if (!MPVLib.create(context.applicationContext)) {
                return@withContext MpvInfo(true, error = "mpv 核心创建失败")
            }
            try {
                // 探测只读版本：禁用视频/音频输出，避免申请 GPU/音频设备
                MPVLib.setOptionString("vo", "null")
                MPVLib.setOptionString("ao", "null")
                MPVLib.setOptionString("config", "no")
                MPVLib.init()
                val mpv = runCatching { MPVLib.getPropertyString("mpv-version") }.getOrNull()
                val ffmpeg = runCatching { MPVLib.getPropertyString("ffmpeg-version") }.getOrNull()
                MpvInfo(true, mpv, ffmpeg)
            } finally {
                runCatching { MPVLib.destroy() }
            }
        } catch (t: Throwable) {
            AppLog.w("MpvProbe", "probe failed", t)
            MpvInfo(true, error = t.message ?: "探测失败")
        }
    }
}

/**
 * 一次原生 mpv 播放会话。
 *
 * 线程模型：`create/init/attachSurface/command` 全部在单独的工作线程顺序执行
 * （Findroid 经验：主线程调用 libmpv 在退出/断网时可能卡死 UI）；mpv 属性/事件
 * 在 mpv 事件线程回调，通过 [StateFlow] 的 [update] 安全发布给 Compose。
 *
 * 用法：
 * ```
 * val session = MpvSession(context)
 * // Surface 就绪后
 * session.start(holder.surface, path)
 * // 之后：session.togglePause() / session.seekTo(sec) / session.updateSurface(newSurface)
 * // Activity onDestroy: session.release()
 * ```
 */
class MpvSession(
    context: Context,
    private val config: MpvConfig = MpvConfig(),
) : AutoCloseable {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val worker: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "mpv-worker").apply { isDaemon = true }
    }
    private val started = AtomicBoolean(false)
    private val released = AtomicBoolean(false)

    data class State(
        val nativeLoaded: Boolean = false,
        val ready: Boolean = false,
        val loaded: Boolean = false,
        val paused: Boolean = false,
        val positionSec: Double = 0.0,
        val durationSec: Double = 0.0,
        val eof: Boolean = false,
        val mpvVersion: String? = null,
        val ffmpegVersion: String? = null,
        val videoCodec: String? = null,
        val width: Int = 0,
        val height: Int = 0,
        val error: String? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val eventListener = object : MPVLib.MPVEventListener {
        override fun onEvent(eventId: Int) {
            when (eventId) {
                MPVLib.EVENT_FILE_LOADED -> {
                    val duration = runCatching { MPVLib.getPropertyDouble("duration") }.getOrNull()
                    _state.update {
                        it.copy(
                            loaded = true,
                            paused = false,
                            eof = false,
                            durationSec = duration?.takeIf { d -> d > 0.0 } ?: it.durationSec,
                        )
                    }
                }
                MPVLib.EVENT_END_FILE -> {
                    _state.update { it.copy(loaded = false, paused = false, eof = true) }
                }
                else -> Unit
            }
        }

        override fun onProperty(name: String, value: Any?) {
            when (name) {
                "time-pos" -> (value as? Number)?.let { v ->
                    _state.update { it.copy(positionSec = v.toDouble().coerceAtLeast(0.0)) }
                }
                "duration" -> (value as? Number)?.let { v ->
                    _state.update { it.copy(durationSec = v.toDouble().coerceAtLeast(0.0)) }
                }
                "pause" -> (value as? Boolean)?.let { v -> _state.update { it.copy(paused = v) } }
                "eof-reached" -> (value as? Boolean)?.let { v -> _state.update { it.copy(eof = v) } }
                "video-codec" -> (value as? String)?.let { v -> _state.update { it.copy(videoCodec = v) } }
                "width" -> (value as? Number)?.let { v -> _state.update { it.copy(width = v.toInt()) } }
                "height" -> (value as? Number)?.let { v -> _state.update { it.copy(height = v.toInt()) } }
            }
        }
    }

    private val logListener = object : MPVLib.MPVLogListener {
        override fun onLog(prefix: String, level: Int, text: String) {
            if (level <= MPVLib.LOG_LEVEL_WARN) AppLog.w(TAG, "[$prefix] $text")
            else AppLog.d(TAG, "[$prefix] $text")
        }
    }

    /**
     * 启动播放：create → 选项 → init → 观察属性 → attachSurface → loadfile。
     * 幂等（重复调用忽略）。[surface] 为空时可以先启动，之后用 [updateSurface] 补挂。
     */
    fun start(surface: Surface?, path: String) {
        if (released.get() || !started.compareAndSet(false, true)) return
        worker.execute {
            if (released.get()) return@execute
            try {
                if (!MPVLib.loadNative()) {
                    fail("libmpv 原生库加载失败（设备 ABI 不匹配？）")
                    return@execute
                }
                _state.update { it.copy(nativeLoaded = true) }
                if (!MPVLib.create(appContext)) {
                    fail("mpv 核心创建失败")
                    return@execute
                }
                config.toOptionMap().forEach { (k, v) -> MPVLib.setOptionString(k, v) }
                MPVLib.init()
                MPVLib.addListener(eventListener)
                MPVLib.addLogListener(logListener)
                MPVLib.observeProperty("time-pos", MPVLib.FORMAT_DOUBLE)
                MPVLib.observeProperty("duration", MPVLib.FORMAT_DOUBLE)
                MPVLib.observeProperty("pause", MPVLib.FORMAT_FLAG)
                MPVLib.observeProperty("eof-reached", MPVLib.FORMAT_FLAG)
                MPVLib.observeProperty("video-codec", MPVLib.FORMAT_STRING)
                MPVLib.observeProperty("width", MPVLib.FORMAT_INT64)
                MPVLib.observeProperty("height", MPVLib.FORMAT_INT64)

                val mpvVersion = runCatching { MPVLib.getPropertyString("mpv-version") }.getOrNull()
                val ffmpegVersion = runCatching { MPVLib.getPropertyString("ffmpeg-version") }.getOrNull()
                if (surface != null) {
                    runCatching { MPVLib.attachSurface(surface) }
                        .onFailure { AppLog.w(TAG, "attachSurface failed", it) }
                }
                _state.update {
                    it.copy(
                        ready = true,
                        mpvVersion = mpvVersion,
                        ffmpegVersion = ffmpegVersion,
                    )
                }
                AppLog.i(TAG, "mpv ready: version=$mpvVersion ffmpeg=$ffmpegVersion path=$path")
                MPVLib.command(arrayOf("loadfile", path))
            } catch (t: Throwable) {
                AppLog.w(TAG, "mpv start failed", t)
                fail(t.message ?: "mpv 启动失败")
            }
        }
    }

    /** Surface 重建/销毁时更新（在 [start] 之后调用）。 */
    fun updateSurface(surface: Surface?) {
        if (!started.get() || released.get()) return
        worker.execute {
            runCatching {
                if (surface != null) MPVLib.attachSurface(surface) else MPVLib.detachSurface()
            }.onFailure { AppLog.w(TAG, "updateSurface failed", it) }
        }
    }

    /** 暂停/继续（mpv `cycle pause`）。 */
    fun togglePause() {
        if (!started.get() || released.get()) return
        worker.execute {
            runCatching { MPVLib.command(arrayOf("cycle", "pause")) }
                .onFailure { AppLog.w(TAG, "togglePause failed", it) }
        }
    }

    /** 绝对定位（秒）。 */
    fun seekTo(seconds: Double) {
        if (!started.get() || released.get()) return
        val target = seconds.coerceAtLeast(0.0)
        worker.execute {
            runCatching {
                MPVLib.command(arrayOf("seek", String.format(Locale.US, "%.3f", target), "absolute"))
            }.onFailure { AppLog.w(TAG, "seek failed", it) }
        }
    }

    fun setSpeed(rate: Double) {
        if (!started.get() || released.get()) return
        worker.execute {
            runCatching { MPVLib.setPropertyDouble("speed", rate.coerceIn(0.25, 4.0)) }
        }
    }

    fun stop() {
        if (!started.get() || released.get()) return
        worker.execute { runCatching { MPVLib.command(arrayOf("stop")) } }
    }

    /** 播放结束后重新加载同一文件。 */
    fun replay(path: String) {
        if (!started.get() || released.get()) return
        _state.update { it.copy(eof = false, positionSec = 0.0, paused = false) }
        worker.execute {
            runCatching { MPVLib.command(arrayOf("loadfile", path)) }
                .onFailure { AppLog.w(TAG, "replay failed", it) }
        }
    }

    private fun fail(message: String) {
        mainHandler.post { _state.update { it.copy(error = message) } }
    }

    /** 结束会话并释放 mpv 核心；可重复调用。 */
    override fun close() = release()

    fun release() {
        if (released.getAndSet(true)) return
        worker.execute {
            runCatching { if (MPVLib.created) MPVLib.detachSurface() }
            runCatching { MPVLib.removeListener(eventListener) }
            runCatching { MPVLib.removeLogListener(logListener) }
            runCatching { MPVLib.destroy() }
        }
        worker.shutdown()
    }

    private companion object {
        const val TAG = "MpvSession"
    }
}
