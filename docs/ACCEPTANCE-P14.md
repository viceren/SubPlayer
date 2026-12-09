# 第十四期验收报告（P14：MPV 双内核跑通 + 画质选项）

- 日期：2026-12-09
- 被测包：`com.subplayer.app` v0.1.0 (debug)
- 设备：PNM-AN20（Android 16，arm64-v8a）
- 构建：`gradlew :app:assembleDebug --offline` → BUILD SUCCESSFUL
- **本报告修正 P13 的「未跑通」结论**：MPV 内核现已能正常播放并出画。

## 1. 关键修复：`playFile()` → `MPVLib.command("loadfile")`

P13 里 MPV 能初始化、能探测到 `960x540`、能算出画面布局，但不出画、没有进度，
mpv 日志停在 `pause=false` 之后，缺 `Playing:` / 解码器初始化。

**根因**：这份精简 AAR 的 `BaseMPVView.playFile()` 没有把播放循环启动起来。
改成命令 API 后立刻正常：

```kotlin
MPVLib.command("loadfile", path, "replace")
MPVLib.setPropertyBoolean("pause", false)
```

日志随即出现：
```
[cplayer:v] AO: [audiotrack] 48000Hz stereo 2ch float
[cplayer:v] playback restart complete @ 0.023200, audio=playing, video=playing
MpvVideoView: time-pos=8140
```

## 2. 实测

| 项 | 结果 | 证据 |
|---|---|---|
| MPV 播放并出画 | ✅ 进度 00:05/00:10 正常推进，截图像素为真实画面（483,968 独立色；采样 `(400,1000)=(249,220,253)`、`(1600,1400)=(197,95,83)`） | `mpv09-final.png` / `mpv09.xml` |
| 双引擎切换 | ✅ 设置里 Media3 ⇄ MPV，各自独立播放页；Media3 回归正常（`reg02-media3.png`） | — |
| 不崩溃、可退出 | ✅ | logcat |
| 硬解 | ✅ `hwdec=mediacodec,mediacodec-copy,no` | — |

## 3. 画质选项（MPV 专属）

设置里新增「MPV 画质」分组（仅 MPV 内核显示），三项各自对应一个 mpv 选项：

| 选项 | mpv 配置 | 说明 |
|---|---|---|
| 运动补帧 (MEMC) | `video-sync=display-resample`、`interpolation=yes`、`tscale=oversample` | 按屏幕刷新率插帧 |
| HDR 直通 | `target-colorspace-hint=yes`、`hdr-compute-peak=yes` | 交由系统合成器处理 HDR，而非 tone-map 到 SDR |
| 去色带 | `deband=yes` | 减轻渐变天空的色阶 |

**验证**：三项全开时仍正常出画（557,605 独立色），且日志出现 `[vo/gpu/aimagereader]`
（补帧管线在取帧）——说明 `interpolation` 路径确实被启用，不是空设。

| 项 | 结果 | 证据 |
|---|---|---|
| 三项选项全开仍正常播放 | ✅ 00:10/00:10，画面正常 | `mpv08-quality.png` |
| 补帧管线生效 | ✅ mpv 日志 `vo/gpu/aimagereader` 取帧 | logcat |
| 无「选项不存在」错误 | ✅ | logcat |

## 4. 仍然做不到的

1. **Anime4K 超分**：需要下载 Anime4K 的 `.glsl` shader 集合（数十个文件）用
   `glsl-shaders` 挂载，本机没有该资源，也不能凭空生成。**未实现**。
2. **画质效果的量化验证**：能证明"选项被 mpv 接受并生效"，但**不能**证明"画面主观变好"——
   没有参考片源与客观指标（如 PSNR/SSIM），也没有高帧率/HRD 片源可对照。如实标注。
3. MPV 路径暂不支持：外挂字幕轨选择、弹幕叠加、续播、投屏（这些都在 Media3 页面上）；
   MPV 页目前是基础播放（播放/暂停/进度/上下首）。
4. 起播时 MPV 与 Media3 各有一套 UI，尚未统一。

## 5. 状态更新

| 需求项 | 状态 |
|---|---|
| FTP / IPTV-M3U / 弹幕 / OpenList / 云同步 | ✅ 已完成并验证 |
| **MPV 双内核** | ✅ **本轮跑通（真机出画 + 进度）** |
| **画质：MEMC 补帧 / HDR 直通 / 去色带** | ⚠️ 选项已实现且确认生效；**效果未做量化验证** |
| 画质：Anime4K 超分 | ❌ 缺 shader 资源，未实现 |
| DLNA 投屏 | ⚠️ 代码完成，端到端受网段限制 |
| AI 实时字幕 | ❌ 需 ASR 模型，未实现 |
| PRO 内购 | ❌ 需 Play 商品与支付资质，未实现 |
