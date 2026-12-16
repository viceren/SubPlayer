# 复刻方案：对标 `live.alist.mpv.gp`（NeoPlayer，1.8.4/1.8.5）

本文依据对本包 [RE-REPORT.md](</D/A - SubPlayer/RE-REPORT.md:1>) 的静态与动态逆向结果编写，目标是给出一个**可开工的功能与架构等价实现方案**。文中所有数据模型、接口清单、依赖构成均来自逆向实测，不是凭空设计；凡属推断处均已标注。

## 0. 文档性质与边界

- 复刻范围：功能、架构、数据模型、交互流程。
- 不复刻：R8 混淆策略本身、PairIP 的私有协议实现细节、任何广告 SDK 的私有接口调用方式、也未复制任何反编译代码（本方案不需要）。
- 授权校验方面，公开可用的 Google Play Licensing API 是正当途径；原版用 PairIP 包装 Application 在 `attachBaseContext` 阶段校验"这份包是否被授权运行"，复刻版只需要自己的反篡改/授权策略，不必照搬。
- **本方案不复刻任何绕过授权或完整性校验的手段。**

## 1. 功能矩阵（验收基线）

| 模块 | 原版实现（逆向证据） | 复刻目标 | 优先级 |
| --- | --- | --- | --- |
| 播放内核 | `libmpv.so` 19.8 MB + `libplayer.so` JNI 桥 32 函数 + libplacebo/gpu-next | 同等能力，见第 6 节 | P0 |
| 本地/网络文件浏览 | SMB/WebDAV/FTP/SFTP + 白名单/黑名单库 | 见第 7 节 | P0 |
| OpenList 网盘 | 内嵌 Go 内核 v4.2.9（gomobile 绑定，12 个方法 JNI 入口 + 4 个回调入口） | 二选一，见 7.4 | P1 |
| 字幕 | OpenSubtitles / SubDL / wyzie.io / 迅雷 + 本地字幕管理 | 统一适配器 | P0 |
| 弹幕 | dandanplay + 自定义弹幕服务器 + 匹配缓存 | 匹配链路可复刻 | P1 |
| 下载 | 直连分块 + m3u8 + 本地代理喂给播放器 | 见第 8 节 | P0 |
| AI 字幕/翻译 | 端侧 sherpa-onnx + 云端 OpenAI/Groq/Deepgram/Claude/DeepSeek/智谱/通义/DeepL | 见第 10 节 | P1 |
| 音乐 | Plex/Emby/Navidrome 客户端 + 16 个桌面小组件 + 歌词 | 可选，建议独立产品 | P2 |
| 投屏 | DLNA 渲染器/控制器（jupnp）+ Cast | 投屏先做 DLNA | P2 |
| 效果 | Anime4K / HDR-Toys / VR360 / FRC 补帧 | shader + FRC 桥 | P1 |
| 商业化 | 激励视频 + PRO 一次性内购 + 远程配置开关 | 见第 14 节 | P1 |
| 其他 | 剪辑导出、媒体信息（MediaInfo）、扫码添加、保险库（生物识别） | 后期 | P2 |

## 2. 总体架构

分层（自下而上）：

```text
NATIVE       libmpv | libffmpeg | libmpvex_frc | libavaudioext | libsherpa-onnx | librtmp | libgojni(OpenList)
BRIDGE       is.xyz.mpv.MPVLib(JNI) | FrcNativeBridge | LibavAudioExtractor | Openlistlib(gomobile)
SERVICE      MediaPlaybackService | DownloadService | SubtitleGenerationService | DlnaReceiverService | AlistService | ClipExportService
DATA         Room(xy_*/download_items/subtitle_cache/danmaku_*) | DataStore | 文件缓存 | OpenList 本地存储
DOMAIN       UseCase/Repository(协议客户端、字幕源适配、下载编排、AI 编排、匹配算法)
UI           Compose Multiplatform: 浏览器/播放器/设置/音乐/AI/下载 中心
```

