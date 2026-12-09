# 第三期验收报告（P3：WebDAV / SMB 真实连接与串流）

- 日期：2026-12-08
- 被测包：`com.subplayer.app` v0.1.0 (debug)
- 设备：PNM-AN20（Android 16）
- 构建：`gradlew :app:assembleDebug` → BUILD SUCCESSFUL

## 1. 测试拓扑

设备只有移动网络，无法直连 PC 的局域网地址，因此用 `adb reverse` 把服务端映射到设备本机：

```
adb reverse tcp:18080 tcp:18080     # WebDAV  → 127.0.0.1:18080
adb reverse tcp:1445  tcp:1445      # SMB     → 127.0.0.1:1445
```

- WebDAV 服务端：`tools/webdav_server.py`（自写，支持 OPTIONS/PROPFIND Depth:0|1/GET+Range/HEAD + Basic 认证）
- SMB 服务端：impacket `smbserver.py -smb2support -username test -password test123 -port 1445 share <dir>`
- 测试媒体：从设备拉取的真实 22.9 MB MP4 + 同名 SRT，放在 `testdata/dav/`

## 2. 实测结果

| 项 | 方式 | 结果 |
|---|---|---|
| WebDAV 目录列举 | `PROPFIND Depth:1` + Basic 认证 | ✅ 返回 子目录 / remote_test.mp4(22.9 MB) / remote_test.srt(203 B)，中文目录名正常 |
| WebDAV 串流播放 | ExoPlayer + `DefaultHttpDataSource` 注入 Authorization | ✅ 播放到 00:06/00:10，画面正常 |
| SMB 目录列举 | smbj `DiskShare.list` | ✅ 同一份列表，中文目录名正常 |
| SMB 串流播放 | 应用内 127.0.0.1 HTTP 桥接（Range 支持） | ✅ 播放到 00:04/00:10，画面正常 |
| SMB 拖动寻道 | 拖动进度条到片尾 | ✅ 位置跳到 00:10，进程存活（Range 生效） |
| 连接持久化 | 保存/删除/重启后仍在 | ✅ 首页「本地网络」列出两条连接（WebDAV/SMB 带类型标签） |

证据：`net13-connections.png`、`net14-browse.png`、`net15-stream-play.png`、
`smb02-browse.png`、`smb08-play.png`、`smb09-seek.png`

## 3. 本轮修复的缺陷

1. **SMB 桥接被播放器断开就打崩进程**：`java.net.SocketException: Broken pipe`
   （`SmbBridge.handle` 无保护）。现在每个连接都在 `runCatching` 内处理，异常只终止该连接。
2. **字幕文件被当成视频**：远程目录里 `.srt` 也计入可播列表，标题出现 `1/2`。
   已按扩展名白名单过滤（mp4/mkv/avi/ts/mov/flv/webm/m4v/mpg/mpeg/wmv/iso/rmvb）。

## 4. 实现要点

- `RemoteAccess` 统一分发：`list()` / `playUrl()` / `headers()`，按连接类型走 WebDAV 或 SMB。
- WebDAV 用 OkHttp 发 `PROPFIND`（`HttpURLConnection` 不允许自定义方法），
  `XmlPullParser` 解析 `multistream`；`href` 保留 URL 编码形式用于拼播放地址，显示名优先取 `displayname`。
- SMB 不能直接给播放器 URL，`SmbBridge` 在 `127.0.0.1` 起一个单文件 HTTP 服务：
  `/s/<uuid>/<filename>`，每个请求重新建立 SMB 会话并 `skip` 到 Range 起点，实现可寻址。

## 5. 已知限制

1. **凭据明文存储**：连接的用户名/密码存在 `SharedPreferences` 明文，未接 `EncryptedSharedPreferences`
   （原版同样在本地存，但这是安全欠账，L4 再处理）。
2. **SMB 每个 HTTP 请求重开会话**：功能正确但首次起播比 WebDAV 慢；未做连接池。
3. **地址必须带共享名**：`smb://host:445/share`，未做共享枚举（`session.shareList` 未接 UI）。
4. **SMB1 不支持**：smbj 仅 SMB2/3，老 NAS 需服务端升级。
5. **FTP 未实现**：UI 文案仍写 "SMB、FTP 或 WebDAV"，FTP 属欠账。
6. **远程字幕**：远程目录里的 `.srt` 只能看到、不能自动挂载（同名自动加载目前只覆盖本地文件）。
7. **无传输进度/错误重试 UI**：网络中断只表现为播放停止。

## 6. 下一步

P4：远程字幕挂载（把同目录 `.srt` 通过桥接喂给播放器）+ 媒体服务器（Jellyfin/Emby）；
另需补 P5 音乐库、P6 设置项落地。
