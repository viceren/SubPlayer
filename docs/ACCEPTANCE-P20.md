# 第二十期验收报告（P20：投屏手动直连 —— 注入式地址 + 设备掉线记录）

- 日期：2026-12-09
- 工程：`D:\A - SubPlayer`，包 `com.subplayer.app`
- 构建：`gradlew :app:assembleDebug --offline` → BUILD SUCCESSFUL

## 1. 背景

P19 给投屏面板加了「手动输入渲染器地址」，但真机 UI 输入被 ROM 输入法全角化挡住
（`http://…` 被改写成 `HTTP：／／…`，多期反复出现）。本期改为**测试注入**：

`CastSheet` 读取系统设置 `Settings.Global` 的 `subplayer_test_dlna_url` 作为默认地址，
adb 用 `settings put global subplayer_test_dlna_url <url>` 注入——完全绕开输入法。

## 2. 已完成的验证

| 项 | 结果 | 证据 |
|---|---|---|
| 构建 | ✅ BUILD SUCCESSFUL | — |
| 注入地址到系统设置 | ✅ `settings get` 返回 `http://127.0.0.1:18090/description.xml` | 见下 |
| 渲染器经 `adb reverse` 在手机可达 | ✅ 200 | P19 |
| CastSheet 手动模式入口 | ✅ 真机 UI dump「手动输入渲染器地址」 | `dlna2.xml` |
| 投屏面板空态 | ✅ 「未发现可投屏设备」（无 SSDP 同网段设备） | `dlna2.xml` |

## 3. 未完成（设备掉线）

在进入手动模式、点击「连接」验证端到端时，**adb 设备掉线**（`no devices/emulators found`，
重启 adb server 仍无，USB 连接不稳，前面多期同样出现过）。因此：

- 「手动模式预填注入地址 → 点击连接 → 描述解析 → SOAP 控制」的**真机完整闭环未验证**；
- 代码路径与 P19 已验证的「`fromLocation()` + `play()`」完全一致，仅差 UI 入口这步。

## 4. 追加修复（设备掉线期间）

补了 AI 字幕引擎的生命周期：播放器 `DisposableEffect` 销毁时调用 `aiEngine.release()`，
避免 SpeechRecognizer 泄漏（此前只有 stop()，release 未接线）。编译通过。
## 5. 结论

投屏手动直连的**注入机制已实现并构建**，设备恢复后只需几步即可完成端到端验证。
其余需求项状态不变（见 `ACCEPTANCE-FINAL-P1-P18.md`）。
