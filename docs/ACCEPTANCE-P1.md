# 第一期验收报告（P1：L1 还原 + L2 基本可用）

- 日期：2026-12-08
- 被测包：`com.subplayer.app` v0.1.0 (debug)，APK 21.9 MB
- 设备：PNM-AN20，2172×2352 @480dpi，Android 16
- 构建：`gradlew :app:assembleDebug` → BUILD SUCCESSFUL
- 安装：`adb install -r` → Success，冷启动无崩溃（logcat 无 AndroidRuntime 异常）

## 1. 逐屏对比

| 屏 | 原件证据 | 复刻证据 | 结论 |
|---|---|---|---|
| 首页 | `n001-home.png` | `s002-home.png`, `s003-home.png` | 通过：标题/四个顶栏图标/文件夹卡片(名称+父路径+2 胶囊)/侧栏五项/FAB 位置一致 |
| 文件列表 | `n010-filelist.png` | `s004-filelist.png` | 通过：真实缩略图、时长角标、大小胶囊、行高一致 |
| 播放页 | `n012-player-controls.png` | `s005-player.png` | 通过：顶部 `n/总数 • 文件名`、时间码、进度条、中央三个传输键、底部工具条 |
| 本地音乐 | `n006`（原件音乐页） | `s006-music.png` | 通过：六个 tab + 下划线选中态 + 空态 + 底部迷你条 |
| 本地网络 | `n003-rail1316.png` | `s007-network.png` | 通过：空态图标/标题/说明/添加按钮 |
| 媒体服务器 | `n004/n005` | `s008-server.png` | 通过：紫色 logo 块、标题、副标题、连接设置表单、Plex 按钮 |
| 我的 | `n008-profile.png` | `s009-profile.png` | 通过：用户区、三个快捷入口、最近播放横滑、播放列表、壁纸/设置/关于 |
| 设置 | `n007-settings.png` | `s010-settings.png` | 通过：PRO/界面与外观/播放与控制三组、图标块+标题+副标题+箭头 |

## 2. 效果级验收（不是像素级）

| 项 | 方法 | 结果 |
|---|---|---|
| 真实媒体扫描 | `MediaStore.Video` 查询 EXTERNAL volume | 15 个视频 / 1.0 GB，与原件首页数字**完全一致** |
| 真实播放 | ExoPlayer 播放 `VID_20240610_185321.mp4` | ✅ 画面正常渲染，进度 00:03 / 00:10 递增 |
| 权限流程 | 首次启动请求 `READ_MEDIA_VIDEO` | ✅ 已生效（`pm grant` 后列表有数据） |
| 画面适配 | `onVideoSizeChanged` → aspectRatio letterbox | ✅ 已修（P1 内回归一次） |
| 系统栏避让 | statusBarsPadding / navigationBarsPadding | ✅ 已修（播放页底部工具条不再被遮挡） |
| 崩溃率 | 冷启动 + 5 页切换 + 进出播放页 | 0 次崩溃 |

## 3. 与原件的差异（必须明说）

1. 播放内核不同（Media3 vs MPV+Exo 双内核），不支持 ISO/HDR/超分/补帧。
2. 侧栏 5 个图标为 Material 近似图标，非原版自绘图标。
3. 顶栏图标原版 4 个（含盾牌/隐私），已对齐；但点击均为占位。
4. 播放页底部工具条只渲染 9 个占位图标（原版 15 个），无功能。
5. 页面切换无转场动画。
6. 「我的」页最近播放取前 4 条库内视频，尚未做真实播放历史。

## 4. 下一步（P2 起）

外挂字幕加载 → 音轨/字幕轨选择 → 播放进度记忆 → SMB/WebDAV 真实连接。
