package com.replica.core.mpv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 自定义 mpv 选项文本解析（纯函数）单测。 */
class DeveloperOptionsTest {

    @Test
    fun `parses key equals value and space separated lines`() {
        val map = DeveloperOptions.parseMpvOptions(
            """
            cache=yes
            demuxer-max-bytes 128MiB
            # 注释行忽略

            --hwdec=no
            vo=gpu-next
            """.trimIndent(),
        )
        assertEquals("yes", map["cache"])
        assertEquals("128MiB", map["demuxer-max-bytes"])
        assertEquals("no", map["hwdec"])
        assertEquals("gpu-next", map["vo"])
        assertEquals(4, map.size)
    }

    @Test
    fun `later duplicate key overrides earlier`() {
        val map = DeveloperOptions.parseMpvOptions("cache=no\ncache=yes")
        assertEquals("yes", map["cache"])
    }

    @Test
    fun `ignores invalid lines and invalid keys`() {
        val map = DeveloperOptions.parseMpvOptions(
            """
            just-a-token
            =value
            bad:key=2
            valid-key=ok
            """.trimIndent(),
        )
        assertEquals(mapOf("valid-key" to "ok"), map)
    }

    @Test
    fun `empty input yields empty map`() {
        assertTrue(DeveloperOptions.parseMpvOptions("").isEmpty())
        assertTrue(DeveloperOptions.parseMpvOptions("   \n# only comment").isEmpty())
    }
}
