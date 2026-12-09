# 第十二期验收报告（P12：云同步）

- 日期：2026-12-09
- 被测包：`com.subplayer.app` v0.1.0 (debug)
- 设备：PNM-AN20（Android 16）
- 构建：`gradlew :app:assembleDebug --offline` → BUILD SUCCESSFUL

## 1. 设计：为什么用 WebDAV 做同步后端

需求里写的是「云同步」，但没有指定服务端。与其自建账号体系，不如把同步文档放进
**用户已有的 WebDAV 空间**（NAS / AList / Nextcloud 都可以）——零后端、零注册、
复用已经验证过的 WebDAV 客户端。文档固定为 `subplayer/sync.json`。

## 2. 实现

| 组成 | 说明 |
|---|---|
| `PlaybackPrefs`（重构） | 断点从「按 hashCode 的 pref key」改成**一张 JSON 表**（URI → pos/dur）。原方案的 hash key 换设备就失效，无法同步。顺带加了 500 条上限与淘汰。 |
| `SettingsStore.exportTo/importFrom` | 主题、排序、续播、自动字幕四项进出 JSON |
| `CloudSync` | `MKCOL subplayer/`（忽略已存在）→ `PUT sync.json`；下载走 `GET`，404 提示「云端还没有同步数据」 |
| 合并策略 | 进度按「取较大值」合并，避免两台设备互相回退 |
| `SyncScreen` | 选择同步目标（仅列 WebDAV 连接）、上传/下载按钮、自动同步开关、上次同步时间、结果提示 |

## 3. 实测（真机 + WebDAV mock）

测试拓扑：`tools/webdav_server.py`（本轮为其补上 **PUT / MKCOL / DELETE** 支持），
`adb reverse tcp:18080`。

| 步骤 | 结果 | 证据 |
|---|---|---|
| 播放视频产生断点 | ✅ `media/197` pos=4622 dur=10072 | prefs |
| 云同步页面打开、目标选择 | ✅ 显示「同步用WebDAV」、按钮、上次同步 | `sync01-screen.png` |
| 点「上传」 | ✅ UI 提示「已上传到 http://127.0.0.1:18080/」，时间更新 | `sync02-uploaded.png` |
| 服务端文件内容 | ✅ `{"version":1,"settings":{"themeMode":"DARK","videoSort":"NAME","resumeEnabled":false,"autoSubtitleEnabled":false},"positions":{"...197":{"pos":4622,"dur":10072}}}` | 见下 |
| 把本地改成 LIGHT/SIZE/true/true 并清空进度 | ✅ | prefs |
| 点「下载」 | ✅ 提示「已下载并合并（云端更新于 12-09 17:28）」 | `sync06-after-download.png` |
| 本地设置恢复 | ✅ DARK / NAME / false / false | prefs |
| 断点恢复 | ✅ pos=4622 dur=10072 回来了 | prefs |
| **界面实时生效** | ✅ 截图主色 250,248,254（浅色）→ 18,18,25（深色） | `sync05` vs `sync06` |

服务端实际内容：
```json
{"version":1,"updatedAt":1796808506266,
 "settings":{"themeMode":"DARK","videoSort":"NAME","resumeEnabled":false,"autoSubtitleEnabled":false},
 "positions":{"content://media/external/video/media/197":{"pos":4622,"dur":10072}}}
```

## 4. 本轮修掉的缺陷

**下载后界面不刷新**：`CloudSync` 内部自己 `new SettingsStore(context)`，改的是另一份
内存状态，prefs 落盘了但 App 正在用的实例没变，主题要重启才生效。
改为由 `SyncScreen(settings = ...)` 注入 App 的活实例后，下载完成界面立即重绘
（截图对比：浅色 → 深色）。

## 5. 已知限制

1. 只同步**设置 + 断点**，不同步收藏/播放列表（这两者还没有数据模型）。
2. 没有冲突检测与版本号协商：合并策略是「进度取大、设置后写覆盖」。
3. 「自动同步」开关只存了偏好，**启动时自动拉取尚未接线**（需要时的下一步）。
4. 文档是明文 JSON，WebDAV 端权限自行负责。
5. 单文件全量上传，进度条目多时会传整份（500 条上限下体积仍很小）。

## 6. 进度总览

| 需求项 | 状态 |
|---|---|
| FTP / IPTV-M3U / 弹幕 | ✅ P10 |
| OpenList 网关 | ✅ P11 |
| DLNA 投屏 | ⚠️ 代码完成，端到端受网段限制（P11） |
| **云同步** | ✅ **本轮完成（真机验证）** |
| PRO 内购 | ⬜ 需 Play Console 商品与支付资质，无法离线验证 |
| MPV 双内核 / HDR / Anime4K / MEMC | ⬜ 需 NDK + libmpv prebuilt + GPU shader |
| AI 实时字幕 | ⬜ 需 ASR 模型（体积/授权） |
