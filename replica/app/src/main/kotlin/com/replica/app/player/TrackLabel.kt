package com.replica.app.player

import java.util.Locale

/** 一条可切换的媒体轨。 */
data class TrackChoice(
    /** 在 player.currentTracks.groups 里的下标，-1 表示"关闭"。 */
    val groupIndex: Int,
    /** 轨在 group 内的下标。 */
    val trackIndex: Int,
    val label: String,
    val selected: Boolean,
    val isText: Boolean,
) {
    val isOffChoice: Boolean get() = groupIndex < 0
}

/** 语言标签的可读名：`zh` → "中文"，`en` → "英语"；失败时退回原标签。 */
internal fun languageDisplayName(tag: String?): String {
    if (tag.isNullOrBlank() || tag.equals("und", ignoreCase = true)) return "默认"
    val locale = runCatching { Locale.forLanguageTag(tag) }.getOrNull() ?: return tag
    val name = runCatching { locale.displayLanguage }.getOrNull()
    return if (name.isNullOrBlank()) tag else name
}

/** 声道数 → 中文可读名。 */
internal fun channelLabel(channelCount: Int): String = when (channelCount) {
    1 -> "单声道"
    2 -> "立体声"
    6 -> "5.1 环绕"
    8 -> "7.1 环绕"
    else -> "$channelCount 声道"
}

/**
 * 轨道标签：与原版同句式——“中文 · AC3 · 5.1 环绕”。
 * [languageTag] 为空或无法识别时给“默认”；没有编码/声道信息时只显示语言。
 */
internal fun formatTrackLabel(
    languageTag: String?,
    channelCount: Int,
    codec: String?,
    isText: Boolean,
): String {
    val language = languageDisplayName(languageTag)
    val details = buildList {
        codec?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it.uppercase(Locale.ROOT)) }
        if (!isText && channelCount > 0) add(channelLabel(channelCount))
    }
    return if (details.isEmpty()) language else "$language · ${details.joinToString(" · ")}"
}

/** 字幕轨列表里固定带一个“关闭字幕”占位项。 */
internal fun withOffChoice(tracks: List<TrackChoice>): List<TrackChoice> =
    listOf(
        TrackChoice(groupIndex = -1, trackIndex = -1, label = "关闭字幕", selected = false, isText = true),
    ) + tracks