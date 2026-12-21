package com.replica.core.mpv

import android.content.Context

/**
 * 开发者选项（SPEC：mpv 高级项折叠进「开发者选项」）。
 *
 * - 调试日志：控制 [com.replica.core.common.AppLog.debugEnabled]（DEBUG 级日志默认关闭）。
 * - 自定义 mpv 选项：多行文本（每行 `key=value` 或 `key value`，`#` 开头为注释），
 *   mpv 内核启动时逐项 `setOptionString` 覆盖默认配置；仅 mpv 内核生效。
 */
class DeveloperOptions(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun debugLogsEnabled(): Boolean = prefs.getBoolean(KEY_DEBUG_LOGS, false)

    fun setDebugLogsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DEBUG_LOGS, enabled).apply()
    }

    fun customMpvOptionsText(): String = prefs.getString(KEY_MPV_OPTIONS, "") ?: ""

    fun setCustomMpvOptionsText(text: String) {
        prefs.edit().putString(KEY_MPV_OPTIONS, text).apply()
    }

    /** 解析后的自定义 mpv 选项（启动时注入）。 */
    fun customMpvOptions(): Map<String, String> = parseMpvOptions(customMpvOptionsText())

    companion object {
        private const val PREFS_NAME = "subplayer_developer"
        private const val KEY_DEBUG_LOGS = "debug_logs"
        private const val KEY_MPV_OPTIONS = "custom_mpv_options"

        private val KEY_PATTERN = Regex("^[A-Za-z0-9_-]+$")

        /**
         * 纯函数：解析多行 mpv 选项文本。
         * - 每行 `key=value` 或 `key value`；行首 `--` 可选（如 `--cache=yes`）。
         * - `#` 开头为注释，空行忽略；key 只允许 `[A-Za-z0-9_-]`，非法行忽略。
         * - 同一 key 后写覆盖前写（mpv 命令行语义）。
         */
        fun parseMpvOptions(text: String): Map<String, String> {
            val result = linkedMapOf<String, String>()
            text.lineSequence().forEach { raw ->
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("#")) return@forEach
                val normalized = if (line.startsWith("--")) line.removePrefix("--") else line
                val eq = normalized.indexOf('=')
                val space = normalized.indexOf(' ')
                val sep = when {
                    eq > 0 && (space < 0 || eq < space) -> eq
                    space > 0 -> space
                    else -> -1
                }
                if (sep <= 0) return@forEach
                val key = normalized.substring(0, sep).trim()
                val value = normalized.substring(sep + 1).trim()
                if (!KEY_PATTERN.matches(key)) return@forEach
                result[key] = value
            }
            return result
        }
    }
}
