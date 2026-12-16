# 逆向分析报告：live.alist.mpv.gp（NeoPlayer）

**目标**：`D:\A - SubPlayer\base.apk`（静态主样本）+ 同目录 ABI/语言/密度分包；另对真实设备上的安装版做了运行期验证。

## 1. 概要

这是一个以 MPV 为播放内核、以 Alist/OpenList 为网络存储后端的全能型本地播放器。包名 `live.alist.mpv.gp`，Play Store 渠道（`.gp`），对外显示名 `NeoPlayer`（1.8.5-playstore / versionCode 1099）。它把三条开源代码线拼在了一起：MPV-EX/mpv-android 播放器血统、Jellyfin 客户端血统、以及一套带 `xy_` 表前缀的音乐/媒体库模块，再叠上自研的 Alist/OpenList 集成层与 AI 字幕能力。25,687 个类、4 个 dex 共约 34 MB 代码，原生侧另有 27 个 `.so` 合计 271,224,448 字节（约 259 MB）。

## 2. 目标与版本对齐

| 项目 | 静态样本（工作目录） | 设备安装版 |
| --- | --- | --- |
| 包名 | `live.alist.mpv.gp` | `live.alist.mpv.gp` |
| 版本 | `1.8.4-playstore` / 1095 | `1.8.5-playstore` / 1099 |
| base.apk | 40,644,864 B，SHA-256 `85DCF6BA20E41DBF72A99E439558BA90B4D5DD039EC55AE1DBF4605A2A206244` | 40,812,809 B，SHA-256 `E5D02E9DAFFBC19B48AA2E0C8F7A46E683A06749445E3AA881B45AD9F66BCA21` |
| 分包 | `split_config.arm64_v8a.apk` 98,703,546 B（`71C51CA7...`）、`split_config.xxhdpi.apk`、`split_config.zh.apk` | 同名分包，arm64 为 `52CB6599...` |

结论：**设备上跑的是更新一个版本号的构建**。报告中的静态结论基于 1.8.4/1095，动态结论基于 1.8.5/1099；两者的 `res/xml` 解析结果完全一致，差异很小，但引用时需注意版本边界。

## 3. 方法与环境

- 静态：JADX headless MCP 0.8.0（经 REA 分析视图），对 manifest、组件、类/方法清单、方法体反编译；对 4 个 dex 提取 163,679 条可打印字符串做主机/密钥分析；自写 AXML 解析器读 `res/xml` 编译文件。
- 动态：adb 37.0.1 连真机（HONOR PNM-AN20 / Android 17 / SDK 37 / arm64），只读观测 `dumpsys activity|services|media_session|audio|netstats`、`/proc/net/tcp[6]`、`screencap`、`logcat`，并用 `am start` 显式触发播放入口。
- 未做：APK 未执行（除用户自有设备上由其自行启动）、未做 hook/插桩（设备无 root、应用不可调试）、未读用户私有数据。

## 4. 打包与签名

manifest 声明 `requiredSplitTypes=base__abi,base__density`，因此 **`lib/*.so` 全部不在 base.apk 内**。签名块只有 v2+v3，单一签名者（证书 SHA-256 `e1e201...`），并带 Play source stamp（`3257d599...`）；无 v1 条目、无轮换 lineage。以上为结构性事实，**未做密码学校验**，不能据此认定发布者身份。

## 5. 清单、权限与导出面

83 个组件：18 activity / 26 service / 31 receiver / 8 provider；导出声明 true 29 / false 50 / unknown 4。权限侧值得注意的除常规媒体/网络/前台服务外，还有 `ACCESS_ADSERVICES_AD_ID|ATTRIBUTION|TOPICS`、`AD_ID`、`SYSTEM_ALERT_WINDOW`、`FOREGROUND_SERVICE_SPECIAL_USE`、`USE_BIOMETRIC`、`CAMERA`（扫码）。应用属性：`largeHeap`、`extractNativeLibs=true`、`requestLegacyExternalStorage=true`、`enableOnBackInvokedCallback=false`、`appCategory=video`。

