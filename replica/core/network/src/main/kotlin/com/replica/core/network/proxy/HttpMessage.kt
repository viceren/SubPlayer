package com.replica.core.network.proxy

/**
 * 手写 HTTP 解析：原版 `LocalStreamProxy` 就是裸 socket + 自解析，复刻保持同样结构，
 * 但把纯函数拆出来便于单元测试。
 */
object HttpMessage {

    /** 查询串里携带任务号的键名，与原版一致。 */
    const val TASK_PARAM = "MARK"

    data class RequestLine(
        val method: String,
        val rawTarget: String,
        val httpVersion: String,
    ) {
        val path: String get() = rawTarget.substringBefore('?')
        val query: String get() = rawTarget.substringAfter('?', "")
    }

    fun parseRequestLine(line: String): RequestLine? {
        val parts = line.trim().split(' ')
        if (parts.size < 3) return null
        return RequestLine(parts[0], parts[1], parts[2])
    }

    /** 读取到空行为止；返回的键统一小写。 */
    fun parseHeaders(lines: List<String>): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (raw in lines) {
            val idx = raw.indexOf(':')
            if (idx <= 0) continue
            out[raw.substring(0, idx).trim().lowercase()] = raw.substring(idx + 1).trim()
        }
        return out
    }

    /**
     * 从 `path?query` 里取 [TASK_PARAM] 对应的任务号。
     * 与原版行为一致：按 `&` 切段，按 `=` 切键值，键名匹配才取值。
     */
    fun parseTaskId(pathWithQuery: String): Long? {
        val queryPart = pathWithQuery.substringAfter('?', "")
        if (queryPart.isEmpty()) return null
        for (segment in queryPart.split('&')) {
            if (segment.isEmpty()) continue
            val kv = segment.split('=', limit = 2)
            if (kv.size == 2 && kv[0] == TASK_PARAM) return kv[1].toLongOrNull()
        }
        return null
    }

    /** 解析 Range 头，返回 [start, endInclusive]；不合法返回 null。 */
    fun parseRange(value: String?, length: Long): LongRange? {
        if (value.isNullOrBlank() || length <= 0) return null
        val spec = value.trim()
        if (!spec.startsWith("bytes=")) return null
        val range = spec.removePrefix("bytes=")
        val dash = range.indexOf('-')
        if (dash < 0) return null
        val startText = range.substring(0, dash).trim()
        val endText = range.substring(dash + 1).trim()
        return try {
            if (startText.isEmpty()) {
                if (endText.isEmpty()) return null
                val suffix = endText.toLong()
                val start = (length - suffix).coerceAtLeast(0)
                start..(length - 1)
            } else {
                val start = startText.toLong()
                val end = if (endText.isEmpty()) length - 1 else endText.toLong()
                if (start < 0) null else start..end.coerceAtMost(length - 1)
            }
        } catch (_: NumberFormatException) {
            null
        }
    }
}
