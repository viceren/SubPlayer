# 第三十一期验收报告（P31：歌词解析 LRC/QRC，对照 NeoPlayer 报告第 12.3 节）

- 日期：2026-12-10
- 参考：`D:\A - neo\NeoPlayer_APK_逆向技术分析报告.md`（仅能力参照，净室实现）
- 状态：本地完成 + 50 单测/lint 通过；未推送 GitHub（推送红线）

## 1. 实现（data/LyricsParser.kt）

| 能力 | 内容 |
|---|---|
| LRC 解析 | `parseLrc()`：多时间戳 [mm:ss.xx]、[mm:ss:xx]、元信息行忽略 |
| QRC 逐字 | `parseQrc()`：`[ms,ms]` 行时间 + `<startMs,durMs,reserved>` 逐字时间点（首字段已是毫秒） |
| 双语合并 | `mergeBilingual()`：按最近时间（±1500ms）配对原/译文 |
| 当前行 | `activeLyric()`：取 <= 播放位置的最近 cue |

## 2. 验证

- 单测 6 例，累计 **50 个**全过
- lint 0 errors

## 3. 未做（标注）

本轮只有纯解析层，未接 UI 歌词显示、在线歌词源（酷狗/QQ/lastfm）、逐字高亮动画。