完整的组件/服务/Provider 清单见 [RE-evidence/components.txt](</D/A - SubPlayer/RE-evidence/components.txt:1>)。

## 6. 代码血统与混淆

| 血统 | 证据 |
| --- | --- |
| MPV-EX / mpv-android | `is.xyz.mpv.MPVLib`（74 个方法，JNI 面完整）、`is.xyz.mpv.BaseMPVView`、`assets/stats.lua`、`Theme.mpvex` |
| NeoPlayer 品牌 | `UPnP/1.0 NeoPlayer/1.0`、`NeoPlayer MediaRenderer`、`/NeoPlayer_Backup`、`.neoplayer_private`、`NeoPlayer_settings_backup.xml`、`NEOPLAYER_GLES`、`neoplayer_clips` |
| Jellyfin 客户端 | `com.jellycine.app.download.*`、`com.jellycine.app.cast.JellyCineCastOptionsProvider`，以及 `PlayerActivity.N0()` 解析的 `jellycine_launch` / `playItemIds` / `jellycine_play_method` 系列 extra |
| Alist/OpenList | `openlistlib.Openlistlib`、`go.openlistlib.gojni`、`live.alist.mpv.openlist.*`、`Enable OpenList Service` |
| 音乐/媒体库模块 | Room 表 `xy_connection_config`、`xy_music`、`xy_proxy_config`、`xy_player` 等，`XyApplication` 协程作用域 |

应用自身类被 R8 全量混淆：`App` 的字段是 `a`~`j`（类型 `vu7`、`ek1`），`PlayerActivity` 139 个方法全是 `A0`/`N0`/`R0` 这类名字。这意味着**按名字找功能基本无效**，只能靠字符串常量、类结构和 JNI 声明定位。

## 7. 应用架构

`App.onCreate()`（JADX 反编译）：先 `System.loadLibrary("android_compat")` 并打 log "Applied Android libmpv/fdsan compatibility workaround"；随后 Koin DI 启动；按进程名判断，`:crash` 进程直接返回；装默认未捕获异常处理器（`CrashActivity` 呈现）；初始化 `FastThumbnails`；注册多个 ActivityLifecycleCallbacks 与 `Looper.myQueue().addIdleHandler`。多进程：主进程 + `:crash` 进程 + 运行时观察到的 Chromium 沙箱进程。

关键入口：`live.alist.mpv.MainActivity`（Compose UI，仅 7 个方法，逻辑全在 ViewModel 里）、`live.alist.mpv.ui.player.PlayerActivity`（对外 intent 承接，139 个方法）、`live.alist.mpv.openlist.MainActivity`。

## 8. 播放内核

`is.xyz.mpv.MPVLib` 暴露完整 JNI 面：`command`/`commandNode`/`commandResult`、`setOptionString`、`get/setProperty*`、`observeProperty`、`attach/replaceSurface`、`grabThumbnail`/`grabThumbnailFast`（本地抽帧）、`openStream`/`registerStream`/`unregisterStream`（自管流），以及 native 反调的 `event`/`eventProperty`/`eventEndFile`/`eventCommandReply`/`logMessage`。后端走 libplacebo + gpu-next Vulkan 路径；`assets/shaders` 107 个文件 1.87 MB，含 Anime4K（ArtCNN/Upscale/Restore/Deblur/Darken 全系）、HDR-Toys（tone/gamut mapping）、`mpv360.glsl`（VR）。效果链由 `Anime4KManager`、`HdrToysManager`、`Mpv360Controller/GyroscopeManager` 控制，另有 `libmpvex_frc.so` 做补帧（`frc-active` 属性）。

原生库清单见 [RE-evidence/native-libs.txt](</D/A - SubPlayer/RE-evidence/native-libs.txt:1>)，关键项：`libgojni.so` 158 MB（OpenList Go 内核）、`libmpv.so` 19.8 MB、`libffmpeg.so` 24.8 MB、`libonnxruntime.so` 21.7 MB + sherpa-onnx 9.5 MB、`libtranslate_jni.so` 16 MB、`libmediainfo.so` 8 MB、media3 的 `libm3av*` 7.4 MB、`libandroid_compat.so` 4.4 KB。

