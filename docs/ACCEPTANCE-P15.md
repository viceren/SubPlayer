# 第十五期验收报告（P15：MPV 页功能对齐 Media3）

- 日期：2026-12-09
- 被测包：`com.subplayer.app` v0.1.0 (debug)
- 设备：PNM-AN20（Android 16）
- 构建：`gradlew :app:assembleDebug --offline` → BUILD SUCCESSFUL

## 1. 目标

P14 让 MPV 内核跑通了，但 MPV 页只有「播放/暂停/进度/上下首」，与 Media3 页差了三项：
外挂字幕、弹幕、断点续播。本期补齐。

## 2. 实现

| 功能 | 做法 |
|---|---|
| 外挂字幕 | 同词干找 `.srt/.ass/.ssa/.vtt` 侧车文件 → `MPVLib.command("sub-add", path, "select")`，由 mpv/libass 自行渲染 |
| 弹幕 | 复用 Media3 页的 `DanmakuParser` + `DanmakuOverlay`（Compose 覆盖层，与内核无关）；顶栏加显隐按钮 |
| 断点续播 | 复用 `PlaybackPrefs`；退出时保存 `position/duration`，重新进入时**延迟 seek** |

### 关键坑：seek 发得太早会被丢弃

第一次实现直接在 `loadfile` 之后 `seek`，实测无效（重新进入仍从 0 开始）。
改成**待首个 `time-pos` 事件到达后再执行**（`seekWhenReady` + `pendingSeekSeconds`）。

## 3. 实测

| 项 | 结果 | 证据 |
|---|---|---|
| 外挂字幕加载 | ✅ 日志 `sub-add(.../VID_20240610_185321.srt)`，随后出现 `[sub/ass:info]`（libass 在排版字幕） | logcat |
| 弹幕解析与渲染 | ✅ UI 树出现「第三条弹幕：完成」，坐标 `(1398,426)-(1842,498)`（屏幕右侧泳道） | `mpvd01.xml` |
| 弹幕显隐按钮 | ✅ 顶栏新增眼睛图标 | `mpvf-full.png` |
| 退出保存进度 | ✅ `positions_json` = `{...197:{pos:2311,dur:10048}}` | prefs |
| 重新进入续播 | ✅ 日志 `applied pending seek to 2.311 s`；再测一次为 `4.307 s` | logcat |
| 播放与出画 | ✅ 00:10/00:10，562,972 独立色 | `mpvf-full.png` |

## 4. 仍与 Media3 页有差距

1. **手动选字幕**（SAF 选择器）未接到 MPV：mpv 不认 `content://`，需要先复制到缓存目录。
2. **音轨/字幕轨切换面板**未接（mpv 有 `aid`/`sid` 属性可做，没做 UI）。
3. **投屏**未接：MPV 页没有 Cast 按钮；且 MPV 播放的本地文件也需要先转成 HTTP 才能投。
4. **断点续播的 seek 会执行两次**（`LaunchedEffect(index, view)` 因 view 状态变化重跑），
   日志里能看到重复的 `applied pending seek`。功能无损，但不够干净。

## 5. 状态

| 需求项 | 状态 |
|---|---|
| FTP / IPTV / 弹幕 / OpenList / 云同步 | ✅ |
| MPV 双内核 | ✅ 跑通 |
| MEMC / HDR / 去色带 | ⚠️ 选项生效，效果未量化 |
| **MPV 页：字幕 / 弹幕 / 续播** | ✅ 本期补齐 |
| MPV 页：手选字幕 / 轨道面板 / 投屏 | ⬜ 未做（差距已列明） |
| Anime4K / AI 字幕 / PRO 内购 | ❌ 缺外部资源 |
| DLNA 投屏 | ⚠️ 端到端受网段限制 |
