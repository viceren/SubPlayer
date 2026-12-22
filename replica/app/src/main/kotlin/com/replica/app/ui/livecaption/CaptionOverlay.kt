package com.replica.app.ui.livecaption

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView

/**
 * 实时字幕悬浮窗：在系统层显示当前识别文本（在其他应用上层）。
 *
 * 需要 SYSTEM_ALERT_WINDOW 权限（设置页引导用户授予）。
 * 只显示一块半透明黑底白字的字幕条，尽量少遮挡内容，对齐原版「在其他应用上显示实时字幕」。
 */
class CaptionOverlay(private val context: Context) {

    private val windowManager = context.getSystemService(WindowManager::class.java)
    private var view: TextView? = null
    private var added = false

    @SuppressLint("InflateParams")
    @Suppress("DEPRECATION")
    fun show() {
        if (added) return
        val tv = TextView(context).apply {
            text = "正在聆听…"
            textSize = 18f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.argb(180, 0, 0, 0))
            setPadding(24, 16, 24, 16)
            gravity = Gravity.CENTER
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = 180 // 底部留白，避免遮挡系统导航
        }
        runCatching {
            windowManager.addView(tv, params)
            view = tv
            added = true
        }.onFailure { android.util.Log.w(TAG, "addView failed", it) }
    }

    /** 更新字幕文本；text 为空时显示“正在聆听…”。 */
    fun setText(text: String) {
        view?.post {
            view?.text = text.ifBlank { "正在聆听…" }
        }
    }

    fun hide() {
        if (!added) return
        runCatching { view?.let { windowManager.removeView(it) } }
        view = null
        added = false
    }

    private companion object {
        const val TAG = "CaptionOverlay"
    }
}
