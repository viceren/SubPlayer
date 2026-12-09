# 第十一期验收报告（P11：OpenList 网关 / DLNA 投屏）

- 日期：2026-12-09
- 被测包：`com.subplayer.app` v0.1.0 (debug)
- 设备：PNM-AN20（Android 16，Wi-Fi 192.168.101.11/24）
- 构建：`gradlew :app:assembleDebug --offline` → BUILD SUCCESSFUL

## 1. OpenList / AList 网关（✅ 完整真机验证）

新增 `OpenListClient`，接入 `RemoteAccess` 统一分发，UI 复用现有网络浏览页。

| 能力 | 实现 |
|---|---|
| 登录 | `POST /api/auth/login` → 缓存 token（按 服务地址+用户 键） |
| 浏览 | `POST /api/fs/list` + `Authorization`；401 时自动重登一次 |
| 播放 | `GET /d/<urlencoded path>` 直链，ExoPlayer 直接串流 |
| UI | 连接对话框 Kind 增加 OpenList，连接列表 Chip 显示 `OpenList` |

**测试拓扑**：`tools/alist_mock.py`（127.0.0.1:15244，账号 admin/admin123），
`adb reverse tcp:15244`。先用 curl 验证三个接口（登录返回 token、list 返回 content、
/d/ 直链支持 Range 206），再上真机。

| 步骤 | 结果 | 证据 |
|---|---|---|
| 连接出现在列表并标 `OpenList` | ✅ | `ol01-connection.png` / `ol01.xml` |
| 打开 → 目录列举（含中文目录名） | ✅ 子目录 / remote_test.mp4 22.9MB / .srt | `ol02-browse.png` / `ol02.xml` |
| 点播 → 串流 | ✅ `1/1 • remote_test.mp4` 00:06/00:10 | `ol03-play.png` / `ol03.xml` |

## 2. DLNA 投屏（部分验证）

新增 `DlnaClient`（零依赖，纯 Socket + HttpURLConnection）与 `CastSheet` 投屏面板，
播放器工具栏「Cast」按钮唤出。

实现链路：
1. **SSDP 发现**：向 239.255.255.250:1900 发 `M-SEARCH`（ST=MediaRenderer:1），
   收 `LOCATION` 头去重。
2. **解析描述**：GET description.xml，正则取 `friendlyName` / `controlURL` / `UDN`；
   `controlURL` 支持绝对地址与相对地址（相对时按 description 的 authority 拼）。
3. **投屏控制**：`SOAPACTION: urn:schemas-upnp-org:service:AVTransport:1#X`
   发 `Play`（首次失败则先 `SetAVTransportURI` 再 `Play`），另含 `Pause`/`Stop`；
   附带 DIDL-Lite metadata。

**验证情况**：

| 项 | 结果 | 说明 |
|---|---|---|
| 投屏面板唤起 | ✅ 显示「投屏到」标题与扫描态 | 真机 `cast01.xml` |
| 无设备时空态 | ✅ 「未发现可投屏设备」+「请确认手机与电视/盒子在同一 Wi-Fi」 | 真机 |
| SSDP 发现链路 | ✅ PC 侧探针命中 mock 渲染器：`name=Mock DLNA TV control=/AVTransport/control` | `tools/verify_dlna_discovery.py` |
| SOAP 控制端点 | ✅ mock 返回 200，服务端日志记录 `SOAP Play` | mock 日志 |
| **手机→渲染器端到端投屏** | ❌ **未验证** | 见下 |

**为什么手机端到端没验成**：PC 以太网是 `192.168.19.174/24`，手机 Wi-Fi 是
`192.168.101.11/24`，**不同网段**。SSDP 是链路本地组播（TTL=1），跨网段不转发，
`adb reverse` 也只能转发 TCP、转不了 UDP 组播。mock 渲染器日志里能看到局域网其他机器
（192.168.19.x）的 M-SEARCH，但始终没有手机（192.168.101.11）的——与网段隔离的判断一致。

要让 DLNA 真正跑通端到端，需要满足其一：
- 手机与 PC 接同一 Wi-Fi/路由器网段（再跑 `tools/dlna_renderer.py`）；
- 或局域网内有一台真实电视/盒子/音箱开启 DLNA 投屏。

## 3. 本轮新增/修改

- `data/OpenListClient.kt`（新）
- `data/DlnaClient.kt`（新）
- `ui/components/CastSheet.kt`（新）
- `data/RemoteStore.kt`（Kind 加 OPENLIST）
- `data/SmbClient.kt`（RemoteAccess 分发）
- `ui/screens/NetworkScreens.kt`（Chip/对话框加 OpenList）
- `ui/screens/PlayerScreen.kt`（Cast 按钮 + 投屏面板）
- `tools/alist_mock.py`、`tools/dlna_renderer.py`、`tools/verify_dlna_discovery.py`（新，测试用）

## 4. 状态

| 需求项 | 状态 |
|---|---|
| FTP | ✅ P10 完成 |
| IPTV/M3U | ✅ P10 完成 |
| 弹幕 | ✅ P10 完成 |
| OpenList 网关 | ✅ 本轮完成（mock 验证） |
| DLNA 投屏 | ⚠️ 代码完成，发现链路已验证，端到端受网段限制未验 |
| MPV 双内核 / HDR / Anime4K / MEMC | ⬜ 待做（需 NDK native + GPU shader） |
| AI 实时字幕 | ⬜ 待做（需 ASR 模型） |
| PRO 内购与云同步 | ⬜ 待做（需支付资质与账号后端） |
