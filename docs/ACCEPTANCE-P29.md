# 第二十九期验收报告（P29：字幕缓存管理 + 音画延迟，对照 NeoPlayer 报告）

- 日期：2026-12-10
- 参考：`D:\A - neo\NeoPlayer_APK_逆向技术分析报告.md`（仅能力参照，未复制代码）
- 状态：本地完成 + 编译/单测/lint 通过；未推送 GitHub（遵守 AGENTS.md 推送红线）

## 1. 字幕缓存管理（报告 11.1：按 access_time 保留上限）

新增 `data/SubtitleCache.kt`：
- 纯函数 `pruneSubtitleCache(entries, maxEntries)`：保留最近访问的 N 条，删除其余
- `SubtitleCache` 类：`put()` 复制到 `filesDir/subtitle_cache/<ts>_<name>`、`entries()`、`prune()`、`clear()`
- 单测 5 例：最近保留 / 未超限 no-op / 限值 0 全删 / 负值 no-op / 空缓存

## 2. 音画延迟（报告 7.2：sub-delay / audio-delay）

- `SettingsStore`：`audioDelayMs` / `subtitleDelayMs` 持久化（-5000~5000ms）+ 更新函数
- `MpvVideoView`：`setSubtitleDelay()` / `setAudioDelay()`，用 mpv 通用 `command("set", ...)` 实现
- `MpvPlayerScreen`：view 创建时应用两个延迟
- 设置页新增「音画延迟」组（步进 -1000/-500/-250/0/+250/+500/+1000ms）
- **Media3 页**：设置值会保存，但 `setSubtitleOffset` API 不稳定，**未接入生效**（明确标注 MPV-only）

## 3. 验证

- `compileDebugKotlin` → BUILD SUCCESSFUL
- `testDebugUnitTest` → 全过（含 SubtitleCache 5 例）
- `lintDebug` → 0 errors / 10 warnings

## 4. 合规与流程

- 恢复了被误删的 `docs/SPEC.md` 净室声明行
- 本轮**仅本地提交**，未 `git push`（AGENTS.md 新增推送红线）
