package com.replica.core.mpv

import android.content.Context
import com.replica.core.common.AppLog
import java.io.File

/** 一条用户 Lua 脚本。 */
data class LuaScript(
    val name: String,
    val path: String,
    val sizeBytes: Long,
    val enabled: Boolean,
)

/**
 * Lua 脚本存储（SPEC 屏幕清单 / 第 320 行「用户自选脚本进 mpv 执行」）。
 *
 * 脚本放 app 专属目录 `filesDir/lua_scripts`，启用状态存 SharedPreferences；
 * mpv 启动播放时按启用列表 `load-script`。脚本在 mpv 进程内执行，可访问本地文件与网络，
 * 因此 UI 必须明确风险提示、只加载用户主动启用的脚本，且仅 mpv 内核生效。
 */
class LuaScriptStore(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    val scriptsDir: File
        get() = File(appContext.filesDir, "lua_scripts").apply { mkdirs() }

    fun list(): List<LuaScript> {
        val enabled = enabledNames()
        val files = scriptsDir.listFiles { f -> f.isFile && f.name.endsWith(".lua", ignoreCase = true) }
            ?: return emptyList()
        return files.sortedBy { it.name.lowercase() }.map { f ->
            LuaScript(name = f.name, path = f.absolutePath, sizeBytes = f.length(), enabled = f.name in enabled)
        }
    }

    fun enabledNames(): Set<String> =
        prefs.getStringSet(KEY_ENABLED, emptySet())?.toSet() ?: emptySet()

    /** 当前启用且文件仍存在的脚本（供 mpv 启动时加载）。 */
    fun enabledScripts(): List<File> =
        list().filter { it.enabled }.map { File(it.path) }.filter { it.isFile }

    fun setEnabled(name: String, enabled: Boolean) {
        val current = enabledNames().toMutableSet()
        if (enabled) current.add(name) else current.remove(name)
        prefs.edit().putStringSet(KEY_ENABLED, current).apply()
    }

    fun read(name: String): String? =
        runCatching { fileOf(name)?.takeIf { it.isFile }?.readText() }.getOrNull()

    fun save(name: String, content: String): Result<File> = runCatching {
        val safe = sanitizeScriptName(name)
            ?: throw IllegalArgumentException("脚本名不合法（仅允许字母/数字/_/-/中文，且以 .lua 结尾）")
        val file = File(scriptsDir, safe)
        file.writeText(content)
        AppLog.i(TAG, "lua script saved: $safe (${file.length()} bytes)")
        file
    }

    fun delete(name: String): Boolean {
        val safe = sanitizeScriptName(name) ?: return false
        val file = File(scriptsDir, safe)
        val removed = file.exists() && file.delete()
        if (removed) setEnabled(safe, false)
        return removed
    }

    private fun fileOf(name: String): File? {
        val safe = sanitizeScriptName(name) ?: return null
        return File(scriptsDir, safe)
    }

    companion object {
        private const val TAG = "LuaScriptStore"
        private const val PREFS_NAME = "subplayer_lua_scripts"
        private const val KEY_ENABLED = "enabled"

        private val NAME_PATTERN = Regex("^[A-Za-z0-9_\\-.\\u4e00-\\u9fff]+\\.lua$")

        /**
         * 纯函数：校验并规范化脚本文件名。
         * 只允许 `[A-Za-z0-9_.-]` 与中文，必须以 `.lua` 结尾（没写自动补），
         * 禁止路径分隔符与 `..`（防目录穿越），非法返回 null。
         */
        fun sanitizeScriptName(raw: String): String? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            if (trimmed.contains('/') || trimmed.contains('\\') || trimmed.contains("..")) return null
            val base = if (trimmed.endsWith(".lua", ignoreCase = true)) trimmed.dropLast(4) else trimmed
            val withExt = "$base.lua"
            if (withExt.length > 80) return null
            if (!NAME_PATTERN.matches(withExt)) return null
            return withExt
        }
    }
}
