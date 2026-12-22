package com.replica.core.mpv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShaderChainsTest {

    @Test
    fun `all chains have unique ids and valid shader files`() {
        val ids = ShaderChains.all.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        ShaderChains.all.forEach { chain ->
            chain.shaders.forEach { shader ->
                assertTrue("unknown shader: $shader", shader in ShaderChains.allShaderFiles)
            }
        }
    }

    @Test
    fun `mode chains follow official Anime4K order`() {
        assertEquals(
            listOf(
                "Anime4K_Clamp_Highlights.glsl",
                "Anime4K_Restore_CNN_M.glsl",
                "Anime4K_Upscale_CNN_x2_M.glsl",
                "Anime4K_AutoDownscalePre_x2.glsl",
                "Anime4K_AutoDownscalePre_x4.glsl",
                "Anime4K_Upscale_CNN_x2_S.glsl",
            ),
            ShaderChains.MODE_A.shaders,
        )
        assertTrue(ShaderChains.MODE_B.shaders.contains("Anime4K_Restore_CNN_Soft_M.glsl"))
        assertTrue(ShaderChains.MODE_C.shaders.contains("Anime4K_Upscale_Denoise_CNN_x2_M.glsl"))
    }

    @Test
    fun `unknown id falls back to off`() {
        assertEquals(ShaderChains.OFF, ShaderChains.byId("nonexistent"))
        assertEquals(ShaderChains.OFF, ShaderChains.byId(null))
        assertEquals(ShaderChains.MODE_A, ShaderChains.byId("anime4k-mode-a"))
    }

    @Test
    fun `mpv paths use assets prefix and colon separator`() {
        assertEquals("", ShaderChains.toMpvPaths(ShaderChains.OFF))
        val path = ShaderChains.toMpvPaths(ShaderChains.MODE_A)
        assertTrue(path.startsWith("assets://shaders/Anime4K_Clamp_Highlights.glsl"))
        assertTrue(path.contains(":assets://shaders/"))
        // 路径本身含 assets:// 的冒号，不能用 split(":") 计数；按 "assets://" 出现次数统计
        assertEquals(ShaderChains.MODE_A.shaders.size, path.split("assets://").size - 1)
    }

    @Test
    fun `file paths use absolute paths and colon separator`() {
        val dir = java.io.File(System.getProperty("java.io.tmpdir"), "shader-test")
        assertEquals("", ShaderChains.toFilePaths(dir, ShaderChains.OFF))
        val path = ShaderChains.toFilePaths(dir, ShaderChains.MODE_C)
        val first = java.io.File(dir, ShaderChains.MODE_C.shaders[0]).absolutePath
        assertTrue(path.startsWith(first))
        // Windows 盘符含冒号，不能按 ":" 计数；用 shader 文件名出现次数验证
        assertEquals(ShaderChains.MODE_C.shaders.size, ShaderChains.MODE_C.shaders.count { path.contains(it) })
    }

    @Test
    fun `hdr preset uses mpv native tone mapping options`() {
        assertEquals("reinhard", ShaderChains.HDR_TONE_MAP.options["tone-mapping"])
        assertEquals("no", ShaderChains.HDR_TONE_MAP.options["hdr-compute-peak"])
        assertTrue(ShaderChains.HDR_TONE_MAP.shaders.isEmpty())
        assertTrue(ShaderChains.byId("hdr-tone-map") === ShaderChains.HDR_TONE_MAP)
        // OFF 与其它 Anime4K 预设不带原生选项
        assertTrue(ShaderChains.OFF.options.isEmpty())
        assertTrue(ShaderChains.MODE_A.options.isEmpty())
    }
}
