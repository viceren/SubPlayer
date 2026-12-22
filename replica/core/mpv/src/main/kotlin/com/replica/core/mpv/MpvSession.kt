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
import java.io.File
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

    /** 文件加载完成后要跳转到的位置（秒）；由 [start]/[load] 或 [setPendingStart] 设置。 */
    @Volatile
    private var pendingStartSec: Double = 0.0

    /** 播放自然结束时回调（在 mpv 事件线程；用于循环/自动下一项）。 */
    @Volatile
    var onEndFile: (() -> Unit)? = null

    data class State(
        val nativeLoaded: Boolean = false,
        val ready: Boolean = false,
        val loaded: Boolean = false,
        val paused: Boolean = false,
        val positionSec: Double = 0.0,
        val durationSec: Double = 0.0,
        val speed: Double = 1.0,
        val volume: Double = 100.0,
        val eof: Boolean = false,
        val mpvVersion: String? = null,
        val ffmpegVersion: String? = null,
        val videoCodec: String? = null,
        val width: Int = 0,
        val height: Int = 0,
        /** mpv `track-list` 属性的原始 JSON（音轨/字幕轨列表）。 */
        val trackListJson: String = "",
        val error: String? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val eventListener = object : MPVLib.MPVEventListener {
        override fun onEvent(eventId: Int) {
            when (eventId) {
                MPVLib.EVENT_FILE_LOADED -> {
                    val duration = runCatching { MPVLib.getPropertyDouble("duration") }.getOrNull()
                    val seekTo = pendingStartSec
                    pendingStartSec = 0.0
                    _state.update {
                        it.copy(
                            loaded = true,
                            paused = false,
                            eof = false,
                            positionSec = if (seekTo > 0.0) seekTo else it.positionSec,
                            durationSec = duration?.takeIf { d -> d > 0.0 } ?: it.durationSec,
                        )
                    }
                    if (seekTo > 0.5) {
                        // mpv 的 loadfile 没有 start 选项，等文件加载完成后定位
                        worker.execute {
                            runCatching {
                                MPVLib.command(
                                    arrayOf("seek", String.format(Locale.US, "%.3f", seekTo), "absolute"),
                                )
                            }.onFailure { AppLog.w(TAG, "pending seek failed", it) }
                        }
                    }
                }
                MPVLib.EVENT_END_FILE -> {
                    _state.update { it.copy(loaded = false, paused = false, eof = true) }
                    runCatching { onEndFile?.invoke() }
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
                "speed" -> (value as? Number)?.let { v -> _state.update { it.copy(speed = v.toDouble()) } }
                "volume" -> (value as? Number)?.let { v -> _state.update { it.copy(volume = v.toDouble()) } }
                "track-list" -> (value as? String)?.let { v -> _state.update { it.copy(trackListJson = v) } }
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
    fun start(surface: Surface?, path: String, startAtSec: Double = 0.0) {
        if (released.get() || !started.compareAndSet(false, true)) return
        pendingStartSec = startAtSec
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
                // 效果链的 mpv 原生选项（如 HDR tone-mapping）：在自定义选项之前注入，
                // 这样开发者选项的自定义选项仍能覆盖预设。
                val chainStore = ShaderChainStore(appContext)
                runCatching {
                    val opts = chainStore.mpvOptions()
                    if (opts.isNotEmpty()) {
                        opts.forEach { (k, v) -> MPVLib.setOptionString(k, v) }
                        AppLog.i(TAG, "apply effect chain options: ${opts.keys}")
                    }
                }.onFailure { AppLog.w(TAG, "apply effect chain options failed", it) }
                // 开发者选项里的自定义 mpv 选项：在默认配置之后注入，可覆盖默认值
                runCatching {
                    val custom = DeveloperOptions(appContext).customMpvOptions()
                    if (custom.isNotEmpty()) AppLog.i(TAG, "apply ${custom.size} custom mpv option(s): ${custom.keys}")
                custom.forEach { (k, v) -> MPVLib.setOptionString(k, v) }
                }.onFailure { AppLog.w(TAG, "apply custom mpv options failed", it) }
                // 效果链（Anime4K shader）：把随包内置 shader 复制到私有目录后注入真实路径。
                runCatching {
                    val shaders = chainStore.mpvGlslShaders()
                    if (shaders != null) {
                        MPVLib.setOptionString("glsl-shaders", shaders)
                        AppLog.i(TAG, "apply glsl-shaders: ${shaders.take(120)}…")
                    }
                }.onFailure { AppLog.w(TAG, "apply glsl-shaders failed", it) }
                // 这个 libmpv 构建的 libass 没有 fontconfig provider（设置 fontconfig 会报
                // "can't find selected font provider"），字幕轨能切换但不出字。改用随包
                // 内置的 Noto Sans SC：sub-font-provider=none + sub-fonts-dir + sub-font。
                val fontsDir = prepareSubtitleFonts()
                if (fontsDir != null) {
                    MPVLib.setOptionString("sub-font-provider", "none")
                    MPVLib.setOptionString("sub-fonts-dir", fontsDir.absolutePath)
                    MPVLib.setOptionString("sub-font", "Noto Sans SC")
                }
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
                MPVLib.observeProperty("speed", MPVLib.FORMAT_DOUBLE)
                MPVLib.observeProperty("volume", MPVLib.FORMAT_DOUBLE)
                MPVLib.observeProperty("track-list", MPVLib.FORMAT_STRING)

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
                loadEnabledLuaScripts()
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
        _state.update { it.copy(speed = rate.coerceIn(0.25, 4.0)) }
        worker.execute {
            runCatching { MPVLib.setPropertyDouble("speed", rate.coerceIn(0.25, 4.0)) }
        }
    }

    /** 换一个文件（同一 mpv 核心，不重建 Surface）。 */
    fun load(path: String, startAtSec: Double = 0.0) {
        if (!started.get() || released.get()) return
        pendingStartSec = startAtSec
        _state.update {
            it.copy(
                loaded = false,
                eof = false,
                paused = false,
                positionSec = startAtSec.coerceAtLeast(0.0),
                durationSec = 0.0,
                videoCodec = null,
                width = 0,
                height = 0,
                trackListJson = "",
            )
        }
        worker.execute {
            runCatching { MPVLib.command(arrayOf("loadfile", path)) }
                .onFailure { AppLog.w(TAG, "load failed: $path", it) }
        }
    }

    /** 提前登记“加载完成后跳到该秒数”（后续 [load] 也可用 startAtSec）。 */
    fun setPendingStart(seconds: Double) {
        pendingStartSec = seconds.coerceAtLeast(0.0)
    }

    fun setVolume(fraction: Float) {
        if (!started.get() || released.get()) return
        val v = fraction.coerceIn(0f, 1f) * 100.0
        _state.update { it.copy(volume = v) }
        worker.execute { runCatching { MPVLib.setPropertyDouble("volume", v) } }
    }

    /** 运行时切换硬件解码：`auto-safe` / `mediacodec` / `no`。 */
    fun setHwdec(value: String) {
        if (!started.get() || released.get()) return
        worker.execute {
            runCatching {
                MPVLib.setPropertyString("hwdec", value)
                AppLog.i(TAG, "hwdec -> $value (now ${MPVLib.getPropertyString("hwdec")})")
            }.onFailure { AppLog.w(TAG, "setHwdec failed: $value", it) }
        }
    }

    /** 单文件循环（repeat one）。 */
    fun setLoopFile(loop: Boolean) {
        if (!started.get() || released.get()) return
        worker.execute {
            runCatching { MPVLib.setPropertyString("loop-file", if (loop) "inf" else "no") }
                .onFailure { AppLog.w(TAG, "setLoopFile failed", it) }
        }
    }

    /** 列表循环（repeat all）；当前只有一个播放项时等价于单文件循环。 */
    fun setLoopPlaylist(loop: Boolean) {
        if (!started.get() || released.get()) return
        worker.execute {
            runCatching { MPVLib.setPropertyString("loop-playlist", if (loop) "inf" else "no") }
                .onFailure { AppLog.w(TAG, "setLoopPlaylist failed", it) }
        }
    }

    /**
     * 画面适配：0=适应（保持比例留黑边）、1=填充（拉伸铺满）、2=裁切（保持比例裁边）。
     * 与 ExoPlayer 的 RESIZE_MODE_FIT/FILL/ZOOM 语义对齐。
     */
    fun setResizeMode(mode: Int) {
        if (!started.get() || released.get()) return
        worker.execute {
            runCatching {
                when (mode) {
                    1 -> {
                        MPVLib.setPropertyString("keepaspect", "no")
                        MPVLib.setPropertyDouble("panscan", 0.0)
                    }
                    2 -> {
                        MPVLib.setPropertyString("keepaspect", "yes")
                        MPVLib.setPropertyDouble("panscan", 1.0)
                    }
                    else -> {
                        MPVLib.setPropertyString("keepaspect", "yes")
                        MPVLib.setPropertyDouble("panscan", 0.0)
                    }
                }
            }.onFailure { AppLog.w(TAG, "setResizeMode failed", it) }
        }
    }

    /** 选音轨（mpv track id）；传 null 关闭。 */
    fun setAudioTrack(id: Int?) {
        if (!started.get() || released.get()) return
        worker.execute {
            runCatching { MPVLib.setPropertyString("aid", id?.toString() ?: "no") }
                .onFailure { AppLog.w(TAG, "setAudioTrack failed", it) }
        }
    }

    /** 选字幕轨（mpv track id）；传 null 关闭字幕。 */
    fun setSubtitleTrack(id: Int?) {
        if (!started.get() || released.get()) return
        worker.execute {
            runCatching { MPVLib.setPropertyString("sid", id?.toString() ?: "no") }
                .onFailure { AppLog.w(TAG, "setSubtitleTrack failed", it) }
        }
    }

    /** 同步读取当前 `track-list`（观察事件没到时作为回退）。 */
    fun trackList(): String =
        runCatching { MPVLib.getPropertyString("track-list") }.getOrNull().orEmpty()

    /** 挂载外部字幕并选中（`sub-add` 的 flags=select）。 */
    fun addSubtitle(path: String, title: String, language: String?): Boolean {
        if (!started.get() || released.get()) return false
        worker.execute {
            runCatching {
                MPVLib.command(
                    arrayOf(
                        "sub-add",
                        path,
                        "select",
                        title,
                        language?.takeIf { it.isNotBlank() } ?: "und",
                    ),
                )
            }.onFailure { AppLog.w(TAG, "addSubtitle failed: $path", it) }
        }
        return true
    }

    fun stop() {
        if (!started.get() || released.get()) return
        worker.execute { runCatching { MPVLib.command(arrayOf("stop")) } }
    }

    /** 播放结束后重新加载同一文件。 */
    fun replay(path: String) {
        if (!started.get() || released.get()) return
        pendingStartSec = 0.0
        _state.update { it.copy(eof = false, positionSec = 0.0, paused = false) }
        worker.execute {
            runCatching { MPVLib.command(arrayOf("loadfile", path)) }
                .onFailure { AppLog.w(TAG, "replay failed", it) }
        }
    }

    private fun fail(message: String) {
        mainHandler.post { _state.update { it.copy(error = message) } }
    }

    /**
     * 加载用户在「Lua 脚本」页启用的脚本（SPEC 屏幕清单）：mpv 命令 `load-script <file>`。
     * 脚本在 mpv 进程内执行；单个脚本加载失败不影响播放，只记日志。
     * 仅在 mpv 启动时加载一次，所以运行中启用/禁用需下次播放生效。
     */
    private fun loadEnabledLuaScripts() {
        runCatching {
            val scripts = LuaScriptStore(appContext).enabledScripts()
            scripts.forEach { file ->
                val ok = runCatching { MPVLib.command(arrayOf("load-script", file.absolutePath)) }.isSuccess
                AppLog.i(TAG, "load-script ${file.name} ok=$ok")
            }
            if (scripts.isNotEmpty()) AppLog.i(TAG, "loaded ${scripts.size} lua script(s)")
        }.onFailure { AppLog.w(TAG, "load lua scripts failed", it) }
    }

    /**
     * 把 assets/fonts 里的字幕字体复制到 filesDir（mpv 只能从文件系统路径加载字体）。
     * 返回字体目录；失败返回 null（此时字幕轨仍可切换，但可能不显示文字）。
     */
    private fun prepareSubtitleFonts(): File? = runCatching {
        val dir = File(appContext.filesDir, "mpv/fonts").apply { mkdirs() }
        val assetName = "fonts/NotoSansSC-Regular.otf"
        val target = File(dir, "NotoSansSC-Regular.otf")
        val expectedSize = runCatching { appContext.assets.openFd(assetName).use { it.length } }
            .getOrDefault(-1L)
        if (!target.exists() || (expectedSize > 0 && target.length() != expectedSize)) {
            appContext.assets.open(assetName).use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            }
        }
        AppLog.i(TAG, "subtitle font ready: ${target.absolutePath} (${target.length()} bytes)")
        dir
    }.getOrElse {
        AppLog.w(TAG, "prepare subtitle font failed", it)
        null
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
