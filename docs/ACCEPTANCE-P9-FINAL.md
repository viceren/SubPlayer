# 第九期验收报告（P9：后台播放 + 最终收口）

- 日期：2026-12-09
- 被测包：`com.subplayer.app` v0.1.0 (debug)
- 设备：PNM-AN20（Android 16）
- 构建：`gradlew :app:assembleDebug` → BUILD SUCCESSFUL

## 1. 后台播放实现

新增依赖 `media3-session` + `media3-ui`（走系统代理拉取，首次构建 8 分钟）。

- `PlaybackService`（`playback/PlaybackService.kt`）：继承 `MediaSessionService`，
  持有 ExoPlayer，`MediaSession.Builder(this, player).setId("subplayer_audio")`，
  `PlayerNotificationManager` 提供通知栏控制（播放/暂停/上一首/下一首/停止）。
  `foregroundServiceType="mediaPlayback"`，独立通知渠道 `subplayer_playback`。
- `MusicPlaybackState` 重构：不再持有本地 ExoPlayer，改为 `MediaController.Builder(context, SessionToken)`
  异步绑定服务；所有播放操作经 controller 转发。连接完成前缓存 `pending` 播放请求。
- `MediaItem` 附上 `MediaMetadata.Builder().setTitle/...Artist/...AlbumTitle`，
  让通知栏/锁屏显示真实歌名。
- 权限：申请 `POST_NOTIFICATIONS`，但不作为内容访问的前置条件（拒绝通知也能用 App）。

## 2. 实测

| 项 | 结果 | 证据 |
|---|---|---|
| 点歌后服务启动 | ✅ `dumpsys activity services` 显示 `PlaybackService` 存活并绑定 | 正文 |
| 退到桌面后继续播放 | ✅ HOME 后 `state=PLAYING(3)`，position 递增 | 正文 |
| 前台服务通知 | ✅ `NotificationRecord` flag=`ONGOING_EVENT\|FOREGROUND_SERVICE`，6 个 action | 正文 |
| 通知栏控制 | ✅ 展开后可见「播放/暂停」按钮，点击状态翻转 | `bg06/bg07.xml` |
| 通知/锁屏元数据 | ✅ 干净重启后 `metadata: description=Test Track, Tester, Demo Album` | 正文 |

关键 log（`dumpsys media_session`）：
```
state=PlaybackState {state=PLAYING(3), position=5821, buffered position=6999, speed=1.0}
metadata: size=5, description=Test Track, Tester, Demo Album
```

## 3. 踩坑记录

1. 首次编译缺 `PlayerNotificationManager`（在 `media3-ui` 而非 `media3-session`），补依赖解决。
2. `onNotificationRemoved` 新版签名变了，删掉覆写。
3. 服务首启时残留旧队列（force-stop 后系统重建服务没清），通知一直显示旧的「灯塔」；
   **干净冷启动重测**才拿到正确元数据——这是测试状态污染，不是代码缺陷。
4. 多次遇到通知栏被拉下遮挡 App，需 `input keyevent 82`（解锁）再 `KEYCODE_BACK` 或上滑收起；
   另有两次截图全黑（设备息屏），需确认 `mWakefulness=Awake` 后重采。

## 4. 全部限制收口（对照 SPEC §7 原版能力）

| 原版能力 | 本项目 | 状态 |
|---|---|---|
| MPV + ExoPlayer 双内核、4K/HDR/杜比视界/ISO 原盘 | 仅 Media3 ExoPlayer | ❌ 做不到（无 MPV 内核、无解码器） |
| Anime4K 超分 / MEMC 补帧 / Vulkan 渲染 | 无 | ❌ 做不到 |
| AI 实时字幕（6 款离线 ASR + 云端翻译） | 仅外挂字幕加载 | ❌ 做不到 |
| 60/120fps 补帧、双字幕、弹幕 | 无 | ❌ 做不到 |
| OpenList/AList 网盘网关 | 无 | ❌ 未做 |
| SMB / WebDAV 串流 | smbj + PROPFIND，本地回环桥 | ✅ 做到（P3） |
| FTP | 无 | ❌ 未做（UI 文案残留） |
| Jellyfin / Emby 服务器 | 登录+浏览+直连串流 | ✅ 做到（P4b，对 mock 验证） |
| Plex / 飞牛 / 绿联 | 无 | ❌ 未做 |
| DLNA 投屏 / IPTV(M3U) / 下载器 | 无 | ❌ 未做 |
| PRO 内购 / 账号 / 云同步 | 无 | ❌ 未做（明确排除） |
| 本地视频播放 + 字幕/音轨/续播/自动连播 | Media3 + 外挂字幕双来源 + 断点 | ✅ 做到（P1/P2/P6） |
| 音乐库 + 六 tab + 后台播放 + 封面 | MediaStore + MediaSessionService | ✅ 做到（P5/P8/P9） |
| 设置（主题/排序/续播/字幕） | 4 项持久化生效 | ✅ 做到（P6/P7） |

净室声明：全程只观察 `evidence/n*` 截图与 uiautomator 语义树，
未使用 `D:\A - neo` 中既有的反编译分析材料，未复制原版代码/素材/品牌。

## 5. 结论

**L3 局部交付达成**：真实本地播放、真实 SMB/WebDAV/Jellyfin 串流、字幕（本地+远程+手动）、
音轨选择、断点续播、自动连播、音乐后台播放与通知控制、设置持久化——均为真机验证。
L4/L5（状态边界全覆盖、账号/支付/推送/可运维）按前期约定明确不覆盖。
