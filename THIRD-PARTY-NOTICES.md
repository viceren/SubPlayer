# 第三方组件与许可证声明（THIRD-PARTY NOTICES）

本仓库的 Android 复刻版（SubPlayer）包含以下原生组件。分发包含原生 mpv 内核的安装包前，分发者必须自行核对并履行对应许可证义务；本文件不构成法律意见。

## 1. libmpv 原生内核（libmpv-android）

- **引入方式**：Gradle 依赖 `dev.jdtech.mpv:libmpv:0.5.1`（Maven Central；无需额外仓库）
- **上游项目**：<https://github.com/jarnedemeulemeester/libmpv-android>
- **AAR 内原生库**（四个 ABI：arm64-v8a / armeabi-v7a / x86 / x86_64；本工程只打包 arm64-v8a 与 x86_64）：
  - `libmpv.so`（mpv 核心）
  - `libplayer.so`（mpv-android JNI 桥，`dev.jdtech.mpv.MPVLib`）
  - FFmpeg：`libavcodec.so`、`libavformat.so`、`libavutil.so`、`libavfilter.so`、`libavdevice.so`、`libswresample.so`、`libswscale.so`、`libpostproc.so`
  - `libc++_shared.so`
- **许可证**：
  - 0.5.1 的 Maven POM 标注 **MIT**（包装/发布元数据）。
  - AAR 内嵌的 **mpv / libmpv** 与 **FFmpeg** 原生二进制按其上游构建配置通常为 **GPL-2.0+/GPL-3.0** 或 **LGPL-2.1+**（以实际打包的 `LICENSE` 为准）。
  - 上游源码：<https://github.com/mpv-player/mpv>、<https://github.com/FFmpeg/FFmpeg>、<https://github.com/mpv-android/mpv-android>。
- **合规义务（REPLICA-SPEC.md 第 19 节）**：
  - 若链接 GPL 部分，包含该原生内核的 APK 属于衍生作品，须按 GPL 提供对应源码、保留许可证文本与版权声明，并在应用内「关于」页或发行物中写明源码获取方式。
  - 本复刻版的源码仓库：<https://github.com/viceren/SubPlayer>。
  - 本项目未修改 AAR 中的 libmpv/FFmpeg 二进制。在确认许可证合规方案（例如仅内部验证、或按 GPL 发布整个应用源码）之前，**不要把包含该内核的安装包公开分发**。

## 2. 其它主要依赖

### 内置字幕字体

- **Noto Sans SC Regular**（`replica/app/src/main/assets/fonts/NotoSansSC-Regular.otf`，8.3 MB）
  - 来源：<https://github.com/notofonts/noto-cjk>（`Sans/SubsetOTF/SC/NotoSansSC-Regular.otf`）
  - 许可证：**SIL Open Font License 1.1**；许可证全文随包放在
    `replica/app/src/main/assets/fonts/OFL.txt`。
  - 用途：mpv 内核的 libass 在 Android 上没有可用的 fontconfig provider，
    字幕必须使用 `sub-fonts-dir` + `sub-font` 加载内置字体；否则字幕轨可切换但不出字。
  - 许可允许随应用再分发；若修改字体本身，须按 OFL 保留/更名等要求处理。

| 组件 | 许可证（以各自 POM/源码为准） |
| --- | --- |
| Kotlin / kotlinx.coroutines / kotlinx.serialization | Apache-2.0 |
| AndroidX（Core / Lifecycle / Compose / Room / WorkManager / DataStore） | Apache-2.0 |
| Media3（ExoPlayer / Session / UI） | Apache-2.0 |
| Koin | Apache-2.0 |
| OkHttp / Ktor | Apache-2.0 |
| JSch（com.github.mwiede:jsch） | BSD 风格 |
| SMBJ（com.hierynomus:smbj） | Apache-2.0 |
| Apache Commons Net | Apache-2.0 |
| BouncyCastle | MIT 风格 |
| sherpa-onnx（`k2-fsa.sherpa:sherpa-onnx-static-link-onnxruntime:2.0.4`） | Apache-2.0；上游 <https://github.com/k2-fsa/sherpa-onnx>。AAR 内含 `libsherpa-onnx-jni.so`（arm64-v8a / x86_64）与静态链接的 ONNX Runtime |
| Apache Commons Compress | Apache-2.0（用于端侧 ASR 模型包 tar.bz2 解压） |
| ZXing（com.google.zxing:core） | Apache-2.0 |
| CameraX（androidx.camera:*） | Apache-2.0 |