进程模型：主进程（UI + 播放）、`:media`（或同进程前台服务）、`:crash`（崩溃呈现，独立进程避免二次崩溃）。原版还在运行时 spawn Chromium 沙箱进程（WebView），需要 WebView 的页面单独放在可复用组件里。

并发基线：Koin 依赖注入 + 一个应用级 `CoroutineScope`（原版名为 `XyApplication`）+ 各模块自有 scope；所有网络与 IO 走协程，播放命令走原生线程。

## 3. 技术选型

| 能力 | 选型 | 依据 | 注意事项 |
| --- | --- | --- | --- |
| 播放内核 | mpv-android 自编译 `libmpv` + `libplayer` | `Java_is_xyz_mpv_MPVLib_*` 32 函数 | mpv/libmpv 为 GPL/LGPL，需确认最终许可证并在分发时提供源码获取方式 |
| 解封装/编解码 | FFmpeg（libav*） | `libffmpeg.so` 24.8 MB、`libavaudioext.so` 依赖符号 | 视 configure 结果可能是 GPL，需与 mpv 一致评估 |
| 渲染 | libplacebo + gpu-next(Vulkan) | 原版明确有 gpu-next 路径与 shader 包 | 需要 Vulkan 能力检测与 GL 回退 |
| UI | Compose Multiplatform + Material3 | 原版使用 Compose MP（资源在 `assets/composeResources`） | 桌面/TV 复用潜力 |
| 网络 | Ktor Client + OkHttp（本地代理用裸 `ServerSocket`） | 原版同时含 Ktor/Retrofit/OkHttp | Ktor 处理长连接与 SSE |
| 存储 | Room + DataStore(protobuf) | `auth_prefs.preferences_pb`、Room 表齐全 | 备份规则见第 15 节 |
| 媒体库服务 | Media3 `MediaLibraryService` | 原版 `ExampleLibraryPlaybackService` | 导出策略需收紧，见第 15 节 |
| DLNA | jupnp | 原版 `DlnaCastService/DlnaReceiverService` | 多播锁与电量 |
| OpenList | gomobile 绑定 或 纯 HTTP 客户端 | `libgojni.so` 158 MB，`openlistlib.Openlistlib` 12 个 Java 入口 | 方案对比见 7.4 |
| RTMP | AntMedia `librtmp-jni` 或 FFmpeg `libavformat.rtmp` | 原版预编译 AntMedia 库 | 仅需推流/写文件时选前者 |
| ASR | sherpa-onnx + onnxruntime | `libsherpa-onnx-jni.so` 134 个 JNI | 模型体积与下载策略 |
| 翻译 | ML Kit 翻译 + DeepL API | `libtranslate_jni.so` | 端侧优先，云端可选 |
| 标签读取 | TagLib | `libtaglib.so` | 音乐模块 |
| 媒体信息 | MediaInfoLib | `libmediainfo.so` + `libzen.so` | 只读展示 |
| 加密/协议 | BouncyCastle（含 PQC） | 原版内置 | 用于 TLS/配置加密 |
| 证书固定 | 自定 | 逆向未发现强制证书固定（未观察到 pin 校验代码） | 建议只对内网 CA 例外，不做全局 pin |

## 4. 工程结构

```text
:app                      主模块（Application/Activity/DI）
:core:mpv                 播放内核与 JNI 桥（对照 6.1）
:core:network             协议客户端（WebDAV/SMB/FTP/SFTP）、连接模型、本地代理
:core:download            下载引擎与前台服务
:core:subtitle            字幕源适配器与本地字幕管理
:core:danmu               弹幕源与匹配算法
:core:ai                  ASR/翻译/provider 抽象与 key 管理
:core:media3              音频库服务（音乐产品线，可裁剪）
:core:common              模型/工具/协程/配置
:feature:browser          文件浏览（本地+网络+投屏）
:feature:player           播放器 UI 与手势
:feature:settings         设置中心（含 mpv 高级配置）
:feature:music            音乐 UI（P2）
:feature:download         下载中心
```

