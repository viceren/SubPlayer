package com.replica.app.player

/**
 * 视频解码档位（原版「硬件解码」按钮的三档）：
 *
 * - [AUTO]：交给系统挑（Media3 默认顺序，软/硬都可能在候选里）；
 * - [HARDWARE]：只用硬件解码器；没有可用硬解时**回退 AUTO**，避免黑屏；
 * - [SOFTWARE]：优先软件解码器（兼容性优先）；没有软解时回退 AUTO。
 *
 * 纯逻辑放在这里，便于 JVM 单测（不依赖 Media3 的 MediaCodecInfo）。
 */
enum class DecoderPreference(val key: String, val label: String, val hint: String) {
    AUTO("auto", "自动", "跟随系统选择解码器"),
    HARDWARE("hardware", "硬件优先", "优先用硬件解码器，省电省 CPU"),
    SOFTWARE("software", "软件优先", "兼容性优先，部分编码用软解更稳");

    /** 点一下按钮的下一档：自动 → 硬件 → 软件 → 自动。 */
    fun next(): DecoderPreference = when (this) {
        AUTO -> HARDWARE
        HARDWARE -> SOFTWARE
        SOFTWARE -> AUTO
    }

    companion object {
        /** 从持久化键恢复；未知/空值回落 AUTO（不抛异常）。 */
        fun fromKey(key: String?): DecoderPreference =
            entries.firstOrNull { it.key == key } ?: AUTO
    }
}

/**
 * 按档位从候选解码器里挑出要保留的顺序。
 *
 * [candidates] 是 `(name, hardwareAccelerated, softwareOnly)` 三元组，
 * 返回**重排**后的候选 —— 偏好类型排前面，其余仍保留兜底（硬解失败还能退回软解，
 * 这是 Media3 推荐的顺序选择语义）；**列表为空或无非偏好类型时返回原列表**。
 */
fun orderDecodersFor(
    preference: DecoderPreference,
    candidates: List<Triple<String, Boolean, Boolean>>,
): List<Triple<String, Boolean, Boolean>> {
    if (candidates.isEmpty()) return candidates
    return when (preference) {
        DecoderPreference.AUTO -> candidates
        DecoderPreference.HARDWARE -> {
            val hw = candidates.filter { it.second }
            if (hw.isEmpty()) candidates else hw + candidates.filterNot { it.second } // 无硬解 → 回退 AUTO
        }
        DecoderPreference.SOFTWARE -> {
            val sw = candidates.filter { it.third || !it.second }
            if (sw.isEmpty()) candidates else sw + candidates.filterNot { it.third || !it.second } // 无软解 → 回退 AUTO
        }
    }
}
