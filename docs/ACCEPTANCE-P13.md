# 第十三期验收报告（P13：MPV 双内核接入尝试）

> **后续状态（2026-12-09 更新）**：本报告记录的「未跑通」问题已在
> `ACCEPTANCE-P14.md` 中解决——根因是这份 AAR 的 `BaseMPVView.playFile()`
> 没有启动播放循环，改用 `MPVLib.command("loadfile", ...)` 后正常出画。
> 本文件保留为当时的排查记录。

- 日期：2026-12-09
- 被测包：`com.subplayer.app` v0.1.0 (debug)
- 设备：PNM-AN20（Android 16，arm64-v8a）
- 构建：`gradlew :app:assembleDebug --offline` → BUILD SUCCESSFUL

## 1. 做法

同机上的 `D:\A - TPlayer` 本身就是 MPV 播放器，且自带离线 AAR
`app/libs/mpv-android-lib-v0.0.1.aar`（23.8 MB，含 arm64-v8a 的
`libmpv.so / libavcodec.so / libplayer.so` 等）。**不联网**直接复用这份 AAR。

- `app/build.gradle.kts`：`implementation(files("libs/mpv-android-lib-v0.0.1.aar"))` +
  `packaging.jniLibs.useLegacyPackaging = true`（libmpv 需要释放后按名加载 ffmpeg 兄弟库）
- `playback/MpvVideoView.kt`：继承 AAR 里的 `is.xyz.mpv.BaseMPVView`，
  实现 `initOptions / postInitOptions / observeProperties` 三个钩子，
  设 `vo=gpu`、`gpu-context=android`、`hwdec=mediacodec,mediacodec-copy,no`
- `ui/screens/MpvPlayerScreen.kt`：**独立**的 MPV 播放页（进度条/上一首/播放暂停/下一首 + `MPV` 角标），
  与已验证的 Media3 `PlayerScreen` 完全分开，互不影响
- 设置新增「视频内核 Media3 / MPV」开关，默认 **Media3**

## 2. 真机验证结果

| 项 | 结果 | 证据 |
|---|---|---|
| AAR 链接与编译 | ✅ BUILD SUCCESSFUL | 构建日志 |
| MPVView 构造 | ✅ 修复两次崩溃后可用 | 见 §3 |
| mpv 初始化 | ✅ 日志 `mpv initialized, observer registered` | logcat |
| Surface 附着 | ✅ `surfaceCreated` / `surfaceChanged 2172x2352` | logcat |
| 文件打开 | ✅ `open(/storage/emulated/0/DCIM/Camera/VID_20240610_185321.mp4)` | logcat |
| mpv VO 配置 | ✅ `Video source: 960x540` → `Video display: (0,0) 960x540 -> (0,565) 2172x1221` | logcat |
| 进程稳定 | ✅ 不崩溃、可退出 | — |
| **画面渲染** | ❌ 截图对应区域纯黑（`(1086,900/1200)` 均为 `0,0,0`） | `mpv04-play.png` |
| **进度事件** | ❌ `time-pos` / `duration` 属性事件始终未回调，进度显示 `0s` | logcat |
| Media3 路径无回归 | ✅ 切回 Media3 后正常播放（52 万独立色、中心非黑） | `reg02-media3.png` |

mpv 日志在 `Set property: pause=false -> 1` 之后就没有 `Playing` / 解码器初始化 / 首帧输出，
说明 **demux 探测到了视频参数，但播放循环没有真正跑起来**。

## 3. 本轮修掉的两个崩溃

1. `BaseMPVView(context, null)` → 构造要求非空 `AttributeSet`；
2. 用 `Xml.asAttributeSet` 手工造的属性集 → `ClassCastException: XmlPullAttributes
   cannot be cast to XmlBlock$Parser`（`SurfaceView` 构造会 `obtainStyledAttributes`）。
   改为从真实资源 `res/xml/mpv_placeholder.xml` 取 `XmlResourceParser` 后转换，构造通过。

## 4. 未解决的原因分析

1. 这份 AAR 是**精简的 lib 包**，只暴露 `BaseMPVView / MPVLib / MPVNode`，
   没有 mpv-android 官方的 `MPVView` 包装类；官方实现里还有 `attachSurface` 时序、
   `MPVLib.create()` 与 view 生命周期的耦合逻辑，可能被省略了。
2. 属性事件不回调 → 我的 `MPVLib.addObserver` + `observeProperty` 时机（initialize 之后）
   可能仍与该 AAR 的内部实现不匹配；官方做法是在 `BaseMPVView` 子类的
   `observeProperties()` 里注册（我试过，同样无效），说明问题更可能在 native 侧未进入播放循环。
3. 可能的下一步：换官方 mpv-android 完整 AAR / 自行用 NDK 构建；或抓 mpv 的 `--msg-level=all=v`
   看 cplayer 为何不进入 `Playing`。

## 5. 结论与影响

- MPV 内核**接入完成但未跑通**：能初始化、能探测视频参数、能算画面布局，但不出画面、不回进度。
- 因此**依赖 MPV 的画质能力（HDR 直通 / Anime4K / MEMC）全部无法实现**——它们本质是 mpv 的
  `vo=gpu` 渲染管线 + shader/滤镜配置，内核不出画面就无从谈起。
- 为安全起见引擎默认 **Media3**；MPV 仅作为实验开关存在，不影响正常使用（已回归验证）。

## 6. 其余两项（AI 实时字幕 / PRO 内购）状态

- **AI 实时字幕**：需要 ASR 模型（whisper.cpp / sherpa-onnx 的 gguf/onnx 权重，几十到几百 MB）
  与 JNI 绑定。本轮未做——没有可信的模型来源与体积评估，做了也只能停在"接口骨架"，
  无法真机举证。**未实现**。
- **PRO 内购**：`com.android.billingclient` 需要 Play Console 商品配置与签名发布包，
  本机为 debug 侧载应用，无法完成真实购买链路。**未实现**（云同步已在 P12 完成并验证）。
