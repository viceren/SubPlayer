# 第十期验收报告（P10：FTP / IPTV-M3U / 弹幕）

- 日期：2026-12-09
- 被测包：`com.subplayer.app` v0.1.0 (debug)
- 设备：PNM-AN20（Android 16）
- 构建：`gradlew :app:assembleDebug --offline` → BUILD SUCCESSFUL

## 1. FTP（`commons-net` 3.13.0）

由 ftp-agent 实现，`FtpClient` + `FtpBridge` + `RemoteAccess` 分发 + UI 连接对话框/Chip。
支持 `ftp://host:port`（默认 21）与 `ftps://`（显式 AUTH TLS / 隐式 990），
空用户名走匿名登录；二进制 + 被动模式；本地回环 HTTP 桥支持 Range（可拖动）。

**测试拓扑**：`tools/ftp_server.py`（pyftpdlib，127.0.0.1:2121），
`adb reverse tcp:2121` + 被动端口 30000–30100 共 101 个端口反代到设备。

| 项 | 结果 | 证据 |
|---|---|---|
| 连接列表中显示 FTP | ✅ 名称「本地FTP」、Chip「FTP」 | `ftp04.xml` |
| 目录列举 | ✅ remote_test.mp4 22.9MB / .srt 203B / 子目录 | `ftp06.xml` |
| 串流播放 | ✅ `1/1 • remote_test.mp4` 00:07/00:10 | `ftp07-play.png` |

修掉：commons-net 默认 ISO-8859-1 导致中文目录名乱码 → `setControlEncoding("UTF-8")`。

> 注意：FTP 被动模式端口范围大，真机通过 `adb reverse` 调试需批量反代 101 个端口；
> 局域网真实 NAS 不会有这个限制。

## 2. IPTV / M3U

新增第 6 个侧栏 tab「IPTV」（`/` 视频 / 音乐 / 网络 / 媒体库 / IPTV / 我的）。
`M3uParser` 解析 `#EXTINF` 的 tvg-name / group-title / tvg-logo；
`ChannelStore` 持久化导入的列表；支持频道名与分组搜索、本地文件导入。

**测试注入**（避开 ROM 输入法把 `.` 变 `。` 的问题）：直接把测试 M3U 写进
`shared_prefs/iptv_channels.xml`。服务器仍是 WebDAV mock（127.0.0.1:18080）。

| 项 | 结果 | 证据 |
|---|---|---|
| 空态「导入 M3U」 | ✅ | `iptv01-empty.png` |
| 3 个频道 + 央视/本地分组正确解析显示 | ✅ | `iptv09-channels.png` |
| 点频道播放 | ✅ `1/1 • 测试频道1` | `iptv10-play.png` |

修掉：LazyColumn 用频道 URL 作 key，测试列表三个频道指向同一 URL 导致
`Key ... was already used` 崩溃（连续 3 次 FATAL）→ 改用 index 作 key。

## 3. 弹幕

- `DanmakuParser`：解析 B 站 XML（`<d p="time,..">text</d>`）与简单 JSON 数组，
  取时间/文本/颜色。
- `DanmakuOverlay`：按播放位置取 6 秒窗口内的弹幕，分 5 条泳道从右向左漂移；
  播放器工具条新增「Danmaku」显隐切换按钮。
- 自动加载：播放时按视频同名词干找 `同名.xml` / `同名.json` / `danmaku.xml`。

| 项 | 结果 | 证据 |
|---|---|---|
| 解析同目录 XML | ✅ 日志 `danmaku parsed count=3` | 正文 |
| 渲染 | ✅ UI 树出现「第二条弹幕：测试」「第三条弹幕：完成」 | `dm04-rendered.png`, `dm04.xml` |
| 位置合理 | ✅ x≈1398-1842，在屏幕内从右向左 | `dm04.xml` |

修掉：初版偏移 1000dp 远超屏幕宽度（约 452dp），弹幕一直在屏幕外 → 改为 460→-440dp 漂移。

## 4. 本轮新增/修改文件

- `data/FtpClient.kt`（新，含 FtpBridge）
- `data/M3uParser.kt`（新，含 ChannelStore）
- `data/DanmakuParser.kt`（新）
- `ui/components/DanmakuOverlay.kt`（新）
- `ui/screens/IptvScreen.kt`（新）
- `ui/SubPlayerApp.kt`（新增 IPTV tab 与路由）
- `ui/screens/PlayerScreen.kt`（弹幕加载/渲染/开关）
- `data/RemoteStore.kt`、`data/SmbClient.kt`（RemoteAccess）、`ui/screens/NetworkScreens.kt`
- `app/build.gradle.kts`、`gradle/libs.versions.toml`、`AndroidManifest.xml`
- `tools/ftp_server.py`（新，仅测试用）

## 5. 本轮约束与后续

仍明确未做：**MPV 双内核**（需 native SO 与 NDK 交叉编译）、**4K/HDR/杜比视界/Anime4K/MEMC**
（需 GPU shader / 专用解码器）、**AI 实时字幕**（需 ASR 模型，体积与授权限制）、
**OpenList 网关**（需服务端部署）、**DLNA 投屏**（需 media3-cast + 局域网设备）、
**PRO 内购与云同步**（需支付资质与后端账号体系）。这些不是客户端能凭空补出来的，
需要外部依赖/授权/服务端，下一轮择可做部分继续。
