package com.replica.core.mpv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Lua 脚本文件名安全校验（防目录穿越、补全 .lua）的纯函数单测。 */
class LuaScriptStoreTest {

    @Test
    fun `sanitize keeps valid lua names`() {
        assertEquals("my_script.lua", LuaScriptStore.sanitizeScriptName("my_script"))
        assertEquals("my_script.lua", LuaScriptStore.sanitizeScriptName("my_script.lua"))
        assertEquals("A-B.lua", LuaScriptStore.sanitizeScriptName("  A-B  "))
        assertEquals("中文脚本.lua", LuaScriptStore.sanitizeScriptName("中文脚本"))
        assertEquals("Auto.lua", LuaScriptStore.sanitizeScriptName("Auto.LUA"))
    }

    @Test
    fun `sanitize rejects path traversal and separators`() {
        assertNull(LuaScriptStore.sanitizeScriptName(""))
        assertNull(LuaScriptStore.sanitizeScriptName("   "))
        assertNull(LuaScriptStore.sanitizeScriptName("../evil.lua"))
        assertNull(LuaScriptStore.sanitizeScriptName("a/b.lua"))
        assertNull(LuaScriptStore.sanitizeScriptName("a\\b.lua"))
        assertNull(LuaScriptStore.sanitizeScriptName(".."))
    }

    @Test
    fun `sanitize rejects overlong or odd names`() {
        assertNull(LuaScriptStore.sanitizeScriptName("x".repeat(100)))
        assertNull(LuaScriptStore.sanitizeScriptName("bad name.lua"))
        assertNull(LuaScriptStore.sanitizeScriptName("bad:name"))
    }
}
