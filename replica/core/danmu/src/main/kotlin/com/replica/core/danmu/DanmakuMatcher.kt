package com.replica.core.danmu

/**
 * 弹幕匹配：按文件名 + 时长从搜索结果里挑最可信的剧集（SPEC 9.2）。
 *
 * 纯函数，便于单测；匹配命中率依赖归一化质量：
 * - 去扩展名、分辨率/编码/来源等噪声标签；
 * - 识别 S01E02 / 第 2 话 / [02] 等集数记号；
 * - 标题做包含匹配，集数一致加权。
 */
object DanmakuMatcher {

    /** 从文件名里提取可用于搜索的标题关键词。 */
    fun extractSearchTitle(fileName: String): String {
        var name = fileName.substringBeforeLast('.', fileName)
        // 去掉方括号标签：[AnimeGroup] / [1080p]
        name = name.replace(Regex("\\[[^]]*]"), " ")
        // 去掉常见噪声（分辨率/编码/来源/字幕组），大小写不敏感
        val noise = listOf(
            "1080p", "720p", "2160p", "4k", "10bit", "h264", "h265", "x264", "x265",
            "hevc", "avc", "aac", "flac", "bdrip", "bluray", "webrip", "web-dl",
            "dwg", "g字幕组", "chs", "cht", "gb", "big5", "repack", "v2", "remux",
        )
        var lower = name.lowercase()
        noise.forEach { token ->
            lower = lower.replace(Regex("\\b${Regex.escape(token)}\\b"), " ")
        }
        // 提取集数前的部分作为标题：S01E02 / 第 02 话 / - 02 / E02
        val epMark = Regex("(?:s\\d{1,2})?\\s*e?p?\\s*\\d{1,3}|第\\s*\\d{1,3}\\s*[话集部]").find(lower)
        if (epMark != null) lower = lower.substring(0, epMark.range.first)
        // - 02 / _02 形式
        lower = lower.replace(Regex("[-_\\s]\\d{1,3}$"), "")
        return lower
            .replace(Regex("[._+]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifEmpty { fileName.substringBeforeLast('.', fileName).trim() }
    }

    /** 从文件名提取集数；取不到返回 null。 */
    fun extractEpisodeNumber(fileName: String): Int? {
        val name = fileName.substringBeforeLast('.', fileName)
        // S01E02 / S1E2
        Regex("s\\d{1,2}\\s*e(\\d{1,3})", RegexOption.IGNORE_CASE).find(name)?.let {
            return it.groupValues[1].toIntOrNull()
        }
        // 第 02 话 / 第02集 / 第2部
        Regex("第\\s*(\\d{1,3})\\s*[话集部]").find(name)?.let {
            return it.groupValues[1].toIntOrNull()
        }
        // [02] / 【02】 / - 02 / _02（放在末尾的纯数字）
        Regex("[\\[\\s\\-_](\\d{1,3})[\\]\\s]*(?:$|\\s)", RegexOption.IGNORE_CASE)
            .findAll(name).lastOrNull()?.let {
                return it.groupValues[1].toIntOrNull()
            }
        return null
    }

    /**
     * 从搜索结果里挑最可信的剧集；无结果返回 null。
     * 评分：标题包含匹配 0.5，集数一致 0.4，集数标题包含 0.1。
     */
    fun bestMatch(
        episodes: List<DanmakuEpisode>,
        fileName: String,
        durationSeconds: Long? = null,
    ): DanmakuMatch? {
        if (episodes.isEmpty()) return null
        val searchTitle = extractSearchTitle(fileName).lowercase()
        val wantedEp = extractEpisodeNumber(fileName)
        val candidates = episodes.map { ep ->
            var score = 0f
            val title = ep.animeTitle.lowercase()
            if (searchTitle.isNotBlank() && (title.contains(searchTitle) || searchTitle.contains(title))) {
                score += 0.5f
            }
            if (wantedEp != null && ep.episodeNumber == wantedEp) {
                score += 0.4f
            } else if (wantedEp != null && ep.episodeNumber == null) {
                // 集数标题里带数字时也算部分匹配
                if (Regex("\\d+").find(ep.episodeTitle)?.value?.toIntOrNull() == wantedEp) score += 0.2f
            }
            // 时长不参与打分（dandanplay 结果通常不含时长），仅作将来扩展占位
            @Suppress("UNUSED_VARIABLE")
            val duration = durationSeconds
            score to ep
        }
        return candidates.maxByOrNull { it.first }?.let { (score, ep) ->
            DanmakuMatch(ep, score.coerceIn(0f, 1f))
        }
    }
}
