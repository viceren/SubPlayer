# 第三十三～三十七期验收报告（P33–P37：对照 NeoPlayer 报告补齐五组能力）

- 日期：2026-12-10
- 参考：`D:\A - neo\NeoPlayer_APK_逆向技术分析报告.md`（**仅能力形态参照，净室实现，未复制代码/资源**）
- 状态：本地完成，**未推送 GitHub**（AGENTS.md 推送红线）
- 累计单测：**105 个**（14 个测试文件），lint 0 errors

## P33 播放书签（报告 §7.3 `VideoBookmarkEntity`）

`data/BookmarkStore.kt`
- `VideoBookmark(videoUri, positionMs, label, createdAt)` + `displayLabel` 自动回退时间戳
- `formatBookmarkTime()` → `1:05` / `2:03:04`
- `encodeBookmark/decodeBookmark` 行式存储，`|` 转义为 `%7C`
- `addBookmark()` 同位置 1s 内替换、`bookmarksFor()`、`trimBookmarks(每视频上限)`
- `Bookmarks` 持久化类 + MPV 播放页书签按钮（有书签时图标变黄）
- 单测 9 例

## P34 设置搜索（报告 §2.3「设置搜索」）

原设置页的 Search 按钮是 `onClick = {}` **空实现**，本期补上。
`data/SettingsSearch.kt`
- `SettingsEntry(group, title, subtitle, keywords)`
- `searchSettings()` 评分制：标题全等 0 / 前缀 1 / 包含 2 / 副标题 3 / 关键词 4
- `SETTINGS_INDEX` 收录 19 个设置项
- UI：点搜索展开输入框 + 实时匹配列表（无结果时提示）
- 单测 8 例

## P35 同名歌词发现 + 同步显示（报告 §12.3）

`data/SidecarLyrics.kt`
- `candidateNames()` 优先级 `.lrc` → `.qrc` → `.txt`
- `findFor()` 精确同名优先，再按语言后缀（`Song.zh.lrc`）取最短名
- `loadFor()` 读文件并解析；`parseAnyLyrics()` 自动判别 QRC/LRC
- `ui/components/LyricsView.kt`：当前行高亮 + 后两行灰显，按 positionMs 驱动
- `MusicScreen` 接入：切歌加载歌词、播放时 300ms 轮询位置
- `TrackItem` 新增 `filePath` 字段（来自 MediaStore `DATA`，带默认值不破坏构造）
- 单测 9 例

## P36 播放队列（报告 §12.2 `PlayList/PlayQueue`）

`data/PlayQueue.kt`
- `RepeatMode` OFF/ALL/ONE + `QueueState`
- `nextIndex/previousIndex/indexAfterCompletion` 处理越界、循环、单曲重复
- `startQueue()` / `shuffleOrder()`（当前曲目排在随机序首位，避免立刻重播）
- `enqueue()` 去重、`removeFromQueue()` 保持游标有效、`moveInQueue()` 拖拽重排
- 单测 13 例

## P37 边下边播 Range 代理纯逻辑（报告 §13 `LocalStreamProxy`）

`data/StreamProxy.kt`
- `parseRangeHeader()`：`bytes=0-` / `bytes=100-199` / `bytes=-500` 后缀 / 越界钳制
- `planRangeResponse()` → 206 + `Content-Range` 或 200 全量
- `waitForBytes()` 下载追帧等待（可中断、有超时）
- `guessMimeType()` / `servedBytes()`
- 单测 12 例

## 未做（明确标注，不假称完成）

| 项 | 原因 |
|---|---|
| 真实 HTTP 下载执行 + 前台通知 | 需网络 I/O 与 Service，未接 |
| Socket 监听循环（LocalStreamProxy 本体） | 纯逻辑层已就绪，socket 未接 |
| 在线弹幕（弹弹play）/ 字幕搜索四源 | 需第三方 appId/apiKey，**逆向报告里的密钥属破解凭据，不使用** |
| 离线 sherpa-onnx AI 字幕 | 需 99–640MB 模型与 onnxruntime native，未引入 |
| Google Cast / 16 种音乐小部件 / 私密文件夹 | 需 GMS / 大量资源 / 生物识别，未做 |

## 过程中修复的真实 bug

**弹幕时间窗方向反了**（见 P32 记录）：`positionMs..(positionMs + windowMs)` 是往未来看，
导致真机一条弹幕都不显示。已改为回看窗口 `(positionMs - windowMs)..positionMs`，
顶/底弹幕的 `±dwellMs` 同类错误一并修正，并抽成 `DanmakuParser.visibleAt()` + 2 个回归单测。
