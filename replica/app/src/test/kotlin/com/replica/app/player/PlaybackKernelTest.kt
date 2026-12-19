package com.replica.app.player

import org.junit.Assert.assertEquals
import org.junit.Test

/** 主播放器内核偏好（ExoPlayer / mpv 原生）的键值与循环。 */
class PlaybackKernelTest {

    @Test
    fun `defaults to exoplayer for unknown or missing key`() {
        assertEquals(PlaybackKernel.EXOPLAYER, PlaybackKernel.fromKey(null))
        assertEquals(PlaybackKernel.EXOPLAYER, PlaybackKernel.fromKey(""))
        assertEquals(PlaybackKernel.EXOPLAYER, PlaybackKernel.fromKey("unknown"))
    }

    @Test
    fun `round trips persisted keys`() {
        assertEquals(PlaybackKernel.EXOPLAYER, PlaybackKernel.fromKey("exo"))
        assertEquals(PlaybackKernel.MPV, PlaybackKernel.fromKey("mpv"))
        assertEquals("mpv", PlaybackKernel.MPV.key)
        assertEquals("exo", PlaybackKernel.EXOPLAYER.key)
    }

    @Test
    fun `next cycles between the two kernels`() {
        assertEquals(PlaybackKernel.MPV, PlaybackKernel.EXOPLAYER.next())
        assertEquals(PlaybackKernel.EXOPLAYER, PlaybackKernel.MPV.next())
        // 标签用于播放器设置面板回显
        assertEquals("mpv 原生", PlaybackKernel.MPV.label)
        assertEquals("ExoPlayer", PlaybackKernel.EXOPLAYER.label)
    }
}
