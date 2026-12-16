package com.replica.core.common

import android.util.Log

/**
 * 复刻文档 15 节要求：保留可诊断性，不要像原版那样 release 零日志。
 * 这里只做 isLoggable 白名单控制，默认只开 WARN 级别，DEBUG 需在关于页手动开启。
 */
object AppLog {

    @Volatile
    var debugEnabled: Boolean = false

    fun d(tag: String, message: String, tr: Throwable? = null) {
        if (debugEnabled) Log.d(tag, message, tr)
    }

    fun i(tag: String, message: String, tr: Throwable? = null) = Log.i(tag, message, tr)

    fun w(tag: String, message: String, tr: Throwable? = null) = Log.w(tag, message, tr)

    fun e(tag: String, message: String, tr: Throwable? = null) = Log.e(tag, message, tr)
}