### 内置 Anime4K shader（效果链）

- **Anime4K v4.0.1**（`replica/core/mpv/src/main/assets/shaders/*.glsl`）
- 来源：<https://github.com/bloc97/Anime4K> release `Anime4K_v4.0.zip`
- 许可证：**MIT**；许可证全文随 shader 一起放在
  `replica/core/mpv/src/main/assets/shaders/LICENSE-Anime4K.txt`。
- 用途：mpv 内核 `--glsl-shaders` 画质增强（Mode A/B/C，仅 mpv 生效）；允许随应用再分发。

### 内置 Silero VAD（实时字幕分句）

- **Silero VAD**（`replica/app/src/main/assets/silero/silero_vad.onnx`，643 KB）
- 来源：<https://github.com/snakers4/silero-vad>（经 sherpa-onnx `asr-models` release 分发）
- 许可证：**MIT**；许可证全文随附在
  `replica/app/src/main/assets/silero/LICENSE-SileroVAD.txt`。
- 用途：实时字幕的语音活动检测（VAD）辅助分句，随应用再分发。

## 3. 端侧 ASR 模型（按需下载，不随包发布）

模型包由用户在应用内「端侧字幕模型」页按需从 GitHub Releases 下载，不打包进 APK。
下载前请自行核对对应上游许可证；已知信息如下（非法律意见）：

| 模型 | 上游 | 许可证（以各自上游为准） |
| --- | --- | --- |
| SenseVoice（zh/en/ja/ko/yue） | <https://github.com/FunAudioLLM/SenseVoice> | MIT |
| Paraformer（zh-small） | <https://www.modelscope.cn/models/crazyant/speech_paraformer_asr_nat-zh-cn-16k-common-vocab8358-onnx> | **以 ModelScope 模型页为准，需人工核对**（API 未返回许可证字段） |
| Moonshine tiny（en） | <https://github.com/usefulsensors/moonshine> | MIT（模型默认 MIT，见其 LICENSE 第 1 节） |
| ReazonSpeech（ja） | <https://github.com/k2-fsa/sherpa-onnx/releases/tag/asr-models> 内 `zipformer-ja-reazonspeech` | Apache-2.0 |
| Zipformer2 CTC small（实时字幕流式模型，zh/en） | <https://github.com/k2-fsa/icefall/pull/1557>（经 sherpa-onnx `asr-models` release 发布） | Apache-2.0（icefall 上游） |

## 4. 分发合规行动清单（需人工完成）

1. **libmpv / FFmpeg（GPL/LGPL）**：确认 AAR 0.5.1 内实际链接的许可证组合；若含 GPL 部分，
   按 GPL 发布整个应用源码、保留许可证与版权声明，并在应用「关于」页写明源码获取方式
   （本仓库 <https://github.com/viceren/SubPlayer>）。未确认前不要公开分发含 mpv 内核的 APK。
2. **sherpa-onnx / ONNX Runtime（Apache-2.0）**：随发行物保留 NOTICE；Apache-2.0 允许再分发，
   若修改需标注变更。
3. **第三方模型**：下载页/发行物中标注各模型许可证与来源；Paraformer 需人工到 ModelScope 页面核对。
4. **字体 / shader**：保留 OFL.txt 与 LICENSE-Anime4K.txt（已随包）。
5. 本仓库的许可证状态与上游可能有出入，分发前由法务/权利人最终确认；本文件不构成法律意见。
