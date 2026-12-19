package com.replica.app.player

/**
 * 主播放器使用的播放内核。
 *
 * - [EXOPLAYER]：Media3 ExoPlayer（MediaSession 服务，通知栏/锁屏/后台播放走它，默认）；
 * - [MPV]：原生 libmpv（`core:mpv`，播放器内可选，验证/使用原生内核）。
 *
 * 选择持久化在 Preference 表 `player_kernel`；下次打开播放器生效。
 */
enum class PlaybackKernel(val key: String, val label: String) {
    EXOPLAYER("exo", "ExoPlayer"),
    MPV("mpv", "mpv 原生");

    fun next(): PlaybackKernel = when (this) {
        EXOPLAYER -> MPV
        MPV -> EXOPLAYER
    }

    companion object {
        const val PREFERENCE_KEY = "player_kernel"

        fun fromKey(key: String?): PlaybackKernel =
            entries.firstOrNull { it.key == key } ?: EXOPLAYER
    }
}
