# 第四期验收报告（P4a：远程字幕挂载）

- 日期：2026-12-08
- 被测包：`com.subplayer.app` v0.1.0 (debug)
- 设备：PNM-AN20（Android 16）
- 构建：`gradlew :app:assembleDebug` → BUILD SUCCESSFUL

## 1. 解决的问题

P3 之后，网络播放能出画面但没有字幕：同名自动加载只覆盖本地文件（走 `File` 路径），
远程目录里的 `.srt` 虽然能在列表里看到，点开却不会被挂载。

## 2. 实现

- 目录列举后，为每个可播文件在同目录里找**同名词干**的字幕条目：
  `Movie.srt`、`Movie.zh.srt` 都能匹配 `Movie.mp4`（大小写不敏感，多候选取名字最短的）。
- 字幕地址复用后端：
  - WebDAV → 直接是 `base + href`，播放器的 `DefaultHttpDataSource` 已带 `Authorization`，字幕请求自动复用；
  - SMB → 走同一个本地回环桥 `/s/<uuid>/<name>`，由桥从共享里读出字节。
- `PlayerScreen` 新增 `remoteSubtitles: Map<videoUri, subtitleUrl>`，优先级：
  **手动选择 > 远程同名 > 本地同名**。
- 进入本地目录播放时清空该映射，避免串到上一次的远程字幕。

## 3. 实测

| 后端 | 结果 | 证据 |
|---|---|---|
| WebDAV | ✅ 起播 00:01 显示「SubPlayer 自动加载字幕：第一句」 | `dav01-subtitle.png` |
| SMB | ✅ 起播 00:01 显示同一条字幕 | `smb10-subtitle.png` |

两端都是真机截图，播放进度、画面、字幕同时存在；进程存活（`ps` 可见 `com.subplayer.app`）。

## 4. 已知限制

1. 只按**词干匹配**，不解析语言标签优先级（`Movie.zh.srt` 和 `Movie.en.srt` 同存时取名字短的，
   不会按系统语言挑选）。
2. 只找同目录，不递归子目录。
3. 远程 ASS/SSA 仍受 Media3 解析能力限制（无卡拉 OK / 绘图指令）。
4. 远程字幕不会记住"上次选的是哪条"。

## 5. 下一步（P4b）

媒体服务器：Jellyfin / Emby 的 `AuthenticateByName` 登录、`/Users/{id}/Items` 浏览、
`/Videos/{id}/stream?static=true` 直连播放；并把 `ServerScreen` 从静态表单改成真实连接。
