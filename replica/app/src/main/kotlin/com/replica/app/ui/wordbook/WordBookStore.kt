package com.replica.app.ui.wordbook

import android.content.Context

/** 一条生词（对齐原版「暂停视频并点按字幕中的单词，即可保存到这里」）。 */
data class SavedWord(
    val word: String,
    val addedAt: Long = System.currentTimeMillis(),
)

/**
 * 单词本存储（SharedPreferences JSON，轻量、无需 Room 迁移）。
 * 重复保存同一单词（忽略大小写）只保留一条；按加入时间倒序。
 */
class WordBookStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun list(): List<SavedWord> {
        val raw = prefs.getString(KEY_WORDS, "[]") ?: "[]"
        return runCatching {
            parseWords(raw)
        }.getOrDefault(emptyList())
    }

    fun add(raw: String): Boolean {
        val word = sanitizeWord(raw) ?: return false
        val current = list()
        if (current.any { it.word.equals(word, ignoreCase = true) }) return false
        val next = listOf(SavedWord(word)) + current
        prefs.edit().putString(KEY_WORDS, toJson(next)).apply()
        return true
    }

    fun remove(word: String) {
        val next = list().filterNot { it.word.equals(word, ignoreCase = true) }
        prefs.edit().putString(KEY_WORDS, toJson(next)).apply()
    }

    companion object {
        private const val PREFS_NAME = "subplayer_wordbook"
        private const val KEY_WORDS = "words"

        /** 纯函数：去掉首尾空白与标点，限制 80 字符，只保存单个词或短语。 */
        fun sanitizeWord(raw: String): String? {
            val trimmed = raw.trim().trim(
                ',', '.', '!', '?', ';', ':', '"', '\'', '，', '。', '！', '？', '「', '」', '“', '”',
            )
            if (trimmed.isEmpty() || trimmed.length > 80) return null
            if (trimmed.any { it == '\n' || it == '\r' }) return null
            return trimmed
        }

        /** 纯函数：序列化词本为 JSON 数组。 */
        fun toJson(words: List<SavedWord>): String {
            return words.joinToString(prefix = "[", postfix = "]") { w ->
                "{\"word\":\"${escape(w.word)}\",\"addedAt\":${w.addedAt}}"
            }
        }

        /** 纯函数：解析 toJson 生成的数组（无 org.json 依赖，便于 JVM 单测）。 */
        fun parseWords(raw: String): List<SavedWord> {
            if (!raw.trim().startsWith("[")) return emptyList()
            val body = raw.trim().removePrefix("[").removeSuffix("]")
            if (body.isBlank()) return emptyList()
            val out = mutableListOf<SavedWord>()
            var i = 0
            while (i < body.length) {
                val wordStart = body.indexOf("\"word\":\"", i)
                if (wordStart < 0) break
                val w0 = wordStart + 8
                val wordEnd = body.indexOf("\"", w0)
                if (wordEnd < 0) break
                val word = unescape(body.substring(w0, wordEnd))
                val atStart = body.indexOf("\"addedAt\":", wordEnd)
                if (atStart < 0) break
                val a0 = atStart + 10
                val a1 = body.indexOf(',', a0).let { if (it < 0) body.indexOf('}', a0) else it }
                if (a1 < 0) break
                val addedAt = body.substring(a0, a1).trim().toLongOrNull() ?: 0L
                if (word.isNotBlank()) out += SavedWord(word, addedAt)
                i = a1 + 1
            }
            return out.sortedByDescending { it.addedAt }
        }

        private fun escape(s: String): String = s.replace("\\", "\\\\").replace("\"", "\\\"")
        private fun unescape(s: String): String = s.replace("\\\"", "\"").replace("\\\\", "\\")
    }
}