**原生层分工已从 ELF 元数据确认**（详见 [RE-evidence/native-provenance.txt](</D/A - SubPlayer/RE-evidence/native-provenance.txt:1>)）：`libplayer.so` 才是 mpv-android 的 JNI 桥，导出 32 个 `Java_is_xyz_mpv_MPVLib_*`，而 `libmpv.so` 本身不含任何 `Java_*` 符号（11,744 个导出全是 C 侧接口）；`libmpvex_frc.so` 与 `libavaudioext.so` 分别挂 `live.alist.mpv.ui.player.frc.FrcNativeBridge` 与 `live.alist.mpv.repository.ai.LibavAudioExtractor`（后者带 `nativeIsPoisoned`）；`librtmp-jni.so` 是 AntMedia 的 RTMP 客户端，含 `RTMPMuxer` 的文件接口，说明具备推流/写文件能力；`libsherpa-onnx-jni.so` 有 134 个 JNI 符号，`libtranslate_jni.so` 是 ML Kit 翻译加 Google 的分词/表结构组件。

**上游版本已定位**：`libgojni.so` 的 Go 构建信息显示 `go1.27.0`、`gobind/gobind`、`buildmode=c-shared`、`-s -w`，ldflags 直接写入 `OpenList Version=v4.2.9`、`WebVersion=v4.2.9`、`GitCommit=0497ee8`、`BuiltAt=2026-10-26 02:41:21 +0000`；主模块替换指向 `/home/runner/work/OpenList-Mobile/OpenList-Mobile/openlist-lib`，即上游仓库 OpenList-Mobile。277 个 Go 依赖里 OpenListTeam 自家组件齐全（115 网盘 SDK、联通沃盘、sftpd-openlist、tache、go-cache、gofakes3），另有 Azure/AWS/阿里云 OSS、ProtonMail（gluon/gopenpgp）、bleve 全文检索等。ELF note 还显示它走 cgo 的 `getaddrinfo`/`res_search` 做 DNS，GNU build-id `be00f17b87651e37394071ea49282004e89be849`。全包至少混用五套 NDK（r27/r27d/r28c/r29/r30），对应不同自研与预编译组件。

## 9. 网络与存储层

OpenList 不是作为 HTTP 客户端调用，而是把 Go 内核通过 JNI 进程内跑起来：`Openlistlib` 提供 `setConfigData`/`setAdminPassword`/`start`/`shutdown`/`isRunning`/`forceDBSync`/`touch`，日志与事件经 `openlistlib.Event`/`LogCallback` 回传，默认对本地 `http://127.0.0.1:5244` 提供服务，并提供本地 WebDAV（`http://127.0.0.1:5244/dav`）供同局域网设备拉流。协议栈覆盖 WebDAV/SMB（明确要求 SMB 2.0/3.0）/FTP/SFTP（内置 `com.github.mwiede:jsch`，含 OpenSSH 私钥解析），DLNA 用 jupnp（`DlnaCastService` / `DlnaReceiverService`，UA `UPnP/1.0 NeoPlayer/1.0`）。媒体服务器侧支持 Plex/Emby/Navidrome（`X-Emby-Authorization`、`navidromeExtendToken`）。

凭据落 Room：`xy_connection_config` 表带 `iv`/`key` 列（加密存储）、`accessToken`、`currentPassword`。

**本地代理的鉴权结论（此前未解）**：`LocalStreamProxy.start()` 是 `new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))`——显式只绑回环、系统分配端口，因此**不对局域网开放**；它手工解析 HTTP 请求行与头部（`readLine`/`readHeaders`），用 `parseTaskId()` 从查询串里取出任务号，再在 `dataSourceMap`（ConcurrentHashMap）里找已注册的下载任务并把字节泵出去。代理本身**没有任何鉴权机制**，安全性来自两点：绑定回环 + 只有已注册的任务可读。风险点仅剩同机其他应用——任何能创建 socket 的应用都可以连 `127.0.0.1:<port>` 并按任务号拉流，但这需要先猜到端口与任务号。`NetworkStreamingProvider.openFile()` 同样是零鉴权：按 URI 第一段作为连接 ID 查内存注册表、按协议（WebDAV/SMB/FTP 三个实现）建客户端、用 `ParcelFileDescriptor.createPipe()` 开管道交给线程泵流；它的安全边界完全依靠 provider 非导出与 `grantUriPermissions` 的定向授权。

