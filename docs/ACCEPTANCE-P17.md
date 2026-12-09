# 第十七期验收报告（P17：投屏局域网桥 + 双引擎统一）

- 日期：2026-12-09
- 被测包：`com.subplayer.app` v0.1.0 (debug)
- 设备：PNM-AN20（Android 16，Wi-Fi 192.168.101.11/24）
- 构建：`gradlew :app:assembleDebug --offline` → BUILD SUCCESSFUL

## 1. 目标

投屏此前只做到「SSDP 发现 + SOAP 控制」，但 **Media3 页直接把 `content://` 交给投屏设备**
（设备读不到私有存储），MPV 页则完全没接投屏。本期补上「本地文件 → 局域网 HTTP」的桥。

## 2. 实现：`LocalMediaServer`

新增 `data/LocalMediaServer.kt`：在手机局域网地址上起一个 HTTP 服务（0.0.0.0 随机端口），
把本地文件注册成 `/m/<uuid>/<name>` 并返回 LAN URL；支持 **HTTP Range（206）**，
这是投屏设备拖动进度所必需的。

```
publish(file, name) -> http://<LAN-IP>:<port>/m/<uuid>/<name>
```

- `lanAddress()`：从网卡取 192.168.x / 10.x / 172.x 的 IPv4
- 按「打开投屏面板时发布一次」避免重组重复注册
- 两个引擎共用：MPV 页与 Media3 页都接入了桥

## 3. 实测

| 项 | 结果 | 证据 |
|---|---|---|
| Media3 页打开投屏面板 → 发布本地视频 | ✅ 日志 `published VID_20240610_185614.mp4 -> http://192.168.101.11:43565/m/...mp4` | logcat |
| 投屏面板正常显示 | ✅ 标题「投屏到」，空态「未发现可投屏设备」 | `cp.xml` |
| 完整 GET | ✅ `code=200 size=35126541`（= 原文件字节数） | 手机 curl |
| Range 0-99 | ✅ `code=206 size=100` | 手机 curl |
| Range 500000-500099 | ✅ `code=206 size=100` | 手机 curl |
| MPV 页 Cast 按钮 | ✅ 出现于工具条，同样走桥发布 | 代码 + 日志 |
| 未重复发布 | ✅ 修掉重组重复 publish（`remember(showCastSheet, index)`） | logcat |

## 4. 仍然卡住的部分（外部条件）

**端到端投屏（选设备 → 实际播放）仍未能真机验证**：手机 `192.168.101.11/24` 与
PC `192.168.19.174/24` 不在同一网段；SSDP 组播 TTL=1 不跨网段，`adb reverse` 只能转 TCP。
mock 渲染器能收到局域网其他机器的 M-SEARCH，但收不到手机的。

## 5. 状态

| 需求项 | 状态 |
|---|---|
| FTP / IPTV-M3U / 弹幕 / OpenList / 云同步 | ✅ 已完成并真机验证 |
| MPV 双内核 + 字幕/音轨/弹幕/续播/画质选项 | ✅ 已完成并真机验证 |
| **投屏（局域网桥 + 双引擎接入）** | ✅ 桥与 URL 发布、Range 服务验证通过；**端到端仍受网段限制** |
| Anime4K 超分 | ❌ 缺 Anime4K `.glsl` shader 资源 |
| AI 实时字幕 | ❌ 缺 ASR 模型权重 + JNI 绑定 |
| PRO 内购 | ❌ 缺 Play Console 商品与支付资质 |
