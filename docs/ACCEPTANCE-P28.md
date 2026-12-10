# 第二十八期验收报告（P28：对照 NeoPlayer 逆向报告补齐弹幕类型/配置与倍速）

- 日期：2026-12-10
- 参考：`D:\A - neo\NeoPlayer_APK_逆向技术分析报告.md`（用户提供，仅作功能参照）
- 净室声明：只参照报告描述的能力形态，**未反编译/复制 NeoPlayer 代码或资源**

## 1. 报告对照出的差距（本期补齐）

报告第 10 节「弹幕系统」记载 B 站 `<d p="time,type,size,color">` 中 type=1 滚动 / 4 底部 / 5 顶部；
第 7 节播放器记载倍速/画质等。SubPlayer 此前弹幕只有滚动 + 颜色，无顶/底/样式配置，倍速未接设置。

## 2. 实现

| 项 | 文件 | 内容 |
|---|---|---|
| 弹幕类型解析 | `data/DanmakuParser.kt` | `DanmakuItem.type` + `isTop/isBottom`；XML p[1] 解析 type、JSON `type/mode` 字段 |
| 弹幕配置模型 | `data/DanmakuParser.kt` | `DanmakuConfig(opacity, speed, fontSizeSp, showTop, showBottom)` |
| 渲染支持 | `ui/components/DanmakuOverlay.kt` | 顶/底弹幕固定驻留（4s dwell），透明度 `alpha`，字号按配置，速度改变窗口时长 |
| 设置持久化 | `data/SettingsStore.kt` | `danmakuConfig` + 5 个更新函数；`playbackSpeed` + KEY_SPEED |
| 设置 UI | `ui/screens/SecondaryScreens.kt` | 弹幕组：透明度/速度/字号/顶部/底部；播放速度倍速循环 |
| 双引擎倍速 | `PlayerScreen.kt` / `MpvPlayerScreen.kt` / `MpvVideoView.kt` | Media3 `setPlaybackSpeed`；MPV `command("set","speed",rate)` |

## 3. 验证

- `compileDebugKotlin` → BUILD SUCCESSFUL
- 单测：新增 2 个用例（B 站 type 码、JSON type 字段），全过
- lint：0 errors
- CI：Run #18 success（P28 修复提交 ea3fcdc 后），产物 `app-debug-apk` 50MB 已下载解压
- 真机安装：设备掉线，待恢复（`adb install` 前需 `adb uninstall`，CI keystore 与本地不同）

## 4. 未做（明确标注）

报告里其余大项（离线 sherpa-onnx AI 字幕、弹弹play 在线弹幕、OpenSubtitles/Wyzie 搜索、
下载边下边播、16 种音乐小部件、Google Cast、私密文件夹）属于新增大子系统，
不在本轮「补齐差距」范围，后续可按需分期。
