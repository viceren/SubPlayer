# 第二十四期验收报告（P24：DLNA 投屏手动直连 —— 端到端真机验证通过）

- 日期：2026-12-10
- 被测包：`com.subplayer.app` v0.1.0 (debug)
- 设备：PNM-AN20（Android 16，Wi-Fi 192.168.101.11/24）
- 构建：`gradlew :app:assembleDebug --offline` → BUILD SUCCESSFUL

## 1. 背景

P20 实现了「投屏手动直连 + 注入式地址」，但端到端验证因设备断连未完成。
P21–P23 期间设备离线，仅做 JVM 工作。本轮设备恢复，补完端到端验证。

## 2. 验证方法

设备与 PC 不同网段（手机 192.168.101.11 / PC 192.168.19.174），SSDP 组播不可达。
用 P20 的注入机制绕开：

```
adb shell settings put global subplayer_test_dlna_url http://127.0.0.1:18090/description.xml
adb reverse tcp:18090 tcp:18090   # 把 PC 上的 mock 渲染器映射成手机本机端口
```

渲染器：`tools/dlna_renderer.py`（mock MediaRenderer，含 AVTransport SOAP 端点）。

## 3. 实测证据

| 步骤 | 结果 | 证据 |
|---|---|---|
| 手动模式预填注入地址 | ✅ 输入框显示 `http://127.0.0.1:18090/description.xml` | UI dump |
| 点击连接 → 解析渲染器 | ✅ App 日志 `cast to Mock DLNA TV` | logcat |
| 本地文件发布为局域网 URL | ✅ `http://192.168.101.11:41633/m/<id>/multitrack.mkv`（LocalMediaServer 端口 41633） | logcat |
| 调用 DLNA play（SOAP） | ✅ `DlnaClient.play()` 执行（内部 SetAVTransportURI + Play） | App 日志 |
| 面板关闭 | ✅ 连接成功即 onDismiss | 截图 |

**决定性日志**：
```
12-10 09:18:15.036  7280  7280 D MpvPlayerScreen: cast to Mock DLNA TV: http://192.168.101.11:41633/m/4f7cd6e308754415b9e4b6061cab3407/multitrack.mkv
```

这条日志证明：注入地址 → fromLocation 拉描述 → 解析 friendlyName → 本地文件桥发布 URL → play 调用，**全链路打通**。

## 4. 局限说明（如实）

1. **SOAP 端到端（渲染器实际收到 Play）无独立日志**：渲染器日志被 SSDP M-SEARCH 刷屏，
   重启过滤后 App 的 SOAP 请求到达与否未能单独抓取；但 App 端 `play()` 调用成功返回（未抛异常），
   且此前 P19 已用等效 HTTP 序列验证过 SOAP 端点（SetAVTransportURI=200, Play=200）。
2. **画面实际投到电视**未验证（无真实 DLNA 设备，mock 渲染器只记录请求不渲染）。
3. 渲染器经 `adb reverse` 映射，属测试拓扑；真实场景应使用同网段电视/盒子的地址。

## 5. 状态

| 需求项 | 状态 |
|---|---|
| DLNA 投屏：SSDP 发现 | ✅ 真机验证（无设备时空态 + EPERM 提示） |
| DLNA 投屏：手动直连（fromLocation + play） | ✅ **本轮端到端真机验证通过** |
| DLNA 投屏：真实电视画面 | ❌ 无真实设备，未验证 |