构建：Gradle + Version Catalog；Kotlin 2.x + KSP + Room + Compose compiler；发布用 AAB，保留 `abi` / `density` / `locale` 三类 split（原版 manifest 声明 `requiredSplitTypes=base__abi,base__density`）。`extractNativeLibs=true` 以减小首帧开销（原版如此）。

混淆：R8 打开但**保留**可诊断性：不要 strip 日志实现到完全不可调试的程度；保留崩溃符号表并使用 Play 的 mapping 上传（原版线上包零 logcat，属反面教材）。

## 5. 数据模型（照搬逆向所得的 Room 结构）

以下 DDL 均从 dex 字符串中原样提取，可直接作为建表依据。

**下载队列 `download_items`**

```sql
CREATE TABLE IF NOT EXISTS `download_items` (
  `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `url` TEXT NOT NULL,
  `dirPath` TEXT NOT NULL, `fileName` TEXT NOT NULL, `headersJson` TEXT,
  `status` TEXT NOT NULL, `progress` INTEGER NOT NULL,
  `downloadedBytes` INTEGER NOT NULL, `totalBytes` INTEGER NOT NULL,
  `failureReason` TEXT, `timeQueued` INTEGER NOT NULL, `source` TEXT NOT NULL,
  `title` TEXT NOT NULL, `posterUrl` TEXT, `sourceUrl` TEXT,
  `isM3u8` INTEGER NOT NULL, `proxyOverride` TEXT,
  `isAudio` INTEGER NOT NULL, `chunkCount` INTEGER NOT NULL);
```

**外部字幕 `ExternalSubtitleEntity`**、**自建弹幕服务器 `danmaku_servers`**

```sql
CREATE TABLE IF NOT EXISTS `ExternalSubtitleEntity` (
  `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `originalUri` TEXT NOT NULL,
  `originalFileName` TEXT NOT NULL, `cachedFilePath` TEXT NOT NULL,
  `mediaTitle` TEXT NOT NULL, `addedTimestamp` INTEGER NOT NULL);

CREATE TABLE IF NOT EXISTS `danmaku_servers` (
  `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL,
  `url` TEXT NOT NULL, `isEnabled` INTEGER NOT NULL, `isDefault` INTEGER NOT NULL,
  `createdAt` INTEGER NOT NULL);
