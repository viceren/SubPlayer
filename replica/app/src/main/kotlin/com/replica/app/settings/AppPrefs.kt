package com.replica.app.settings

import android.content.Context

/**
 * 轻量 UI 偏好（SharedPreferences）：深色模式等需要"同步、立即生效"的设置。
 * 播放/解码/字幕等复杂偏好仍走 Room Preference 表（见 PlayerHolder）。
 */
object AppPrefs {
    private const val NAME = "subplayer_ui_prefs"
    private const val KEY_DARK_THEME = "dark_theme"

    fun isDarkTheme(context: Context): Boolean =
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_DARK_THEME, false)

    fun setDarkTheme(context: Context, enabled: Boolean) {
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_DARK_THEME, enabled)
            .apply()
    }
}
