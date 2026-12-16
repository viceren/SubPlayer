package com.replica.core.ai

import kotlin.math.abs

/**
 * 转录结果转 SRT。纯函数，便于单测；双语字幕由调用方自行拼接两段。
 */
object SrtWriter {

    /** 生成 SRT 文本；[bilingual] 为 true 时把译文追加在原文下一行。 */
    fun toSrt(
        segments: List<TranscriptionResult.Segment>,
        translations: List<String>? = null,
        bilingual: Boolean = false,
    ): String {
        require(translations == null || translations.size == segments.size) {
            "译文段数(${translations?.size})与原文段数(${segments.size})不一致"
        }
        return buildString {
            segments.forEachIndexed { index, segment ->
                appendLine(index + 1)
                appendLine("${formatTime(segment.startSeconds)} --> ${formatTime(segment.endSeconds)}")
                appendLine(segment.text.trim())
                if (bilingual) {
                    val translated = translations?.getOrNull(index)?.trim().orEmpty()
                    if (translated.isNotEmpty()) appendLine(translated)
                }
                appendLine()
            }
        }
    }

    /** `HH:MM:SS,mmm`；负数与 NaN 一律钳到 0。 */
    internal fun formatTime(seconds: Double): String {
        val safe = if (seconds.isNaN() || seconds < 0) 0.0 else seconds
        val totalMillis = (safe * 1000).toLong()
        val hours = totalMillis / 3_600_000
        val minutes = (totalMillis % 3_600_000) / 60_000
        val secs = (totalMillis % 60_000) / 1000
        val millis = totalMillis % 1000
        return "%02d:%02d:%02d,%03d".format(hours, minutes, secs, millis)
    }

    /** 按时间轴把两段字幕合并，用于"译文在上原文在下"。 */
    internal fun mergeBilingual(
        source: List<TranscriptionResult.Segment>,
        target: List<String>,
    ): List<Pair<String, String>> {
        require(source.size == target.size)
        return source.mapIndexed { index, segment ->
            segment.text.trim() to target[index].trim()
        }
    }

    /** 时长异常（end<=start 或过长）的分段视为需要修正，返回需要修正的下标。 */
    internal fun suspiciousIndexes(
        segments: List<TranscriptionResult.Segment>,
        maxSeconds: Double = 15.0,
    ): List<Int> = segments.mapIndexedNotNull { index, segment ->
        val duration = segment.endSeconds - segment.startSeconds
        if (duration <= 0 || duration > maxSeconds || duration.isNaN()) index else null
    }

    internal fun closeEnough(a: Double, b: Double) = abs(a - b) < 1e-6
}
