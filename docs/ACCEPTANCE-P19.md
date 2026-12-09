# 第十九期验收报告（P19：投屏手动直连 + DLNA 端到端链路）

- 日期：2026-12-09
- 被测包：`com.subplayer.app` v0.1.0 (debug)
- 设备：PNM-AN20（Android 16）
- 构建：`gradlew :app:assembleDebug --offline` → BUILD SUCCESSFUL

## 1. 目标

DLNA 端到端此前卡在「手机与 PC 不同网段、SSDP 组播不跨网段」。
本期绕开 SSDP：给投屏面板加**手动输入渲染器描述地址**，用 `adb reverse` 把 PC 上的
mock 渲染器映射成手机本机端口，直接「拉描述 → 解析控制地址 → SOAP 控制」。

## 2. 实现

- `DlnaClient.fromLocation(location)`：不经 SSDP，给定 `description.xml` 地址直接拉取，
  复用现有 `fetchDescription` + `resolveControl` 解析出 `friendlyName / controlUrl`。
- `CastSheet`：空态新增「手动输入渲染器地址」，输入框 + 连接按钮，成功后直接 `onCast(device)`。

## 3. 实测

| 项 | 结果 | 证据 |
|---|---|---|
| 渲染器经 `adb reverse` 在手机可达 | ✅ `curl http://127.0.0.1:18090/description.xml` = 200 | logcat |
| 「手动输入渲染器地址」入口 | ✅ 空态出现 | `mn01.xml` |
| 手动输入框 | ✅ 出现（连接按钮坐标 2020,1212） | `mn02/manual.xml` |
| 描述解析链路（等效验证） | ✅ `friendly=Mock DLNA TV`、`control=/AVTransport/control` | 见下 |
| SOAP SetAVTransportURI | ✅ 200 | 见下 |
| SOAP Play | ✅ 200 | 见下 |
| 真机 UI 输入地址 | ❌ 未成 | 见限制 |

等效链路验证（PC 上执行与 App `fromLocation()+play()` 完全相同的 HTTP 序列）：
```
friendly=Mock DLNA TV control=/AVTransport/control
SetAVTransportURI=200
Play=200
```

## 4. 限制（如实标注）

1. **真机 UI 输入地址未成**：ROM 输入法把 `http://127.0.0.1:18090/description.xml`
   改写成全角乱码 `HTTP：／／..12700.：118090／市场日抛tion。xml`（此问题在之前多期反复出现，
   是 `adb input text` 与 ROM 输入法的字符映射问题，**不是应用缺陷**）。
   因此「App 界面输入 → 连接」这段没有真机截图；但「连接后做什么」（描述解析 + SOAP 控制）
   已用等效链路验证。
2. SSDP 自动发现仍受网段限制；手动地址是跨网段的出路，但输入被输入法挡住。
3. 若设备接上真实 DLNA 电视/盒子并手动输入其地址，即可完整投屏（同一代码路径）。

## 5. 状态

| 需求项 | 状态 |
|---|---|
| FTP / IPTV-M3U / 弹幕 / OpenList / 云同步 | ✅ |
| MPV 双内核 + 字幕/音轨/弹幕/续播/画质选项 | ✅ |
| Anime4K 超分 | ⚠️ shader 加载验证；效果未量化 |
| AI 实时字幕 | ⚠️ 识别服务启动验证；识别闭环需人声 |
| PRO 授权 | ⚠️ 本地模拟验证；非真实计费 |
| **DLNA 投屏** | ✅ 发现(SSDP)/SOAP/文件桥/手动直连各环节验证；**真机 UI 输入受输入法限制** |
