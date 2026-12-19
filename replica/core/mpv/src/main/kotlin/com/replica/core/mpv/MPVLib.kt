package com.replica.core.mpv

import android.content.Context
import android.graphics.Bitmap
import android.view.Surface
import com.replica.core.common.AppLog

/**
 * mpv-android JNI 桥的 Kotlin 侧，入口与逆向所得的 32 个
 * `Java_is_xyz_mpv_MPVLib_*` 一一对应（复刻文档 6.1）。
 *
 * 注意：`-PnativeBuild` 下会编译 JNI 骨架 `libplayer.so`，但**libmpv.so 尚未集成**，
 * 所以 [loadNative] 加载 libmpv 失败、[available] 仍为 false；调用前必须判断，
 * 否则会抛 UnsatisfiedLinkError。真正的 libmpv 集成需先完成许可证核对，
 * 见工程根目录 REPLICA-SPEC.md 第 19 节。
 */
object MPVLib {

    private const val TAG = "MPVLib"

    /** 原生库是否可加载。 */
    @Volatile
    var available: Boolean = false
        private set

    private val listeners = mutableListOf<MPVEventListener>()

    /** 显式尝试加载原生库；失败只记录不抛异常。 */
    fun loadNative(): Boolean {
        if (available) return true
        available = runCatching {
            System.loadLibrary("player")
            System.loadLibrary("mpv")
            true
        }.getOrElse {
            AppLog.w(TAG, "native lib unavailable", it)
            false
        }
        return available
    }

    fun addListener(listener: MPVEventListener) {
        synchronized(listeners) { listeners.add(listener) }
    }

    fun removeListener(listener: MPVEventListener) {
        synchronized(listeners) { listeners.remove(listener) }
    }

    // ------------------------------------------------------- 原生入口（对照逆向清单）
    external fun create(context: Context)
    external fun init()
    external fun destroy()
    external fun destroyNative(): Int

    external fun attachSurface(surface: Surface)
    external fun detachSurface()
    external fun replaceSurface(surface: Surface)
    external fun attachOsdSurface(surface: Surface)
    external fun detachOsdSurface()
    external fun replaceOsdSurface(surface: Surface)

    external fun command(args: Array<String>)
    external fun commandNode(args: Array<String>): MPVNode?
    external fun commandResult(args: Array<String>): Int
    external fun enqueueCommand(replyId: Long, args: Array<String>): Int
    external fun enqueueCommandLongResult(replyId: Long, key: String, args: Array<String>): Int

    external fun setOptionString(key: String, value: String): Int
    external fun getPropertyString(key: String): String?
    external fun getPropertyInt(key: String): Int?
    external fun getPropertyDouble(key: String): Double?
    external fun getPropertyBoolean(key: String): Boolean?
    external fun getPropertyByteArray(key: String): ByteArray?
    external fun getPropertyNode(key: String): MPVNode?
    external fun setPropertyString(key: String, value: String)
    external fun setPropertyInt(key: String, value: Int): Int
    external fun setPropertyDouble(key: String, value: Double): Int
    external fun setPropertyBoolean(key: String, value: Boolean): Int
    external fun setPropertyNode(key: String, value: MPVNode)
    external fun observeProperty(key: String, format: Int): Int

    external fun grabThumbnail(format: Int): Bitmap?
    external fun grabThumbnailFast(path: String, position: Double, width: Int, fast: Boolean): Bitmap?
    external fun setThumbnailJavaVM(context: Context)
    external fun clearThumbnailCache()

    // ------------------------------------------------------- native -> Kotlin 回调
    @JvmStatic
    fun event(eventId: Int, node: MPVNode?) {
        synchronized(listeners) { listeners.toList() }.forEach { it.onEvent(eventId, node) }
    }

    @JvmStatic
    fun eventProperty(name: String, value: String) {
        synchronized(listeners) { listeners.toList() }.forEach { it.onProperty(name, value) }
    }

    @JvmStatic
    fun eventEndFile(reason: Int, error: Int, message: String) {
        synchronized(listeners) { listeners.toList() }.forEach { it.onEndFile(reason, error, message) }
    }

    @JvmStatic
    fun logMessage(prefix: String, level: Int, text: String) {
        AppLog.i(TAG, "[$prefix/$level] $text")
    }

    interface MPVEventListener {
        fun onEvent(eventId: Int, node: MPVNode?) {}
        fun onProperty(name: String, value: String) {}
        fun onEndFile(reason: Int, error: Int, message: String) {}
    }
}

/** mpv 节点值的轻量封装；native 侧按需填充。 */
class MPVNode private constructor(
    val format: Int,
    val stringValue: String?,
    val longValue: Long?,
    val doubleValue: Double?,
    val flagValue: Boolean?,
) {
    class Builder {
        var format: Int = FORMAT_NONE
        var stringValue: String? = null
        var longValue: Long? = null
        var doubleValue: Double? = null
        var flagValue: Boolean? = null
        fun build() = MPVNode(format, stringValue, longValue, doubleValue, flagValue)
    }

    companion object {
        const val FORMAT_NONE = 0
        const val FORMAT_STRING = 1
        const val FORMAT_FLAG = 3
        const val FORMAT_INT64 = 4
        const val FORMAT_DOUBLE = 5
        const val FORMAT_NODE_ARRAY = 7
        const val FORMAT_NODE_MAP = 8

        fun builder() = Builder()
    }
}
