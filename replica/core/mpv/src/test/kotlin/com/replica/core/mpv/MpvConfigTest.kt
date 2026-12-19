package com.replica.core.mpv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** mpv 启动选项构造（纯逻辑）：默认 Android 配置与覆盖语义。 */
class MpvConfigTest {

    @Test
    fun `default config targets android gpu with mediacodec and aaudio`() {
        val options = MpvConfig().toOptionMap()
        assertEquals("gpu", options["vo"])
        assertEquals("android", options["gpu-context"])
        assertEquals("yes", options["opengl-es"])
        assertEquals("mediacodec", options["hwdec"])
        assertEquals("aaudio", options["ao"])
        // 禁止读用户 config，避免外部配置影响行为；不强行造窗，Surface 由 TextureView 提供
        assertEquals("no", options["config"])
        assertEquals("no", options["force-window"])
        // 常见硬件解码编码器清单
        assertTrue(options["hwdec-codecs"]!!.contains("h264"))
        assertTrue(options["hwdec-codecs"]!!.contains("hevc"))
    }

    @Test
    fun `extra options override defaults and add new keys`() {
        val options = MpvConfig(
            hwdec = "no",
            extraOptions = mapOf("vo" to "gpu-next", "hwdec-codecs" to "h264", "mute" to "yes"),
        ).toOptionMap()
        assertEquals("gpu-next", options["vo"])          // 显式覆盖
        assertEquals("h264", options["hwdec-codecs"])    // 覆盖默认
        assertEquals("no", options["hwdec"])             // 构造参数
        assertEquals("yes", options["mute"])             // 新增
    }

    @Test
    fun `software decoding config drops mediacodec`() {
        val options = MpvConfig(hwdec = "no").toOptionMap()
        assertEquals("no", options["hwdec"])
        // 其余 GPU/音频选项保持不变
        assertEquals("gpu", options["vo"])
        assertEquals("aaudio", options["ao"])
        assertFalse(options.entries.any { it.key == "hwdec-codecs" && it.value == "mediacodec" })
    }
}