外部主机全表与用途归类见 [RE-evidence/endpoints.txt](</D/A - SubPlayer/RE-evidence/endpoints.txt:1>)。

## 10. 内容服务

- 字幕：OpenSubtitles（`api.opensubtitles.com`）、SubDL（`api.subdl.com`/`dl.subdl.com`）、wyzie.io、迅雷（`api-shoulei-ssl.xunlei.com`）。
- 弹幕：`api.dandanplay.net`，另有 dandanplay 匹配/会话缓存（`DanmakuMatchCache`）。
- 歌词与刮削：网易云 `interface.music.163.com`、酷狗、`api.lrc.cx`、Last.fm `ws.audioscrobbler.com`。
- 番剧解析：`domain.anicli.*`，配套出现 bilibili/爱奇艺/腾讯/芒果/优酷的解析地址。

## 11. AI 能力

双引擎。端侧用 sherpa-onnx（`sherpa-onnx-jni`），模型覆盖 SenseVoice（中英日韩粤 int8）、Paraformer、Moonshine tiny/base-en、ReazonSpeech（日语）、TenVad、说话人区分、TTS、音频标记与语种识别；抽音轨走 `LibavAudioExtractor`（FFmpeg libav）。云端枚举 OpenAI、Groq、Deepgram、Anthropic、DeepSeek、智谱 `open.bigmodel.cn`、SiliconFlow、阿里百炼、OpenRouter、Together、Opencode/Qwen，翻译另有 DeepL 与 ML Kit（`libtranslate_jni.so`）。Whisper 链路面出现 `Whisper-1`、`temperature`、`prompt`、`gpt-4o-mini`。

**所有密钥均由用户自备**（`opensubtitles_api_key`、`subdl_api_key`、`wyzie_api_key`、`ai_openai_api_key`、`ai_qwen_api_key`、`ai_siliconflow_api_key`、`ai_together_api_key`、`ai_opencode_api_key`、`google_api_key` 等），dex 中没有硬编码的 `sk-` 类凭据；未配置时应用直接提示 "API key not set"。

## 12. 商业化与授权

AdMob 激励视频（publisher `ca-app-pub-2802626759890437`，三个广告位 `/3094236038`、`/5042125025`、`/8083399250`），可用 PRO 一次性内购去广告（`BillingClient` + `ProxyBillingActivity`）。授权校验用 Google PairIP：manifest 的 `android:name` 就是 `com.pairip.application.Application`，另有 `com.pairip.licensecheck.LicenseActivity` 与 `bindToLicensingService`。另接入 Firebase Analytics、ML Kit、Compose Multiplatform 资源、LogX（`com.king.logx`）。

**授权链路已静态确认**：`com.android.vending.licensing.ILicensingService` 与 `LicenseClient` 构成 Play Licensing 客户端，含 `populateInputDataForLicenseCheckV2` 与 `populateInputDataForReportAutoVerifiedLicense`（PairIP 的 v2 校验协议与自动上报）、`LicenseCheckState`、`DelayedTaskExecutor`，失败文案即 LVL 原生的 "The application is not licensed to the user."；`com.pairip.application.Application` 只有 `<init>` 与 `attachBaseContext`，校验发生在基座上下文挂载阶段。结论是：**PairIP 管的是"这个包是否被授权运行"（反篡改/防盗版），PRO 功能解锁走的是 Play Billing 内购，两者是独立的门**。要在运行期对比"授权/未授权"差异，需要让授权检查失败的环境（例如改动 APK 签名），本报告未做也不建议做。

