package com.replica.app.settings

import android.content.Context

/**
 * 轻量 UI 偏好（SharedPreferences）：深色模式等需要"同步、立即生效"的设置。
 * 播放/解码/字幕等复杂偏好仍走 Room Preference 表（见 PlayerHolder）。
 */
object AppPrefs {
    private const val NAME = "subplayer_ui_prefs"
    private const val KEY_DARK_THEME = "dark_theme"
    private const val KEY_WALLPAPER = "wallpaper"

    fun isDarkTheme(context: Context): Boolean =
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_DARK_THEME, false)

    fun setDarkTheme(context: Context, enabled: Boolean) {
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_DARK_THEME, enabled)
            .apply()
    }

    /** 壁纸主题键："default"/"warm"/"cool"/"mint"。 */
    fun wallpaper(context: Context): String =
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE)
            .getString(KEY_WALLPAPER, "default") ?: "default"

    fun setWallpaper(context: Context, key: String) {
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_WALLPAPER, key).apply()
    }

    /** 纯函数：壁纸键 → 背景色 ARGB（浅色主题下）。 */
    fun wallpaperBackgroundColor(key: String): Long = when (key) {
        "warm" -> 0xFFFFF6EC // 暖白
        "cool" -> 0xFFEEF4FF // 淡蓝
        "mint" -> 0xFFEFF8F3 // 薄荷
        else -> 0xFFF6F8FC // 默认
    }
}
