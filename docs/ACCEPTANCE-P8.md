# 第八期验收报告（P8：专辑封面）

- 日期：2026-12-09
- 被测包：`com.subplayer.app` v0.1.0 (debug)
- 设备：PNM-AN20（Android 16）
- 构建：`gradlew :app:assembleDebug` → BUILD SUCCESSFUL

## 1. 实现

`AlbumArt` 组件（`ui/components/AlbumArt.kt`）加载专辑封面，双路径回退：

1. **MediaStore albumart URI**：`content://media/external/audio/albumart/<albumId>`，
   用 `ContentResolver.loadThumbnail()` 拿缩略图。
2. **内嵌封面兜底**：scoped storage 下 albumart URI 经常拿不到图（实测就是如此），
   改用 `MediaMetadataRetriever.setDataSource(context, trackUri).embeddedPicture`，
   再 `BitmapFactory` 按目标尺寸降采样。这是真正让封面显示出来的路径。

无封面时用音符图标 + `#DDE3F0` 占位块。接入三个位置：
- 歌曲列表每行左侧 44dp 圆角封面
- 专辑 tab 每组 48dp 封面
- 迷你播放条左侧 40dp 圆形封面

## 2. 实测（像素分析，因当前模型无法读图）

测试数据：给「夜行列车」两张 MP3 用 ffmpeg 内嵌了自制渐变封面（紫色系），
「海边的房间」保持无封面作为对照。

| 位置 | 分析 | 结果 |
|---|---|---|
| 专辑1「夜行列车」图标区 | 紫色像素 55.9%，占位符 0% | ✅ 封面成功渲染 |
| 专辑2「海边的房间」图标区 | 紫色 0%，占位符 57.4% | ✅ 无封面时正确回退占位符 |
| 歌曲列表第 1 行 | 有封面缩略图 | ✅ |

证据：`art05-songs.png`、`art06-albums.png`（截图为 2172×2352 真机原始分辨率）

> 期间踩坑：第一次截图时设备息屏，全黑（像素全 0,0,0）；唤醒后重新采集才拿到有效画面。
> 这提醒后续自动化截图前要确认 `mWakefulness=Awake` 且焦点在目标 App。

## 3. 已知限制

1. **后台播放仍未做**：`media3-session` 未缓存在本地 Gradle 缓存，联网拉取需要十几分钟，
   本期优先做了无新依赖、可见的专辑封面。后台播放（MediaSessionService + 通知栏/锁屏控制）
   留到下一期。
2. 专辑封面按「每首曲目」读取内嵌图，同一专辑不同曲目封面不一致时取该分组第一首。
3. `loadThumbnail` 在主线程之外执行（`Dispatchers.IO`），但 `produceState` 的 key 只有
   albumId + trackUri，切换分组时会重读。

## 4. 下一步

P9：后台播放（拉取 media3-session 依赖，接 MediaSessionService + 通知栏控制），
之后进入最终收口：把 `SPEC.md` §7 的已知限制逐条标注「做到 / 做不到」，产出总体验收报告。
