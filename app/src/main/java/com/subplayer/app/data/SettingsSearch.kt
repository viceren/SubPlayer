package com.subplayer.app.data

/**
 * Settings search index (NeoPlayer report §2.3 lists "设置搜索" as a shipped feature).
 *
 * The UI owns rendering; this file owns the searchable metadata and the matching
 * rule, so the fuzzy-match behaviour is unit-testable without Compose.
 */
data class SettingsEntry(
  /** Group heading the row lives under, e.g. "播放与控制". */
  val group: String,
  val title: String,
  val subtitle: String = "",
  /** Extra terms a user might type but that do not appear in title/subtitle. */
  val keywords: List<String> = emptyList(),
)

/** One search hit. */
data class SettingsHit(
  val entry: SettingsEntry,
  /** Lower is better. 0 = exact title, 1 = title prefix, 2 = title contains, 3 = keyword. */
  val score: Int,
)

/**
 * Case-insensitive search over title, subtitle and keywords.
 * Results are ordered by [SettingsHit.score] then alphabetically by title.
 */
fun searchSettings(entries: List<SettingsEntry>, query: String): List<SettingsHit> {
  val q = query.trim().lowercase()
  if (q.isEmpty()) return emptyList()
  val hits = mutableListOf<SettingsHit>()
  for (entry in entries) {
    val title = entry.title.lowercase()
    val subtitle = entry.subtitle.lowercase()
    val score = when {
      title == q -> 0
      title.startsWith(q) -> 1
      q in title -> 2
      q in subtitle -> 3
      entry.keywords.any { it.lowercase().contains(q) } -> 4
      else -> -1
    }
    if (score >= 0) hits += SettingsHit(entry, score)
  }
  return hits.sortedWith(compareBy({ it.score }, { it.entry.title }))
}

/** The searchable index of everything currently exposed in the settings screen. */
val SETTINGS_INDEX: List<SettingsEntry> = listOf(
  SettingsEntry("PRO 版本", "PRO 版本", "解锁 MPV 画质等 PRO 功能（本地模拟）", listOf("pro", "解锁", "付费")),
  SettingsEntry("界面与外观", "主题", "跟随系统 / 浅色 / 深色", listOf("theme", "深色", "浅色")),
  SettingsEntry("界面与外观", "视频排序", "按日期 / 名称 / 大小", listOf("sort", "排序")),
  SettingsEntry("界面与外观", "视频内核", "Media3 或 MPV 播放内核", listOf("engine", "内核", "mpv", "media3")),
  SettingsEntry("MPV 画质", "运动补帧 (MEMC)", "video-sync + interpolation 插帧", listOf("memc", "补帧", "插帧")),
  SettingsEntry("MPV 画质", "HDR 直通", "target-colorspace-hint 交由系统处理", listOf("hdr", "色调映射")),
  SettingsEntry("MPV 画质", "Anime4K 超分", "CNN 2x 超分 + DoG 去模糊", listOf("anime4k", "超分", "shader")),
  SettingsEntry("MPV 画质", "去色带", "mpv deband 滤镜", listOf("deband", "色带")),
  SettingsEntry("播放与控制", "继续播放", "记住上次位置，重新打开接着播", listOf("resume", "续播", "断点")),
  SettingsEntry("播放与控制", "自动加载字幕", "同目录同名 srt/ass/vtt 自动挂载", listOf("subtitle", "字幕")),
  SettingsEntry("弹幕", "弹幕透明度", "当前百分比", listOf("danmaku", "透明度")),
  SettingsEntry("弹幕", "弹幕速度", "漂移速度倍率", listOf("danmaku", "速度")),
  SettingsEntry("弹幕", "弹幕字号", "渲染字号", listOf("danmaku", "字号", "大小")),
  SettingsEntry("弹幕", "显示顶部弹幕", "B 站格式 type=5 固定弹幕", listOf("danmaku", "顶部")),
  SettingsEntry("弹幕", "显示底部弹幕", "B 站格式 type=4 固定弹幕", listOf("danmaku", "底部")),
  SettingsEntry("播放速度", "播放倍速", "0.5x ~ 2.0x", listOf("speed", "倍速")),
  SettingsEntry("音画延迟", "音频延迟", "正值=声音延后，毫秒", listOf("audio", "delay", "延迟")),
  SettingsEntry("音画延迟", "字幕延迟", "正值=字幕延后，毫秒", listOf("subtitle", "delay", "延迟")),
  SettingsEntry("手势", "手势", "滑动寻道、音量亮度（未实现）", listOf("gesture", "手势")),
)