## 13. 安全评估

**高**

1. **明文流量放行且信任用户证书**：`network_security_config.xml` 为 `<base-config cleartextTrafficPermitted="true">`，trust-anchors 同时含 `system` 与 `user`。这使得中间人代理（Charles/Fiddler）可直接分析其全部 Java 层流量，也意味着局域网内的明文传输无保护。
2. **播放器意图面宽且可深链**：`PlayerActivity` 导出并注册 `intent` scheme、http/https、大量视频/音频 mime 与 rtmp/rtsp/tcp/udp scheme，同时承接 `SEND`。任意第三方可诱导其播放指定 URL，并附带 dandanplay/Jellyfin 风格 extra；`MediaInfoActivity`、`openlist.MainActivity` 同样导出且无权限保护。

**中**

3. `ExampleLibraryPlaybackService`（Media3 `MediaBrowserService`）导出且无权限，媒体库可被其他应用浏览；`MusicService` 导出并处理 `MEDIA_BUTTON`；`MediaScanReceiver` 导出无权限。
4. `provider_paths.xml` 含 `<root-path name="root_path" path="."/>`，FileProvider 暴露面过大（未加 `grantUriPermissions` 限制路径范围）。
5. 用户可在设置中选择 Lua 脚本（`lua_scripts`/`selected_lua_scripts`/`load-scripts`），脚本进入 mpv 执行，属于用户可自触发的代码执行面。
6. OpenList/本地 WebDAV 默认不开，但开启后会以本机端口对局域网提供服务，具体暴露面取决于用户配置（动态观测确认默认未监听 5244）。

**低 / 正面**

7. 备份与迁移规则收敛得当：`datastore/auth_prefs.preferences_pb`、`sharedpref/secure_auth_store.xml`、整个 database 域被排除出云备份，设备迁移只带 `user_prefs.xml`（见 [RE-evidence/axml-decoded.txt](</D/A - SubPlayer/RE-evidence/axml-decoded.txt:1>)）。
8. 8 个 ContentProvider 全部非导出；`live.alist.mpv.gp.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` 为 signature 级权限。
9. 未发现 root/Frida/模拟器检测；反篡改依赖 PairIP 与签名本身。
10. `AD_ID` + `ACCESS_ADSERVICES_*`：广告标识与隐私沙盒相关权限存在，隐私敏感者需留意。
11. `ALLOW_AUDIO_PLAYBACK_CAPTURE`（包标志）允许音频被录播类应用捕获。
12. release 构建下**零 logcat 输出**（日志写文件），运行时不会把播放地址/凭据泄到系统日志。
13. 从 1.8.5 起广告行为改由 Firebase Remote Config 服务端下发（`RemoteAdConfig(adsGlobalEnabled/adsBannerNetworkStreamEnabled/adsBannerProEnabled/adsClickGuard*)`），并新增 `firebaseremoteconfigrealtime.googleapis.com` 与 `fundingchoicesmessages.google.com` 两个主机；即无需发版即可调整广告密度，UMP 同意消息也走服务端。

## 14. 动态验证（真机）

- 启动态：仅启动 MainActivity 即同时拉起 `ExampleLibraryPlaybackService` 与 `MusicService` 两个前台媒体服务，并 spawn Chromium 沙箱进程（WebView 实际使用）；`dumpsys media_session` 有 3 个 active session。
- 明文播放实测：以 `VIEW` + `http://vjs.zencdn.net/v/oceans.mp4` 触发 `PlayerActivity`，应用取得 `USAGE_MEDIA/CONTENT_TYPE_MOVIE` 音频焦点，`/proc/net/tcp` 出现 3 条并发 ESTABLISHED 到 `199.232.162.217:80`（设备 DNS 确认即 vjs.zencdn.net）。**明文取流成立，且为多连接并发取流**（与静态里"多 range 加速"的字符串对应）。
- 失败对照：`http://clips.vorwaerts-gmbh.de/...` 拉不到数据，但该域名在设备网络 100% 丢包，属宿主不可达，与策略无关。
- 观测受限于无 root 与不可调试：`/proc/<pid>/maps` 与 `run-as` 均被拒，因此无法直读运行期加载的库与进程内内存。

