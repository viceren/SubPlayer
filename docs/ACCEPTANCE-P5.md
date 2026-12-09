# 第五期验收报告（P5：本地音乐库）

- 日期：2026-12-08
- 被测包：`com.subplayer.app` v0.1.0 (debug)
- 设备：PNM-AN20（Android 16）
- 构建：`gradlew :app:assembleDebug` → BUILD SUCCESSFUL

## 1. 实现

- `AudioRepository`：查询 `MediaStore.Audio.Media`（`IS_MUSIC != 0` 且时长 > 5s），
  取 title/artist/album/albumId/duration/DATA；流派走 `Audio.Genres` + `Genres.Members`
  两张表按 audio id 合并（MediaStore 没有直接挂在 audio 行上的流派列）。
- 分组在 `AudioRepository.companion`：专辑按 albumId、歌手/流派/文件夹按名称分组。
- `MusicPlaybackState`：会话级 ExoPlayer，持有播放队列，供曲库列表与迷你播放条共用。
  放在 `SubPlayerApp` 里 `remember`，所以切侧栏 Tab 不会中断播放；视频播放仍用 `PlayerScreen`
  自己的播放器，两者互不干扰。
- 权限从「只申请 `READ_MEDIA_VIDEO`」改成**同时申请 `READ_MEDIA_AUDIO`**
  （否则音频查询返回空——这是本期发现的必要修复）。

## 2. 实测（4 首带标签的测试 MP3：2 张专辑 / 2 位歌手 / 2 种流派）

| 项 | 结果 | 证据 |
|---|---|---|
| 歌曲列表（标题/艺人·专辑/时长） | ✅ 4 首正确 | `mu02-songs.png` |
| 专辑 tab | ✅ 夜行列车 2 首、海边的房间 2 首 | `mu04-albums` |
| 歌手 tab | ✅ 霓虹乐队、木吉他 | `mu05-artists` |
| 流派 tab | ✅ 摇滚 2 首、民谣 2 首 | `mu08-genres` |
| 文件夹 tab | ✅ Music 2 首、夜行 2 首 | `mu10` |
| 列表 tab | ✅ 空态「还没有播放列表」 | — |
| 点歌播放 | ✅ 迷你条显示「城市之光 / 霓虹乐队」，图标变暂停 | `mu03-playing.png` |
| 下一首 | ✅ 迷你条切到「末班车」 | `mu11-miniplayer.png` |
| 暂停/续播 | ✅ 图标从暂停变播放三角形 | `mu11-miniplayer.png` |
| 播放中行高亮 | ✅ 该曲图标块变淡紫、标题变深紫 | `mu11-miniplayer.png` |

## 3. 本轮修复的缺陷

1. **音乐库永远是空的**：只申请了 `READ_MEDIA_VIDEO`，没有 `READ_MEDIA_AUDIO`。
   改为 `RequestMultiplePermissions` 同时申请视频与音频权限。
2. **文件夹 tab 标题空白**：`DATA` 路径以 `/` 结尾时 `substringAfterLast('/')` 得空串。
   改为先 `trimEnd('/')` 再取末段，并兜底「未知文件夹」。

## 4. 已知限制

1. **无后台播放**：没有 `MediaSessionService` + 前台通知，退到后台/锁屏会被系统暂停。
2. **无锁屏/通知控制**：`MediaSession` 未接入。
3. **专辑封面未做**：目前用统一的音符图标块，没读 `MediaStore.Audio.Albums` 的封面。
4. **列表（播放列表）功能未实现**：只有空态。
5. **无搜索/排序**：顶栏搜索与排序仍是占位。
6. 流派依赖 MediaStore 索引；不写 ID3 的文件会落进「未知流派」。
7. 测试数据的目录名被 `adb push` 中文路径截断（`夜行列车` → `夜行`，另一张专辑落到 `Music/` 根），
   属推送工具问题，不是应用缺陷——截图里的 `Music` / `夜行` 分组因此看起来不整齐。

## 5. 下一步（P6）

设置项落地（语言/深色模式/手势/播放器布局）+ 搜索与排序；之后补后台播放（MediaSessionService）
与专辑封面，才算把音乐这条链路做到 L3。