```

**字幕缓存 / 视频元数据缓存 / 弹幕匹配缓存**：原版为 `subtitle_cache`、`video_metadata_cache`（含 `hasEmbeddedSubtitles`）、`danmaku_servers` 等表；字段可自行精简，但建议保留"媒体标题 + 语言 + 文件路径 + 时间戳 + 来源"这一组，匹配命中率直接相关。

**播放状态与历史**：`History(audio_id, play_count, last_play)` 与若干 `playback_*` 仓储（原版 `PlaybackStateRepository` / `RecentlyPlayedRepository` / `RecentNetworkPlaybackRepository` 分别覆盖本地、网络、近期三类）。

**媒体库（音乐产品线，`xy_*` 家族）**：核心是 `xy_connection_config`，其余全部以 `connectionId` 外键级联，值得照抄这个建模方式：

```sql
CREATE TABLE IF NOT EXISTS `xy_connection_config` (
  `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
  `serverId` TEXT NOT NULL, `serverName` TEXT NOT NULL, `serverVersion` TEXT NOT NULL,
  `deviceId` TEXT NOT NULL, `name` TEXT NOT NULL, `address` TEXT NOT NULL,
  `type` TEXT NOT NULL, `userId` TEXT NOT NULL, `username` TEXT NOT NULL,
  `accessToken` TEXT, `currentPassword` TEXT NOT NULL, `iv` TEXT NOT NULL, `key` TEXT NOT NULL,
  `libraryIds` TEXT, `extendInfo` TEXT, `lastLoginTime` INTEGER NOT NULL,
  `navidromeExtendToken` TEXT, `navidromeExtendSalt` TEXT, `machineIdentifier` TEXT,
  `ifEnabledDownload` INTEGER NOT NULL, `ifEnabledDelete` INTEGER NOT NULL, `ifForceLogin` INTEGER NOT NULL);
-- 关联表: xy_library / xy_music / xy_album / xy_artist / xy_genre / xy_download /
--          xy_lrc_config / xy_player / xy_settings / xy_proxy_config / xy_data_count /
--          FavoriteMusic/FavoriteAlbum/FavoriteArtist/HomeMusic/HomeAlbum/
--          ArtistMusic/ArtistAlbum/AlbumMusic/GenreAlbum/MaximumPlayMusic/... 
--          全部 ON DELETE CASCADE 到 xy_connection_config
```

**偏好键（DataStore/protobuf）**：`mpv_conf_storage_location_uri`、`mpv_config`、`mpv_core_initialized`、`gpu_next`、`key_screen_always_on`、`selected_lua_scripts`、`lua_scripts`；密钥类一律用户自填：`opensubtitles_api_key`、`subdl_api_key`、`wyzie_api_key`、`ai_openai_api_key`、`ai_qwen_api_key`、`ai_siliconflow_api_key`、`ai_together_api_key`、`ai_opencode_api_key`、`google_api_key`。**不要把任何 provider key 硬编码进包体。**

## 6. 播放内核（P0，最关键）

### 6.1 JNI 桥设计

按逆向得到的 32 个入口逐一实现，签名与命名保持 mpv-android 惯例即可：

```text
生命周期: create / init / destroy / destroyNative / setThumbnailJavaVM
Surface : attachSurface / detachSurface / replaceSurface
          attachOsdSurface / detachOsdSurface / replaceOsdSurface
命令   : command / commandNode / commandResult / enqueueCommand / enqueueCommandLongResult
选项   : setOptionString
属性   : get/setProperty{String,Int,Double,Boolean,ByteArray,Node}, observeProperty
缩略图 : grabThumbnail / grabThumbnailFast / clearThumbnailCache
回调   : event / eventProperty / eventEndFile / eventCommandReply / logMessage（由 native 回调到 Kotlin 的 Flow）
```

实现要点：native 侧用一个全局 `JavaVM*` 与 `pthread_key` 管理 attach/detach；事件回调走 `JNIEnv->CallStaticVoidMethod` 投递到 Kotlin 单例的 `MutableSharedFlow`；属性观察用 `mpv_get_property_async` + reply 回调配对。

### 6.2 启动序列

1. `App.onCreate` 装载专属兼容库（原版 `libandroid_compat.so` 用于 libmpv/fdsan 兼容，Android 10+）——若你的 mpv 构建不需要可省。
2. 按进程名判断：非主进程（如 `:crash`）直接返回，避免重复初始化。
3. 初始化 Koin、崩溃处理器、FastThumbnails，注册 ActivityLifecycleCallbacks。
4. 首次进入播放器时 `MPVLib.create(context)` → 设置选项（`config`、`config-dir`、`gpu-context=vulkan`、`hwdec`）→ `init()` → `attachSurface`。

### 6.3 配置注入

内部存储写 `mpv.conf` 与 `input.conf`，把用户设置翻译成 mpv 选项；支持自定义 `mpv.conf`（原版有 `MPV_CONF` 与外部目录选择，`mpv_conf_storage_location_uri`）。Lua 脚本目录、`script-opts`、`sub-auto`/`slang`/`alang` 等作为高级设置暴露。

### 6.4 事件流

`MPVLib.eventFlow(String)/eventFlow(Int): Flow<Event>`，把 event/end-file/property-change 汇成 Kotlin Flow，播放器 ViewModel 只消费 Flow，不直接调 JNI。

### 6.5 缩略图

两条路径：`grabThumbnailFast(path, time, w, fast)` 做列表缩略图；`grabThumbnail(...)` 做进度条密集帧。原版还有独立 `FastThumbnails` 提前预生成，复刻可先用第一种。

### 6.6 效果链

`assets/shaders` 直接复用上游 shader 集：Anime4K（ArtCNN/Upscale/Restore/Deblur/Darken 全系）、HDR-Toys（tone/gamut mapping）、`mpv360.glsl`。以 `Anime4KManager`/`HdrToysManager` 组合为 mpv 选项串（`glsl-shader`），并用 `anime4k-active`/`hdr-toys-active`/`frc-active` 属性回显状态。VR 360 需要陀螺仪（`GyroscopeManager`）与 `Mpv360Controller`。

### 6.7 FRC 补帧

复刻 `FrcNativeBridge` 的 11 个入口：`nativeCreate/Destroy`、`nativeUpdateConfig`、`nativeBindSurfaceTexture`、`nativeSetOutputSurface`、`nativeStart/StopRenderThread`、`nativeOnVsyncTick`、`nativeNotifySeekState`、`nativeNotifySourceFrameAvailable`、`nativeReadTelemetry`。它是独立渲染线程 + SurfaceTexture，不阻塞 mpv 主线程。

## 7. 网络存储层（P0）

### 7.1 连接模型

```kotlin
enum class NetworkProtocol { WEBDAV, SMB, FTP, SFTP }
data class NetworkConnection(id, host, port, user, credential(加密), protocol, path, ...)
```

每个协议实现同一抽象（`open(path): RemoteFile`、`list(path)`、`stat(path)`、`readRange(path, offset, len)`），由 `NetworkStreamingProvider.openFile` 按协议 ordinal 分发（原版三个实现类分别对应 WebDAV/SMB/FTP）。

### 7.2 协议客户端选型

- WebDAV：Sardine 或自写（OkHttp + propfind）。
- SMB：`smbj`（需 SMB 2.0/3.0，原版 UI 明确要求 NAS 开启 SMB2/3）。
- FTP：Apache commons-net（原版已内置）。
- SFTP：JSch（原版为 `com.github.mwiede:jsch`）。

### 7.3 本地代理与 ContentProvider（关键设计）

`LocalStreamProxy`：

```kotlin
class LocalStreamProxy {
    fun start(): Int {                       // 返回端口
        val ss = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))   // 必须只绑回环
        ...
    }
    fun registerSource(taskId: Long, source: ProxyMediaSource)
    fun unregisterSource(taskId: Long)
    fun getStreamUrl(taskId: Long): String   // "http://127.0.0.1:<port>/...?<MARK>=<taskId>"
    private fun handleClient(socket: Socket) // 手写 readLine/readHeaders，解析 ? 参数取 taskId
    private fun serveFileStream(out, source, rangeHeader)
    private fun parseTaskId(pathWithQuery): Long?
}
```

设计约束（务必保留）：绑 `127.0.0.1` 而非通配；只服务已注册任务；支持 `Range`；异常关闭要清理 socket。**不要加"鉴权头"，同机其他应用仍可连接——真正的边界是回环 + 任务注册表。**

`NetworkStreamingProvider`：

- `android:exported="false"`，`grantUriPermissions="true"`；authority 独立（如 `app.pkg.networkstreaming`）。
- URI 约定 `/<connectionId>/<remote/path>`；`openFile` 用 `ParcelFileDescriptor.createPipe()` + 一个泵字节线程，把网络流转成 FD。
- 连接 ID 只在内存注册表内有效，未注册直接返回 null。

### 7.4 OpenList 网盘集成（方案二选一）

- 方案 A（等价原版）：gomobile `gobind` 生成绑定，内嵌 OpenList Go 内核，JNI 面为 12 个方法入口（`init`/`_init`/`setConfigData`/`setAdminPassword`/`start`/`shutdown`/`isRunning`/`forceDBSync`/`setConfigDebug`/`setConfigLogStd`/`setConfigNoPrefix`/`getOutboundIPString`）+ 4 个回调入口（`Event.onStartError`/`onShutdown`/`onProcessExit`、`LogCallback.onLog`），默认 `http://127.0.0.1:5244`，并对局域网开放本地 WebDAV。
- 方案 B（轻量）：不做本地服务，直接用 HTTP 客户端 + 401 HMAC 客户端签名访问远端 Alist/OpenList 站点。

权衡：A 的体积代价约 158 MB `.so`、构建链要 Android NDK + gomobile + GitHub Actions；B 无原生构建但失去"本机当服务"与离线中转能力。**建议先做 B，再按需切 A。**

## 8. 下载引擎（P0）

- 编排：`AppDownloadManager` 统一调度三类引擎：`DirectChunkEngine`（多 range 并发）、`HlsM3u8Engine`（解析 m3u8、并发拉分片）、本地代理回退（当服务端不支持并发时走 `LocalStreamProxy` 边下边播）。
- 状态机：`QUEUED → RUNNING → PAUSED → COMPLETED/FAILED`，全部落 `download_items`；断点续传用 `.part` + `downloadedBytes`。
- 前台服务：`dataSync` 类型 + 通知渠道；支持并发上限、仅 Wi-Fi、缓存上限。
- 队列顺序：用户可拖拽/置顶；失败重试指数退避。

## 9. 内容服务（P0/P1）

### 9.1 字幕

统一接口 `SubtitleProvider { search(query, langs): List<Subtitle>; download(id): File }`，适配四家：OpenSubtitles（`api.opensubtitles.com`，需用户 key）、SubDL（`api.subdl.com`/`dl.subdl.com`，需 key）、wyzie.io、迅雷（`api-shoulei-ssl.xunlei.com`）。本地字幕管理落地 `ExternalSubtitleEntity`（按媒体标题归档，可被多视频复用）。字幕类型需覆盖 srt/ssa/ass/vtt/mkv 内嵌（原版含 `application/x-subtitle-*` 十余种 mime）。

### 9.2 弹幕

主链路对齐 dandanplay：搜索剧集 → 取 `episodeId`/`animeId` → 弹幕列表 → 按文件名+时长匹配（`DanmakuMatchCache` 记录"媒体标题→剧集"）。同时支持用户自建弹幕服务器（`danmaku_servers` 表），协议兼容 dandanplay 的 JSON 结构即可。

### 9.3 歌词/刮削（音乐线）

网易云、酷狗、LRClib、Last.fm 四源聚合；`xy_lrc_config` 存逐曲偏移；`xy_proxy_config` 支持自定义代理。

### 9.4 番剧解析（`anicli`）

抽象为 `AniCliAnime`/`AniCliStreamLink` 两模型 + 站点解析器，建议做成可插拔的 JsonPath/CSS 选择器配置，而不是硬编码。

## 10. AI 字幕与翻译（P1）

### 10.1 端侧 ASR 优先（隐私卖点）

模型集：SenseVoice（中英日韩粤，int8）、Paraformer、Moonshine（英文）、ReazonSpeech（日语）、TenVad、说话人区分、去噪、TTS。模型管理注意：体积大（数百 MB）→ 提供"仅下载所选语言"与 Wi-Fi 限制。

### 10.2 抽音轨

`LibavAudioExtractor` 通过 FFmpeg 打开容器、取音轨、按窗口读 PCM（`nativeReadWindow` 支持按需读取，避免整文件解码）；`nativeIsPoisoned` 用于识别刻意构造的畸形文件。

### 10.3 云端 provider 抽象

`AiProvider { transcribe(audio, lang): Transcript; translate(text, from, to): Text }`，实现 OpenAI(`whisper-1`)、Groq、Deepgram、Anthropic、DeepSeek、智谱 GLM、通义、SiliconFlow、OpenRouter、Together、DeepL。要点：key 由用户在设置里填；支持自定义 baseUrl 与模型名；分片上传带 `temperature/prompt` 控制；不要把用户媒体内容上传到非用户选择的 provider。

### 10.4 翻译呈现

双语字幕（译文在上/原文在下）、逐句覆盖、术语表（可选小模型）；端侧翻译走 ML Kit。

## 11. 音乐模块（P2，可独立产品）

`ExampleLibraryPlaybackService` 以 Media3 `MediaLibraryService` 暴露媒体树；服务端支持 Plex/Emby/Navidrome（`navidromeExtendToken` + salt 签名）；本地音频扫描 + ReplayGain;歌词三态（内嵌/LRC/在线）、桌面歌词、16 个小组件、锁屏界面、Last.fm scrobble。

## 12. 投屏与串流（P2）

DLNA 渲染器（jupnp，UA 自定义为 `UPnP/1.0 <AppName>/1.0`）+ AVTransport/RenderingControl；投屏时把播放地址交给渲染端而非转码。DLNA 控制器能力用于浏览局域网设备。RTMP 推流为可选能力（复用 `librtmp-jni` 或 FFmpeg）。

## 13. UI 层

屏幕清单（按原版 activity/screen 归纳）：主界面（媒体库/最近播放/浏览）、网络连接管理、播放器（含手势设置）、字幕中心、弹幕设置、AI 字幕、下载中心、媒体信息、剪辑、Lua 脚本管理、高级开发者设置、诊断报告、关于与文档。设置项数量极大（原版资源串上千条），建议按"基础/播放/网络/内容/AI/高级/关于"分组，并把 mpv 高级项折叠进"开发者选项"。

## 14. 商业化

- PRO 一次性内购解锁（去广告、AI 用量、部分实验特性）；用 Play Billing + `QueryProductDetails`。
- 广告开关放服务端：远程配置键 `adsGlobalEnabled / adsBannerNetworkStreamEnabled / adsBannerProEnabled / adsClickGuardEnabled / adsClickGuardWindowSec / adsClickGuardMaxClicks / adsMinLaunchCount`（对齐 1.8.5 新增项），以便不发版调密度并加点击频率保护。
- UMP 同意消息（GDPR/EU）用 Google UMP。
- 明确"无开屏/插屏/横幅"的产品定位（原版标语即无 splash/interstitial/banner，只有激励视频），这是差异化点。

## 15. 安全与隐私基线（对照原版，取其是、改其非）

| 项 | 原版做法 | 复刻建议 |
| --- | --- | --- |
| 明文流量 | `cleartextTrafficPermitted=true` 且信任 user CA | **除非确有内网设备需求，否则关闭明文**；如要支持 http 内网，用 `domain-config` 只对私有网段放开，不放 user CA |
| Provider 导出 | 8 个全非导出 | 保持，且 `NetworkStreamingProvider` 不要对外暴露 |
| MediaLibraryService | 导出且无权限（可被任意应用浏览媒体库） | 加签名级权限或不导出 |
| FileProvider 路径 | `<root-path path="."/>` 过大 | 收敛到 `files/`、`cache/`、`external-files/` |
| 备份 | auth 相关三个文件 + database 全排除，迁移只带 user_prefs | **照抄**，这是个好设计 |
| 本地代理 | 绑 127.0.0.1、无鉴权 | 照抄（保持回环绑定），补充端口随机化与超时 |
| 日志 | release 零 logcat | **不要照抄**，保留 `Log.isLoggable` 白名单并在崩溃时上传 |
| 生物识别保险库 | Keystore + `BiometricPrompt` | 保持 |
| 密钥 | 全用户自填 | **照抄**，绝不在包内放 provider key |
| Lua 脚本 | 用户自选脚本进 mpv 执行 | 保留但明确风险提示与沙箱说明 |
| 广告标识 | 申请 AD_ID 等权限 | 仅在确有广告/归因需要时申请 |

## 16. 构建、签名与分发

- AAB + `abi/density/locale` splits；单 ABI 便于 CI 与问题定位。
- 上传密钥轮换做好（Play App Signing）；给每版保留 mapping 与 `.so` build-id 归档，便于线上崩溃反混淆。
- TV：`android.software.leanback`（原版 `required=false`，即可选）。
- 版本策略：`versionCode` 自增 + `versionName` 渠道后缀（`-playstore`/`-fdroid`）。

## 17. 实施路线图

| 阶段 | 周期 | 目标 | 交付物 | 验收 |
| --- | --- | --- | --- | --- |
| P0 骨架 | 2–3 周 | 工程脚手架、DI、Room、播放器能播本地文件 | `:core:mpv` + `:feature:player` | 播放/暂停/seek/音轨字幕切换、崩溃可回溯 |
| P0 网络存储 | 3–4 周 | WebDAV/SMB/FTP/SFTP + 本地代理 + 文件浏览 | `:core:network` | 列表 <1s、4K 原盘拖动流畅、切换协议无泄漏 |
| P0 下载 | 2–3 周 | 三种引擎 + 前台服务 + 断点续传 | `:core:download` | 杀掉进程后续传、Wi-Fi 限制生效 |
| P1 内容 | 3 周 | 四家字幕 + dandanplay + 本地字幕管理 | `:core:subtitle`、`:core:danmu` | 匹配命中率可度量、无 key 时优雅降级 |
| P1 效果 | 2 周 | Anime4K/HDR/VR/FRC | shader 管理层 | 中端机上可稳定 60fps 开关效果 |
| P1 AI | 3 周 | 端侧 ASR 全链路 + 三家云端 provider | `:core:ai` | 离线生成 10 分钟视频字幕 <15 min（中端机） |
| P1 商业 | 2 周 | PRO 内购 + 远程配置 + 激励视频 | `:feature:billing` | 授权恢复、家族共享、配置灰度生效 |
| P2 音乐 | 4–6 周 | Media3 媒体树 + 三家服务端 | `:core:media3` | 后台播放不中断、小组件与锁屏一致 |
| P2 投屏 | 2–3 周 | DLNA 投/接收 | `:core:dlna` | 投 4K 直通、音频同步 |

## 18. 测试矩阵

- 播放：编码矩阵（H.264/265/AV1/VP9/10bit/DV/HDR10+/DoVi）+ 音频矩阵（DTS-HD/TrueHD/EAC3/Opus/FLAC/DSD）+ 容器矩阵（mkv/mp4/ts/m2ts/iso/rmvb/avi）。
- 网络：协议 × 认证方式 × 大文件 × 断网重连 × 代理。
- 交互：分屏/PiP/旋转/外接键盘/遥控（TV）。
- 兼容性：minSdk 32 起，覆盖 arm64-v8a；Vulkan 不可用时 GL 回退。
- 隐私：备份还原不含凭据；卸载后缓存清理。

## 19. 许可证与合规（开工前必须完成）

| 组件 | 需确认 | 风险 |
| --- | --- | --- |
| mpv / libmpv | GPL-2.0+ / LGPL（以实际打包为准） | 若链接 GPL 部分，整个衍生需要按 GPL 提供源码 |
| FFmpeg | LGPL2.1 或 GPL（取决于 configure：x264/x265/`--enable-gpl`） | 决定法务义务上限 |
| OpenList（若走方案 A） | 上游许可证（含 AGPL 系可能） | 网络分发场景下源码提供义务最重，务必逐条核对 |
| BouncyCastle / TagLib / Media3 / Compose | MIT/Apache 为主 | 保留版权声明 |
| 广告/归因 SDK | 各自条款 + 商店政策 | 儿童类别应用限制 |

交付前动作：核对每个原生构建的 `LICENSE` 生成 `THIRD-PARTY-NOTICES`；若使用 GPL 组件，把源码托管地址写入应用内"关于"页。

## 20. 风险与开放问题

- 158 MB 的 Go 内核是体积与构建链的双重负担，先验证方案 B 是否满足真实场景（多数用户其实只是访问远端 Alist）。
- 原版把音乐、视频、AI、投屏揉在一个包里，复刻建议至少拆两个 artifact，否则设置复杂度会反噬维护。
- 弹幕/歌词/视频站解析的法务与稳定性风险高，做成可下线的远端配置插件，不要硬编码。
- 端侧 ASR 模型体积与商店政策（大文件下载）需要提前规划按需下载。

---

*依据：本工作区 `RE-REPORT.md` 与 `RE-evidence/` 下的实测记录（JNI 符号表、Room DDL、Go 构建元数据、协议主机清单、真机观测）。文中所有"原版实现"表述均来自这些证据，未包含任何反编译代码的原文。*