详细记录见 [RE-evidence/dynamic-log.txt](</D/A - SubPlayer/RE-evidence/dynamic-log.txt:1>)。

## 15. 资产清单

- `assets` 214 项 2.6 MB：`shaders` 107 个 1.87 MB、`textmate` 语法定义 303 KB（内置代码编辑器）、`cacert.pem` 200 KB、`PublicSuffixDatabase.list` 132 KB、`stats.lua` 26 KB、Compose 资源、`release-log.html`、`alistlite.png`、`baseline.prof`。
- `tables` 715 个文件 3.05 MB：ICU 字符属性与转码表（Unicode 各版本 case/转码数据）。
- 代码内引用的库：Ktor、Retrofit2、OkHttp3、BouncyCastle（含 PQC 后量子套件）、JSch、jupnp、ML Kit、sherpa-onnx、LogX、Koin、Room、Media3、Compose Multiplatform。

## 16. 证据索引

工作目录 `RE-evidence/`：`native-libs.txt`（27 个 .so 与体积）、`native-provenance.txt`（NDK 版本/build-id/JNI 符号/Go 构建元数据，含 OpenList v4.2.9 定位）、`components.txt`（组件/服务/Provider 清单）、`endpoints.txt`（主机与用途归类）、`axml-decoded.txt`（`res/xml` 解码结果）、`dynamic-log.txt`（设备观测记录）、`version-diff-1804-1805.txt`（1.8.4 与 1.8.5 的规模/清单/字符串差分）。

## 17. 未解问题与后续建议

以下五项已全部补齐，结论分别落在第 8、9、12、14 节：

- 原生二进制面：已完成 ELF note/build-id、动态导出符号与 Go 模块元数据分析，定位到 OpenList v4.2.9（commit 0497ee8）与 mpv-android/FFmpeg/Media3/sherpa/ML Kit/AntMedia RTMP 各组件的构建版本。
- 版本差异：1.8.4 与 1.8.5 已比对体积、dex 规模、类数、权限、组件、`res/xml` 与字符串集合，安全相关面无变化，新增点集中在服务端下发的广告开关与 Room schema。
- 本地代理鉴权：`LocalStreamProxy` 显式绑定 127.0.0.1、无鉴权但只服务已注册任务；`NetworkStreamingProvider.openFile` 同样零鉴权，靠非导出与定向授权兜底。
- PairIP：静态确认为 Play Licensing v2 客户端（`LicenseCheckState` / 自动上报），与 PRO 内购是两道独立的门。

仅剩 `@string/app_name` 一项仍非直读：本环境没有 apktool/aapt2，资源表无法解码，启动器标签由设备选择器与代码内 `NeoPlayer` 品牌串交叉推断得到。若要坐实，装一个 apktool 或 `aapt2 dump xmltree` 即可。

## 18. 结论

该包是一个功能极其堆叠、但工程组织清晰的 MPV 播放器：解码与渲染交给 libmpv/libplacebo，存储侧自建 OpenList 本地服务（内嵌 OpenList v4.2.9，Go 侧以 gomobile 绑定暴露 12 个 Java 入口），内容侧聚合多家字幕/弹幕/歌词/番剧源，AI 侧端云双路字幕与翻译，商业上用激励视频 + 一次性内购 + PairIP。安全上最需要留意两条：明文流量与用户 CA 信任被显式打开，以及覆盖面很宽的对外 intent 与导出的媒体库服务；相对积极的一面是凭据不进备份、Provider 全非导出、密钥全部用户自备、本地下载代理只绑回环、release 构建不留日志。

---

*静态分析引擎：JADX headless MCP 0.8.0（类/方法/反编译）；原生分析：REA ELF note/导出符号/Go 构建元数据；动态分析：adb 37.0.1 真机只读观测。报告只反映静态观察与真机观测，未做运行期插桩，也未对签名做密码学校验。*
