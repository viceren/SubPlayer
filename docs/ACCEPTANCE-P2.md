# 第二期验收报告（P2：字幕链路 / 音轨选择 / 进度记忆）

- 日期：2026-12-08
- 被测包：`com.subplayer.app` v0.1.0 (debug)
- 设备：PNM-AN20，2172×2352 @480dpi，Android 16
- 构建：`gradlew :app:assembleDebug` → BUILD SUCCESSFUL

## 1. 本期新增能力

| 能力 | 实现方式 | 证据 |
|---|---|---|
| 同名外挂字幕自动加载 | 按 `同名.srt/.ass/.ssa/.vtt`，兼容 `A.zh.srt` 语言后缀；需「所有文件访问」 | `p025-sub-on.png` |
| 手动选择字幕文件 | SAF `OpenDocument` + `takePersistableUriPermission` | `p027`（面板入口） |
| 字幕轨列表与关闭 | `Tracks` + `TrackSelectionOverride` / `setTrackTypeDisabled` | `p027-sub-sheet-with-track.png` |
| 音轨列表与切换 | 同上，`TRACK_TYPE_AUDIO` | `p028-audio-sheet.png` |
| 播放进度记忆 | `SharedPreferences` 按 URI 存位置，进片`seekTo` | 从 00:11 续播（本轮实测） |
| 字幕渲染层 | 裸 `SurfaceView` 无 SubtitleView，自建 `onCues` 覆盖层 | `p025-sub-on.png` |

字幕覆盖层：19sp 白字、居中、黑色投影 + 半透明底、底部内边距 268dp（避开控制条）。

## 2. 实测记录

```
# 同名字幕自动加载（日志）
D SubPlayer: sidecar item=VID_20240610_185321.mp4 rel=DCIM/Camera/
              access=true found=/storage/emulated/0/DCIM/Camera/VID_20240610_185321.srt

# 字幕面板（1/15 播放中）
字幕 / 关闭字幕 / 字幕轨 1 / 选择字幕文件… / 已自动加载：VID_20240610_185321.srt

# 音轨面板
音轨 / 音轨 1
```

## 3. 本轮修复的真实缺陷

**进度记忆导致自动连播跑飞**：原先把片尾位置也存为断点，重新进入时立刻 `STATE_ENDED`
→ 自动切下一条 → 再触发 `STATE_ENDED` → 索引被连续推进（曾观察到点第 1 行却播放第 5 条）。

修复：`savePosition(uri, position, duration)` 在 `position > duration - 3000ms` 时清除断点；
`STATE_ENDED` 时也主动清除当前项断点。

**字幕不渲染**：Media3 只在 `PlayerView` 的 `SubtitleView` 里画字幕，裸 `SurfaceView` 需要
自行消费 `Player.Listener.onCues`。已补覆盖层。

**字幕被控制条压住**：底部内边距 190dp → 268dp。

## 4. 已知限制（本期）

1. `.srt` 无法通过系统文件选择器在「下载」根下看到（未被 MediaProvider 索引），因此主路径是
   同名自动加载；手动选择仍可用于被索引的目录。
2. 字幕样式不可调（字号/颜色/背景、位置偏移）——原版提供字幕设置项。
3. ASS/SSA 依赖 Media3 内置解析，复杂特效（卡拉 OK、绘制指令）不支持。
4. 音轨切换未做「记忆上次选择」。
5. 进度记忆按 MediaStore URI 存，文件被移动/重扫后可能失效。

## 5. 下一步

P3：SMB / WebDAV 真实连接与浏览（`smbj` + 自定义 WebDAV 客户端），并把网络文件接入同一播放页。
