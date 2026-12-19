package com.replica.core.mpv

import android.content.Context
import android.view.Surface
import com.replica.core.common.AppLog
import java.util.concurrent.CopyOnWriteArrayList

/**
 * mpv 内核门面（复刻文档 6.1）。
 *
 * 底层是 Maven Central 的 libmpv-android（`dev.jdtech.mpv:libmpv:0.5.1`）：
 * 真实 `libmpv.so` + FFmpeg 七库 + `libplayer.so` JNI 桥，覆盖四种 ABI。
 *
 * 历史说明：旧版本这里用 32 个 `external` 声明和一个不链接 libmpv 的 `mpv_jni.c`
 * 空壳（`loadNative()` 永远失败）。现在改为委托给真实绑定：
 * - [loadNative]：触发 native 库加载（验证 `libmpv.so`/`libplayer.so` 可加载）；
 * - [create]/[init]/[destroy]：mpv 核心生命周期；
 * - [setOptionString]/[command]/[getProperty*]/[setProperty*]/[observeProperty]：控制播放；
 * - [addListener]/[addLogListener]：事件与属性回调（发生在 mpv 事件线程，禁止直接操作 UI）。
 *
 * 许可证：libmpv/FFmpeg 原生部分为 GPL/LGPL（以实际打包为准），分发时必须按
 * REPLICA-SPEC.md 第 19 节提供源码获取方式与许可证文本。
 */
object MPVLib {
    private const val TAG = "MPVLib"

    /** native 库是否已成功加载（[loadNative] 成功后为 true）。 */
    @Volatile
    var available: Boolean = false
        private set

    /** 当前是否已 `create` 了 mpv 核心（尚未 `destroy`）。 */
    @Volatile
    var created: Boolean = false
        private set

    private val listeners = CopyOnWriteArrayList<MPVEventListener>()
    private val logListeners = CopyOnWriteArrayList<MPVLogListener>()

    private val bridgeObserver = object : dev.jdtech.mpv.MPVLib.EventObserver {
        override fun event(eventId: Int) {
            listeners.forEach { it.onEvent(eventId) }
        }

        override fun eventProperty(name: String) {
            listeners.forEach { it.onProperty(name, null) }
        }

        override fun eventProperty(name: String, value: Long) {
            listeners.forEach { it.onProperty(name, value) }
        }

        override fun eventProperty(name: String, value: Double) {
            listeners.forEach { it.onProperty(name, value) }
        }

        override fun eventProperty(name: String, value: Boolean) {
            listeners.forEach { it.onProperty(name, value) }
        }

        override fun eventProperty(name: String, value: String) {
            listeners.forEach { it.onProperty(name, value) }
        }
    }

    private val bridgeLog = object : dev.jdtech.mpv.MPVLib.LogObserver {
        override fun logMessage(prefix: String, level: Int, text: String) {
            logListeners.forEach { it.onLog(prefix, level, text) }
            if (level <= LOG_LEVEL_WARN) AppLog.w(TAG, "[$prefix] $text")
            else AppLog.d(TAG, "[$prefix] $text")
        }
    }

    /**
     * 尝试加载真实 native 库。失败只记录日志、不抛异常（例如设备 ABI 不在打包范围内）。
     * 触发 `dev.jdtech.mpv.MPVLib` 静态初始化（`System.loadLibrary("mpv")` + `"player"`）。
     */
    @Synchronized
    fun loadNative(): Boolean {
        if (available) return true
        return runCatching {
            Class.forName("dev.jdtech.mpv.MPVLib", true, MPVLib::class.java.classLoader)
            available = true
            AppLog.i(TAG, "libmpv native loaded")
            true
        }.getOrElse { t ->
            AppLog.w(TAG, "libmpv native unavailable", t)
            false
        }
    }

    /** 创建 mpv 核心（每进程同一时刻只能有一个；重复调用幂等）。 */
    @Synchronized
    fun create(context: Context): Boolean {
        if (!loadNative()) return false
        if (created) return true
        return runCatching {
            dev.jdtech.mpv.MPVLib.create(context.applicationContext)
            created = true
            AppLog.i(TAG, "mpv core created")
            true
        }.getOrElse { t ->
            AppLog.w(TAG, "mpv create failed", t)
            false
        }
    }

    fun init() {
        dev.jdtech.mpv.MPVLib.init()
        dev.jdtech.mpv.MPVLib.addObserver(bridgeObserver)
        dev.jdtech.mpv.MPVLib.addLogObserver(bridgeLog)
    }

    @Synchronized
    fun destroy() {
        if (!created) return
        runCatching { dev.jdtech.mpv.MPVLib.removeObserver(bridgeObserver) }
        runCatching { dev.jdtech.mpv.MPVLib.removeLogObserver(bridgeLog) }
        runCatching { dev.jdtech.mpv.MPVLib.destroy() }
        created = false
    }

    fun attachSurface(surface: Surface) {
        dev.jdtech.mpv.MPVLib.attachSurface(surface)
    }

    fun detachSurface() {
        dev.jdtech.mpv.MPVLib.detachSurface()
    }

    fun command(args: Array<String>) {
        dev.jdtech.mpv.MPVLib.command(args)
    }

    fun commandResult(args: Array<String>): Int =
        runCatching { dev.jdtech.mpv.MPVLib.command(args); 0 }.getOrDefault(-1)

    fun setOptionString(key: String, value: String): Int =
        dev.jdtech.mpv.MPVLib.setOptionString(key, value)

    fun getPropertyString(key: String): String? = dev.jdtech.mpv.MPVLib.getPropertyString(key)

    fun getPropertyInt(key: String): Int? = dev.jdtech.mpv.MPVLib.getPropertyInt(key)

    fun getPropertyDouble(key: String): Double? = dev.jdtech.mpv.MPVLib.getPropertyDouble(key)

    fun getPropertyBoolean(key: String): Boolean? = dev.jdtech.mpv.MPVLib.getPropertyBoolean(key)

    fun setPropertyString(key: String, value: String) {
        dev.jdtech.mpv.MPVLib.setPropertyString(key, value)
    }

    fun setPropertyInt(key: String, value: Int) {
        dev.jdtech.mpv.MPVLib.setPropertyInt(key, value)
    }

    fun setPropertyDouble(key: String, value: Double) {
        dev.jdtech.mpv.MPVLib.setPropertyDouble(key, value)
    }

    fun setPropertyBoolean(key: String, value: Boolean) {
        dev.jdtech.mpv.MPVLib.setPropertyBoolean(key, value)
    }

    fun observeProperty(key: String, format: Int) {
        dev.jdtech.mpv.MPVLib.observeProperty(key, format)
    }

    fun addListener(listener: MPVEventListener) {
        if (!listeners.contains(listener)) listeners.add(listener)
    }

    fun removeListener(listener: MPVEventListener) {
        listeners.remove(listener)
    }

    fun addLogListener(listener: MPVLogListener) {
        if (!logListeners.contains(listener)) logListeners.add(listener)
    }

    fun removeLogListener(listener: MPVLogListener) {
        logListeners.remove(listener)
    }

    /** mpv 事件/属性回调（发生在 mpv 事件线程，禁止直接操作 UI）。 */
    interface MPVEventListener {
        fun onEvent(eventId: Int) {}
        /** [value] 可能是 Long/Double/Boolean/String；无值属性为 null。 */
        fun onProperty(name: String, value: Any?) {}
    }

    interface MPVLogListener {
        fun onLog(prefix: String, level: Int, text: String) {}
    }

    // mpv 日志级别（与 MpvLogLevel 对齐）
    const val LOG_LEVEL_NONE = 0
    const val LOG_LEVEL_FATAL = 1
    const val LOG_LEVEL_ERROR = 2
    const val LOG_LEVEL_WARN = 3
    const val LOG_LEVEL_INFO = 4
    const val LOG_LEVEL_V = 5
    const val LOG_LEVEL_DEBUG = 6
    const val LOG_LEVEL_TRACE = 7

    // mpv 属性格式（与 MPV_FORMAT_* 对齐）
    const val FORMAT_NONE = 0
    const val FORMAT_STRING = 1
    const val FORMAT_OSD_STRING = 2
    const val FORMAT_FLAG = 3
    const val FORMAT_INT64 = 4
    const val FORMAT_DOUBLE = 5

    // 常用事件
    const val EVENT_NONE = 0
    const val EVENT_SHUTDOWN = 1
    const val EVENT_LOG_MESSAGE = 2
    const val EVENT_START_FILE = 6
    const val EVENT_END_FILE = 7
    const val EVENT_FILE_LOADED = 8
    const val EVENT_IDLE = 11
    const val EVENT_VIDEO_RECONFIG = 13
    const val EVENT_AUDIO_RECONFIG = 14
    const val EVENT_SEEK = 15
    const val EVENT_PLAYBACK_RESTART = 16
    const val EVENT_PROPERTY_CHANGE = 18
}
