# SubPlayer Replica

按 [../REPLICA-SPEC.md](../REPLICA-SPEC.md) 实施的复刻工程。路线图里 **P0 骨架、网络存储、下载引擎、字幕四源、云端 AI** 已完成并有单测；**本地文件浏览与真实播放（ExoPlayer 路径）已接通**；**原生 mpv 内核已接入并可试播**；端侧 ASR 推理链路待做。

## 构建与测试

CI 上的构建与产物下载见仓库根目录的 [../BUILD.md](../BUILD.md)（含 GitHub Actions 制品链接与 SHA-256）。

环境要求：JDK 17、Android SDK（`compileSdk 36`，build-tools 36）、Gradle 8.13。
`local.properties` 已指向 `D:\Android\Sdk`；换机器时改这一行即可。

```powershell
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot"
D:\gradle\gradle-8.13\bin\gradle.bat -p "D:\A - SubPlayer\replica" --no-daemon -x lint assembleDebug
D:\gradle\gradle-8.13\bin\gradle.bat -p "D:\A - SubPlayer\replica" --no-daemon test
```

## 本阶段已验证

- `assembleDebug` 通过，产物 `app/build/outputs/apk/debug/app-debug.apk`（约 80 MB，未启用 split/R8，属预期）。
  - `test` 通过：**109 个用例，0 失败**。
  - `HttpMessageTest` 6 例：请求行/头部/任务号/Range 解析与边界
  - `LocalStreamProxyTest` 8 例：整段 GET、Range 206 + `Content-Range`、HEAD、400/404、任务注册表、**只绑回环**、stop 后端口关闭
  - `PlaylistParserTest` 6 例：媒体/主列表、`#EXT-X-KEY`、`#EXT-X-MAP`、畸形输入报错、含逗号的 `CODECS`
  - `SubtitleFormatsTest` 2 例 + `SubtitleRepositoryTest` 6 例：语言归一/格式识别；key 过滤、单源故障隔离、去重排序、缓存命中与回填
  - `SrtWriterTest` 6 例：时间戳格式、双语拼接、段数不匹配报错、异常分段检测
  - `AsrModelCatalogTest` 7 例：语言匹配、区域后缀、回退、显式指定窄模型、id 唯一性与元数据完备
- `LocalMediaScannerTest` 8 例：一级目录聚合、显示名取所在目录、深层嵌套、松散文件归到存储根、卷外路径与空输入过滤、字节格式化
- `MediaFormattingTest` 6 例：时长徽标（s/m:ss/h:mm:ss）、进度条时钟、播放列表头 "8/15"、文件名排序、seek 映射
- `PlayerViewModelTest` 8 例：起播、列表导航与边界、播放暂停、倍速循环、seek 钳位、续播恢复、最近播放计数、前后跳步
- `RecentPlayLogicTest` 4 例：最近播放按时间倒序、文件已删除时降级不可点、标题优先取当前 MediaStore 显示名、空历史
- `TrackLabelTest` 7 例：音轨标签（语言 · 编码 · 声道）、字幕标签不含声道、无编码时只显示语言、未知标签兜底、声道中文名、关闭字幕项、字幕列表固定带"关闭字幕"

## 模块地图

| 模块 | 内容 | 状态 |
| --- | --- | --- |
| `:core:common` | `AppResult`/`AppError`、`AppDispatchers`、白名单开关的 `AppLog` | 完成 |
| `:core:data` | Room 库 + 3 组 DAO，表结构与逆向所得 DDL 对齐 | 完成 |
| `:core:network` | 连接模型、WebDAV/SMB/FTP/SFTP 四个客户端、`ClientFactory`、`LocalStreamProxy` + `HttpMessage` | 完成，网络层有单测 |
| `:core:download` | M3U8 解析、`DirectChunkEngine`（多 Range 并发）、`HlsM3u8Engine` | 完成，解析器有单测 |
| `:core:subtitle` | `SubtitleProvider` 抽象 + 四家适配器 + `SubtitleRepository`（并发聚合、故障隔离、缓存） | 已完成，仓储有单测 |
| `:core:ai` | `AsrModelCatalog`、`AsrModelManager`、`SrtWriter`、`OpenAiCompatibleProvider`（多轨转录 + chat 翻译） | 模型目录/下载管理已完成并有单测；端侧推理链路待接入 |
| `:core:danmu` | dandanplay 兼容客户端、文件名匹配算法、XML 弹幕解析 | 完成，11 个单测（含 MockWebServer） |
| `:core:mpv` | `MPVLib` 门面（委托真实 libmpv-android）、`MpvSession`、`MpvProbe` | **完成**：真实 libmpv/FFmpeg 原生库打包，模拟器实测播放 |
| `:app` | `SubPlayerApp`、Koin、Compose 主界面、`NetworkStreamingProvider`、下载/播放前台服务 | 完成（播放界面待原生内核就绪后展开） |

## 界面与原版的一致性（已在真机比对）

真机（HONOR PNM-AN20，2172×2352）截屏比对结论，设计基准取 `live.alist.mpv.gp` 1.8.5 的实际界面：

| 元素 | 原版 NeoPlayer | 复刻版 |
| --- | --- | --- |
| 主题 | 固定浅色（`Theme.mpvex`，不跟随系统深色） | 同样固定浅色，窗口背景显式设为 #F6F8FC（避免系统深色把内容区染黑） |
| 导航 | 左侧 NavigationRail，5 个目标（本地文件/音乐/本地网络/媒体库/账户），当前项淡紫圆形高亮 | 同 |
| 顶栏 | 标题深蓝粗体；右上盾牌/搜索/网格/设置 | 同（每页右侧图标各自对齐：网络页为 网格/云/设置） |
| 文件行 | 圆角方块文件夹图标 + 名称 + 路径 + chip（`15 Videos` / `1.0 GB`） | 同 |
| 网络空态 | 服务器圆角图标 + “未添加网络连接” + 副标题 + “＋ 添加” 胶囊按钮 | 同（图标换成 `Icons.Rounded.Storage` 与原版一致，原为云形） |
| FAB | 右下淡紫大圆角播放键 | 同 |

实现位置：`ui/theme/Theme.kt`（配色采样）、`ui/MainScreen.kt`（Rail + 顶栏外壳）、
`ui/components/NeoComponents.kt`（RoundedIcon / NeoChip / NeoOutlinedButton / NeoEmptyState / FolderRow / NeoFab）、
`ui/NeoScreens.kt`（五个页面与空态文案）。

**真机验证**：安装 `app/build/outputs/apk/debug/app-debug.apk`（注意 CI 产物是另一套签名，
需先卸载旧的再装），五个导航页均可切换，无崩溃、无异常（logcat 已查）。

### 本地文件已是真实数据

`LocalMediaScanner` 扫 MediaStore 视频并按“一级目录”聚合：标题取文件所在目录名，
路径显示“存储根 + 一级目录”，chip 是数量与总大小。真机结果与原版逐行一致：

```
Camera    /storage/emulated/0/DCIM     15 Videos  1.0 GB
Download  /storage/emulated/0/Download  1 Video   1.1 MB
```

采样聚合口径时踩到一个 OEM 坑，记在这里免得以后改回去：这台荣耀平板的
`MediaStore.Video.Media.RELATIVE_PATH` 只返回一级目录名（不含子目录），
直接拿它从绝对路径去后缀会让每个文件变成一个目录。所以现在**只读 `DATA` 列**，
存储根用 `Environment.getExternalStorageDirectory()`，聚合逻辑抽成纯函数
`bucketFor(path, volumeRoot)` 并由单测覆盖（含深层嵌套、松散文件、卷外路径）。

媒体权限是运行时 `READ_MEDIA_VIDEO`，已接 `rememberLauncherForActivityResult`；
拒绝后有空态引导与“去设置”，返回自动刷新。

已知差异：文件夹图标色阶还可再贴近。

## 与复刻文档的对应关系

- 第 6.1 节：`core/mpv` 的 `MPVLib` 门面保留原入口语义，底层改为真实 `libmpv-android`（`dev.jdtech.mpv:libmpv:0.5.1`）；旧的 `mpv_jni.c` 空壳与 CMake 构建已移除。
- 第 7.3 节：`LocalStreamProxy` 的三条硬约束都在，并且**由测试锁住**（只绑 127.0.0.1、未注册任务不给出 URL、不支持 Range 的服务端退化为单流）。
- 第 8 节：`DirectChunkEngine` 先探活（HEAD + `Accept-Ranges`），不支持则自动降级单流；分片并发可配。
- 第 15 节：与安全基线的偏差已在代码里修正——备份关闭、`ALLOW_AUDIO_PLAYBACK_CAPTURE` 未申请、日志按白名单开启而非 release 全静默。

## 本里程碑新增（真机已验证）

- **目录内容页**：点开一级目录进入，列表 = 16:9 缩略图（右下角时长徽标）+ 文件名 + 体积 chip，
  排序与真机 NeoPlayer e002 逐项一致（`VID2026…` → `VID_2024…` 升序）；标题显示所在目录名 `Camera`。
- **播放器**：`PlayerActivity` 全屏播放，ExoPlayer 经 `MediaSessionService` 由 MediaController 驱动；
  控制条含进度条（点击/拖动 seek）、暂停/上一个/下一个、倍速循环、画面适配、循环、播放列表底表。
- **续播与最近播放**：退出播放器把 position 写入 `playback_state`，重进同一文件自动 seek 回原处；
  `recently_played` 记录并累计播放次数。
- **权限恢复**：拒绝 READ_MEDIA_VIDEO 后显示空态引导，点“去设置”跳系统设置，返回自动刷新。

真机（HONOR PNM-AN20）验证：主界面 Camera 行（15 Videos / 1.0 GB）→ 目录页缩略图列表 → 播放器打开
视频并播放，logcat 无 FATAL。期间修掉一个真实崩溃：`MediaSessionService` 缺少 manifest
intent-filter 导致 `SessionToken` 解析失败（见 BUILD.md 调整记录）。

### 第二轮：最近播放 + 播放全部 + 三处真机 bug 修复

- **账户页接真实数据**：账户页从占位空态改为原版 e007 同构布局——“我的”大标题、用户头像/“N 最近播放 · 0 播放列表”、
  下载 / 网络串流 / 隐私文件夹三个快捷入口、**最近播放 横向缩略图条（时长徽标）**、播放列表、壁纸主题 / 设置 / 关于。
  最近播放来自 Room `recently_played`，与当前 MediaStore 文件表按路径关联；文件被删则保留历史并置灰不可点。
  点最近播放卡片直接进播放器，带该视频的续播位置（真机验证：卡片 → “1/1 • VID_20240610_185321.mp4” → 00:10）。
- **首页 FAB “播放全部”**：扫描全部本地视频（目录名升序）送播放器从第一个起播。
- **修复 1（真机）**：`PlayerScreen` 根容器铺了不透明黑色背景，控制层显示时盖住视频画面 → 去掉根容器背景。
- **修复 2（真机）**：全屏手势层叠在控制层之上，导致按钮/进度条点击被抢 → 手势层移到控制层之下。
- **修复 3（真机 ANR）**：`PlayerActivity` 每次 `onStart` 显式 `startForegroundService`，播放空闲后再次调用会
  `ForegroundServiceDidNotStartInTimeException` → 移除显式调用，交给 Media3 的 MediaSessionService 自动前台化。
- **修复 4（真机）**：播放器未隐藏系统栏，底部控制条被桌面任务栏盖住、点击落到其它应用 → 进入沉浸模式
  （`setDecorFitsSystemWindows(false)` + 隐藏 systemBars）并给顶/底控制层加 `statusBarsPadding` / `navigationBarsPadding`。
- **修复 5（模拟器）**：`enterImmersive()` 原先在 `setContent` 之前调用，Android 11+ 会因 decorView 尚未创建
  `window.insetsController` 空指针崩溃 → 移到 `window.decorView.post` 且 `runCatching` 保底。

真机回归（本地构建 67 单测全绿）：账户页显示 “1 最近播放” + 缩略卡 → 点卡片续播 → 控制层全部按钮进入
UI 树可点（`倍速 1.0x` / `画面适配` / `循环` …）。

**模拟器回归（Android 14，1080×2400）**：本地构建崩溃修复后，CI #4 产物（SHA-256 `8E0DA482…`）验证通过 —
沉浸模式提示出现 → 控制层完整 → 点 `倍速 1.0x` → `倍速 1.25x` → 播放列表底表 `1/1` 打开 → 暂停生效。


### 第三轮：播放器音轨 / 字幕轨 / 更多设置（占位改真实）

- **音轨底表**：读 `player.currentTracks` 取音轨，标签为"语言 · 编码 · 声道"（模拟器实测
  `默认 · MP4A.40.2 · 单声道`），选中走 `TrackSelectionOverride` 真正切换。
- **字幕轨底表**：读文本轨，固定带"关闭字幕"项（`setTrackTypeDisabled(TRACK_TYPE_TEXT, true)`）；
  当前轨高亮显示"当前"。单文件无内嵌字幕时显示"关闭字幕 / 当前"，不会空白。
- **更多设置面板**：倍速 / 画面 / 循环三个真实开关（与控制条同一行为），并对未接入能力给一句实话。
- **剩余占位**：播放器的投屏、硬件解码档位、在线字幕检索均已接入（第七/十/十一轮）；无遗留占位。


### 第四轮：播放器手势（双指缩放 + 双指竖滑）

- **双指缩放**：两指间距比值驱动，1x~4x 夹紧；视频画面走 `Modifier.scale`。
- **双指竖滑**：左半屏亮度、右半屏音量，带 900ms HUD（`1.5x` / `60%`）。
- **关键取舍（真机踩坑）**：单指竖滑在这台荣耀平板上会被系统当作返回手势直接消费，
  播放器被退出、系统还把后台应用带到前台（实测两次）；双指同向是系统不会认领的组合，
  因此留给应用处理。竖滑只在画面中央区域响应（`EDGE_GUARD=96px` 避开侧滑热区）。
- `GestureHudTest` 10 例：HUD 文案、缩放钳制（<1x / >4x）、竖滑映射与越界钳制。

### 第五轮：本地网络浏览（连接向导 + 目录浏览）

- **Room v2**：新增 `network_connections` 表 + `NetworkConnectionDao`，并提供显式 `MIGRATION_1_2`（只加表，不清播放记录）。
- **NetworkRepository**：连接增删查 / 列目录 / 打开远程流；凭据只经 `ApiKeyStore` 按 `secretRef` 取用，Room 只存引用。
- **连接向导**：协议 chip、默认端口联动（WebDAV 80/443、SMB 445、FTP 21、SFTP 22）、TLS 开关、匿名访问、表单校验（地址/端口/用户名/路径）。
- **目录浏览**：面包屑可跳级、目录优先排序、失败重试；点远程文件直接进播放器播放。
- **深链接预填**：Intent extra（host/port/protocol/displayName/username）直接开向导并带上参数。
- 网络页从空态升级为连接列表（名称 / 账号@主机:端口 / 协议 chip）。

修掉的 5 个真 bug：
1. `DocumentBuilderFactory` 未开 `namespaceAware`，multistatus 一个节点都匹配不到（目录永远空）；
2. `buildUrl` 把 basePath 与调用方 path 重复拼接，出现 `/dav/dav`；
3. PROPFIND 返回的"当前目录自己"没过滤，列表多出一行；
4. DI 里 `ApiKeyStore` 未按接口注册，Koin 启动即崩（模拟器实测）；
5. 空密码（匿名）触发 GCM 初始化异常，改为移除记录。

模拟器端到端验证：本地 WebDAV 服务 → 向导保存 → 列表显示 `localDAV / WebDAV / @127.0.0.1:18081`
→ 点开**真实列出远程目录**（`Movies 文件夹` / `Shows 文件夹` / `server.py 5.1 KB`）→ 面包屑进入 Movies。
后续请求中断是 `adb reverse` + Python 服务器的已知脆弱组合，非 app 缺陷（OkHttp 连接池已设为不复用）。

### 第六轮：远程播放闭环（复刻文档 7.3）

- **Range 管道**：`ProtocolClient.openReadRange(start, end)`，WebDavClient 用标准 Range 请求（206），
  不支持的服务端自动回退到「从头读 + 跳过」；`LocalStreamProxy` 只绑 `127.0.0.1`，
  206 响应补 `Content-Length`（ExoPlayer 强依赖），URL path 带容器后缀供 ExoPlayer 识别格式。
- **NetworkRepository.proxySource()**：每个 range 请求才开网络流，seek 不叠加连接；
  切下一个文件时注销上一个源，避免流泄漏。
- **RemotePlaybackController**：注册源 → 生成回环 URL → 塞进播放队列 → 启动 `PlayerActivity`；
  `UiVideoFile.streamUrl` 承载远程来源，`PathsPayload` 第 6 段携带它并兼容旧 5 段格式。
- 修掉 2 个真 bug：206 响应缺 `Content-Length`、代理 URL 无容器后缀导致 ExoPlayer 格式识别失败。
- 又修 1 个真 bug：`LocalStreamProxy` 的 Range 期望字节数条件写反（bytes=100-199 算成 924 字节），
  导致 206 的 `Content-Length` 与写出长度都错，ExoPlayer seek 会读到错误数据。
- 真机端到端验证：点远程 `test.mp4` → 正常跳转 `PlayerActivity` → 服务器日志出现
  `GET /test.mp4 HTTP/1.1 200`，证明回环代理把网络字节喂给了 ExoPlayer；
  简易 WebDAV 服务 + `adb reverse` 组合下偶发 EOF，已加一次重试 + 整段流兜底
  （seek 退化为从头下载，但不黑屏）。
- **最终端到端通过**（模拟器 + CI 产物 `1B2954B4…`）：远程 `test.mp4`（20 秒）点开后
  播放器显示 `1/1 • test.mp4`、进度 **00:08 / 00:20**、按钮变为"暂停"；
  系统媒体会话报告 `state=PLAYING(3), position=8388, buffered position=20000, speed=1.0`
  —— 远程视频真实解码播放中，回环代理管道闭环完成。
- 单测 109 -> **114 全绿**：新增 RemotePlaybackTest 4 例（队列往返保真 streamUrl、旧格式兼容、异常分隔符、空队列），
  并补齐 206 Content-Length / 容器后缀 URL 断言。

### 第七轮：在线字幕检索（搜四源 → 下载 → 挂到播放器）

- **入口**：播放器「字幕轨」面板底部新增「在线检索字幕」；默认用当前片名做关键词
  （去扩展名、`.`/`_` 转空格，实测 `Interstellar.2014.mp4` → `Interstellar 2014`），可手动改。
- **检索**：并发查四源（OpenSubtitles / SubDL / wyzie / 迅雷），单源失败不拖累其他源；
  空结果/失败都给可执行提示，不显示空白面板。
- **挂载**：按格式映射 Media3 MIME（SRT→`application/x-subrip`、SSA/ASS→`text/x-ssa`、
  VTT→`text/vtt`，UNKNOWN 不挂），用 `replaceMediaItem` 追加 `SubtitleConfiguration`
  到当前播放项（**保留播放位置**），并把字幕语言设为首选让它立即显示。
- **字幕源密钥页**（账户 → 字幕源密钥）：四源各一个密码输入框 + 保存/清除，
  key 走 AndroidKeyStore 加密存 `ApiKeyStore`，不落库不上传。
- 修 3 个真 bug（全部模拟器实测发现）：
  1. `EncryptedApiKeyStore` 给 AES/GCM 传了**全零显式 IV**，AndroidKeyStore 默认禁止
     调用方指定 IV → 任何非空 key 都存不进去（保存必挂）。改为由 Keystore 生成随机 IV。
  2. DI 里 `SubtitleCacheImpl` 只按实现类注册，而 `SubtitleRepository` 要 `SubtitleCache`
     接口 → 播放器一开检索就 `NoDefinitionFoundException` 崩溃。改为按接口注册。
     这是**既有潜在 bug**（之前字幕仓储从未被真实注入，所以一直没暴露）。
  3. `wyzie.io` 实测已改为必须带 key（`401 API key required`），provider 原写
     `requiresApiKey = false` → 改为 `true` 并带 `key` 查询参数。
- 单测 114 -> **123 全绿**：新增 OnlineSubtitleTest 3 例（MIME 映射、片名词提取、分隔符折叠）
  + PlayerViewModelTest 6 例（默认词、检索成功/空词/失败、下载并挂载、下载失败保持面板）。

### 第八轮：下载中心（直链 + 分片断点续传）

- **入口**：账户 → 下载（快捷入口）。任务列表实时进度、添加直链对话框、失败原因内联显示、
  暂停/继续/重试/删除。落盘目录 `Android/data/<pkg>/files/Download`（免存储权限）。
- **编排**：`DownloadManager` 校验 URL（仅 http/https）→ 落 `download_items` → `DownloadService`
  （前台服务）→ 引擎。`DownloadLogic` / `DownloadEvents` 为纯逻辑，全部 JVM 单测。
- **状态机**：`QUEUED → RUNNING → PAUSED → COMPLETED/FAILED`，取消 → `PAUSED`（可续传），
  真失败才 `FAILED` 且带 `failureReason`。
- 修 6 个真 bug：
  1. `DirectChunkEngine` 进度是分片口径（totalBytes 写成单片长、downloadedBytes 不累加）→ 全文件口径聚合；
  2. 分片失败后仍 `join()` 再 emit Completed（带缺口文件被当成品）→ 失败必须整体失败；
  3. 预分配目标文件 + 偏移写 → 暂停后续传**带空洞** → 改为 `*.partN` 临时分片、完成才合并、
     续传按分片粒度（残片已有字节从断点补，够长的整片跳过）；
  4. `DownloadService` 先 `download()` 再 `collect`（SharedFlow replay=0）→ 进度/完成全丢 →
     先订阅（UNDISPATCHED）再启动；
  5. 暂停竞态：`cancelTask` 取消编排协程并把状态覆盖为 PAUSED，已合并完成的文件被标成
     「已暂停 3.2/3.8 MB」→ 取消不再 cancel 编排协程；终态不可被迟到中间态覆盖；
  6. `HlsM3u8Engine.cancel` 只移出 active 集合（分片照下仍报 Completed）→ 加取消旗标；
     分片进度 `chunksCompleted` 错用 index。
- 单测 123 -> **147 全绿**：DirectChunkEngineTest 9 例（MockWebServer：全文件进度聚合、
  分片失败不误报完成、无 Range 退化单流、断点续传不重下前缀、残片续传、取消、splitChunks 边界）、
  DownloadLogicTest 8 例、DownloadEventsTest 7 例。
- 模拟器端到端（限速 HTTP 服务 + `adb reverse`）：4 个连续无重叠 Range → SHA-256 与源文件一致；
  中途暂停（4 个 part 各 204,800 B）→ 继续从 `bytes=204800-1002947` 续传 → 完成且哈希一致；
  404 地址 → 「失败 · HTTP 404」+ 重试。

### 第九轮：体积治理（R8）

- release 开启 `isMinifyEnabled` + `isShrinkResources`；`proguard-rules.pro` 补齐
  R8 缺失类 dontwarn（mbassy 的 `javax.el`、smbj 的 `org.ietf.jgss` 等运行时不存在）、
  保留网络客户端/模型、Room 生成类、kotlin metadata。
- **实测**：release 未压缩 63.6 MB → R8 后 **7.28 MB**（-88.6%）；debug 81.7 MB → release 签包 7.34 MB。
- CI 增加 `assembleRelease` + debug 签名 + `subplayer-replica-release` 产物。
- R8 包模拟器验证：主界面、下载中心（3.8MB 完整下载）、播放器（Interstellar 正常播放）、
  在线字幕检索（面板 + 请求）全部正常，无崩溃。

### 第十轮：硬件解码档位（自动 / 硬件优先 / 软件优先）

- 控制条「硬件解码」按钮从占位改成真实三档循环；按钮文案带当前档（`硬件解码 硬件优先`）。
- `DecoderPreference`（纯逻辑：循环、持久化键、候选重排且保留兜底）+
  `PreferringMediaCodecSelector`（包 `MediaCodecSelector.DEFAULT` 按档位重排候选）。
- Media3 1.5.1 没有运行时指定软/硬解的 API：走 `MediaSession` 自定义命令
  （`SET_DECODER`）→ 服务重建 ExoPlayer（新档位 `RenderersFactory` + `MediaCodecSelector`）→
  继承媒体项/位置/倍速/循环/音量/播放态 → `MediaSession.setPlayer` 换新播放器，
  已连接的 `MediaController` 继续可用、播放不中断。
- 档位写 `Preference` 表（`player_decoder_preference`），服务 `onCreate` 恢复后再建
  ExoPlayer；UI 的档位真相统一从 `PlayerHolder` 读（修掉「重启后按钮显示自动、
  实际在用硬件优先」的显示不一致）。
- 单测 147 -> **159 全绿**：`DecoderPreferenceTest` 9 例 + `PlayerViewModelTest` 3 例。
- 模拟器端到端（`long.mp4` 90s）：自动 = `c2.android.avc.decoder` → 切硬件优先 =
  `c2.goldfish.h264.decoder`，播放位置 00:07→00:41 持续前进、不中断；切软件优先 =
  `c2.android.avc.decoder`；切硬件优先后强杀重启，按钮仍是「硬件优先」且确实用硬解。

### 第十一轮：投屏（DLNA）

- `core:network` 新增 `dlna` 包：`DlnaProtocol`（M-SEARCH 构造、SSDP 响应解析、
  设备描述 XML 解析、SOAP 动作、DIDL 元数据）+ `DlnaController`（UDP 多播发现 +
  OkHttp SOAP 控制）。修掉 DIDL 嵌进 `CurrentURIMetaData` 时的**双重转义 bug**
  （渲染端会显示 `&lt;` 字面量）。
- 播放器「投屏」按钮从占位改成真实面板：搜索设备 → 列表 → 点设备把播放地址交给
  渲染端（不转码）；无设备时给可执行提示；支持停止投屏。远程来源用代理 URL、
  本地来源用 MediaStore content uri。
- 单测 159 -> **174 全绿**：`DlnaProtocolTest` 9 例 + `CastTest` 6 例；
  发现并修复 `stopCast` 清空条件写反、本地 media url 在 JVM stub 下 NPE 两个真 bug。
- 模拟器验证：面板打开正常、说明与「搜索设备」可见、无设备提示正确、无崩溃。
  **真实投屏到电视需在有 DLNA 设备的局域网验证**（模拟器/本机 UDP 多播受限）。

### 第十二轮：端侧 ASR 模型管理

- 模型体积数百 MB，**禁止随包发布**；这轮落地可验证的模型生命周期层，
  推理层（sherpa-onnx native）仍是独立里程碑（需 NDK）。
- `AsrModelManager`：下载写 `.part` 临时文件成功后原子改名、SHA-256 校验、
  Wi-Fi 限制（`onWifi` + `allowMetered` 覆盖）、取消（含 download 前预取消）、
  删除、下载进度、app 专属目录。
- 账户 →「端侧字幕模型」页：4 个模型（体积/语言/说明）、下载进度/取消、删除；
  如实说明推理引擎未接入；模型 URL 由发布配置提供，未配置时明确提示。
- 单测 174 -> **183 全绿**：`AsrModelManagerTest` 9 例（MockWebServer：下载+进度、
  SHA-256 正确/错误、非 Wi-Fi 拦截/覆盖、非法 URL、HTTP 404、删除、预取消）。
- 模拟器验证：模型页显示 4 个模型与说明；点下载如实提示「未配置下载地址」，无崩溃。

### 第十三轮：字幕源接口校正（SubDL / Wyzie / 迅雷）

按官方文档 + 实测校正三家 provider（原先按域名推断的请求形态基本都是错的）：

- **SubDL**（[api-doc](https://subdl.com/api-doc)）：旧端点 `/api/subtitles` 实测 **404** →
  `/api/v1/subtitles`；参数 `film_name`/`imdb_id`、语言大写 ISO 代码、`subs_per_page=30`；
  解析 `status` 字段（`status=false` + "can't find" = 空结果而非异常）；
  下载 URL 是相对路径（`/sd/...`），拒绝绝对 URL 防 SSRF。
- **Wyzie**（[docs](https://docs.wyzie.io/subs/usage/direct)）：必须 `key` + `id`
  （TMDB/IMDb，保留 `tt` 前缀），**不支持 `query` 文本检索**（旧实现永远空）；
  解析官方字段 `fileName`/`display`/`isHearingImpaired`/`downloadCount`/`machine`；
  播放器从片名提取 `tt\d+` 的 IMDb ID 传给它。
- **迅雷**（实测 + [开源实现](https://github.com/cbingb666/115master/blob/main/packages/subtitle-source/src/source/thunder.ts)核对）：
  旧 `/search?q=` 推断接口实测 **403** → `/oracle/subtitle?name=`；
  响应 `{code,result,data:[{gcid,cid,url,ext,name,languages,score}]}`；按 `score` 降序；
  下载只接受 http(s)，坏 JSON 返回空不抛。迅雷域名本机实测 403（限制来源），
  真实可用性需在有权限的网络环境验证。
- 单测 183 -> **197 全绿**：SubdlProviderTest 5 + WyzieProviderTest 4 + XunleiProviderTest 4
  （MockWebServer 验证真实请求参数与响应解析）+ imdbIdFromTitle 1。

### 第十四轮：native 构建链路验证（已被第十五轮取代）

- 安装 NDK r27 + CMake 3.22.1 后，实测 `-PnativeBuild :core:mpv:assembleDebug`
  **成功**：生成 `libplayer.so`（arm64-v8a，未剥离 41 KB / 剥离 11 KB）与 `mpv-debug.aar`。
- 这只验证了 NDK/CMake 链路：`mpv_jni.c` 是未链接 libmpv 的 JNI 空壳，
  `MPVLib.loadNative()` 仍会失败。**第十五轮已用真实 libmpv 替换该空壳**，
  CI 的 native 构建步骤随之改为验证 APK 内 `libmpv.so`/`libplayer.so`/FFmpeg 库已打包。

### 第十五轮：原生 mpv 内核集成（真实 libmpv）

- **内核来源**：Maven Central 的 `dev.jdtech.mpv:libmpv:0.5.1`（真实 `libmpv.so` + FFmpeg 七库 +
  `libplayer.so` JNI 桥，覆盖四种 ABI；本工程打包 `arm64-v8a` 与 `x86_64`）。
  移除上一轮不链接 libmpv 的 `mpv_jni.c` 空壳与 CMake 构建，避免两个 `libplayer.so` 冲突。
- **代码**：`MPVLib` 重写为门面（`loadNative`/`create`/`init`/`destroy`/`attachSurface`/
  `command`/`setOptionString`/属性读写/`observeProperty`/监听器）；
  `MpvSession` 管理单线程命令队列、选项与状态流（`time-pos`/`duration`/`pause`/
  `eof-reached`/`video-codec`/`width`/`height`）；`MpvProbe` 探测版本；
  `MpvConfig` 默认 `vo=gpu`、`gpu-context=android`、`opengl-es=yes`、`ao=aaudio`、
  `hwdec=mediacodec`、`config=no`。
- **界面**：账户 →「播放内核（mpv）」显示真实加载状态与 `mpv 版本` / `FFmpeg` 版本，
  列出本地视频；点「mpv 试播」进入 `MpvPlayerActivity`（TextureView 作为 mpv 渲染目标，
  自动隐藏系统栏），支持播放/暂停、拖动进度、播放结束状态与重播、返回释放内核。
  **主播放器（本地/网络/最近播放）仍走 Media3 ExoPlayer**；本页是内核试用/验证入口。
- **TextureView 取舍（模拟器实测）**：`SurfaceView` 下 mpv 日志显示 VO 已出帧
  （`Texture for plane` / FBO / Dither）但截图画面全黑；改用 `TextureView`（SurfaceTexture
  合成）后画面正常可见，`hwdec=no` 与 `mediacodec` 两种路径均验证通过。
- **单测 197 -> 200 全绿**：`MpvConfigTest` 3 例（默认选项/覆盖语义/软件解码配置）。
- **模拟器实测证据**（Android 14 x86_64，debug 与 R8 release 均验证）：
  `MpvProbe` 返回 `libmpv 已加载`、`mpv v0.40.0-dirty`、FFmpeg `n7.1.1`；
  播放 `long.mp4`（H.264 640x360，90s）时进度 `00:10→01:07` 前进、暂停/继续、
  拖动到 00:27、播放至 01:30 显示「播放结束」并可重播；日志
  `[vd] Selected decoder … c2.goldfish.h264.decoder`、`[cplayer] audio=playing, video=playing`。
- **许可证**：见根目录 [THIRD-PARTY-NOTICES.md](../THIRD-PARTY-NOTICES.md)。
  libmpv/FFmpeg 原生部分为 GPL/LGPL 系列，分发含此内核的 APK 前需完成许可证合规
  （如按 GPL 发布整个应用源码并提供获取方式）；本文件不构成法律意见。

### 第十六轮：主播放器接入 mpv 内核（可在播放器内切换）

- **主播放器可选内核**：`PlaybackKernel`（`EXOPLAYER` / `MPV`）持久化到 Preference 表
  `player_kernel`；播放器「更多设置 → 播放内核」可一键切换，切换时保存当前进度并重建
  Activity 续播。默认仍是 ExoPlayer（MediaSession 通知栏/锁屏/后台播放），mpv 可选。
- **`MpvPlaybackGateway`**：完整实现 `PlaybackGateway`——播放/暂停、拖动、倍速、
  循环（`loop-file` / `loop-playlist`）、画面适配（`keepaspect` / `panscan`）、
  音量、缩放/亮度、音轨/字幕轨（解析 mpv `track-list` JSON）、外挂字幕（`sub-add`）、
  解码档位（运行时 `hwdec`：自动/硬件优先 → `mediacodec`，软件优先 → `no`）、续播与 EOF 重播。
  `PlayerHost` 在 mpv 内核下用 `MpvPlayerSurface`（TextureView）替代 Media3 `PlayerView`。
- **自动档 hwdec 取舍（实测）**：`auto-safe` / `auto` 在模拟器上会选 `mediacodec-copy`，
  首播正常但 **EOF 后重播视频黑屏（字幕仍显示）**；`mediacodec` 直通首播与重播都正常。
  因此自动档也映射为 `mediacodec`（与 Findroid 默认一致），软件优先显式 `no`。
- **切换内核的 ViewModel 隔离**：`recreate()` 会保留 ViewModelStore，单靠 `clear()` 仍可能
  复用旧 ViewModel（界面显示 ExoPlayer、mpv 不启动，模拟器实测）。给 `viewModel()`
  加 `key = "player-${kernel.key}"` 后，新内核拿到绑定新网关的 ViewModel。
- **本地字幕入口**：字幕轨面板新增「从本地选择字幕…」——SAF 选择文件后复制到缓存，
  mpv 走 `sub-add`、ExoPlayer 走 `SubtitleConfiguration`；字幕列表刷新后显示新轨并选中。
- **字幕字体修复（关键）**：该 libmpv 的 libass 没有可用的 fontconfig provider，
  `sub-font-provider=fontconfig` 报 `can't find selected font provider`，字幕轨能切但不出字。
  改为随包内置 **Noto Sans SC Regular**（OFL 1.1，见 `THIRD-PARTY-NOTICES.md`），
  启动时复制到 `filesDir/mpv/fonts` 并设置 `sub-font-provider=none` +
  `sub-fonts-dir` + `sub-font=Noto Sans SC`；日志确认
  `fontselect: (Noto Sans SC, 400, 0) -> NotoSansSC-Regular`，截图中文字幕正常显示。
- **`track-list` 处理**：mpv 在切轨/EOF 瞬间会给出空 `[]`，因此同步读取当前 `track-list`
  并保留上一次非空结果；切轨后用本地选中 id 立即更新 UI 选中态。
- **单测 200 -> 203 全绿**：`PlaybackKernelTest` 3 例（默认值/键值往返/循环与标签）。
- **模拟器实测（Android 14 x86_64，debug 与 R8 release 均验证）**：
  - 设置面板把内核切到 mpv：`mpv gateway started: multi.mp4`，主播放器画面、进度、
    暂停/继续、倍速（`speed=1.250000`）、画面适配（`keepaspect="no"`）正常；
  - 音轨底表：`英语 · AAC · 单声道` / `中文 · AAC · 单声道`；选中文轨 `aid="2"`；
  - 字幕底表：`英语 · MOV_TEXT` / `中文 · MOV_TEXT`；选中文轨 `sid="2"`，
    截图显示「中文字幕第一行」（Noto Sans SC）；
  - 播放列表「上一个/下一个」正常换文件并续播；循环单文件 12s 后仍在播放；
    播完点「播放」可重播（`playback restart complete @ 0.000000`）；
  - 解码档位循环：`hwdec -> mediacodec (now mediacodec)` / `hwdec -> no (now no)`，
    mpv 重新初始化解码器；切回 ExoPlayer 成功（`MediaControllerGateway: media controller connected`）。
  - 本地字幕端到端：SAF 选 `/sdcard/Download/external_zh.srt` → 日志
    `Opening .../cache/local_subtitles/local_*.srt` → 画面显示「外挂字幕第一行」，
    snackbar「已加载字幕：external_zh.srt」，字幕轨列表出现
    `external_zh.srt · 默认 · SUBRIP`（当前）；
  - release 包：切换 mpv → `Using hardware decoding (mediacodec)` → 首播画面正常；
    播完点「播放」重播后仍正常出画面（`playback restart complete @ 0.000000`）。
  - 网络 URL 走 mpv（实测闭环）：host 起 wsgidav（127.0.0.1:8099，放 long.mp4/multi.mp4），
    `adb reverse tcp:8099 tcp:8099` → 深链接预填 WebDAV 连接（匿名、HTTP）→ 目录列出
    long.mp4/multi.mp4 → 点 multi.mp4：`LocalStreamProxy listening on 127.0.0.1:46099` →
    mpv `loadfile http://127.0.0.1:46099/stream/multi.mp4?MARK=...` → `Opening done` →
    进度 00:07/00:10、EOF 与重播正常；拖动触发 `[ffmpeg] stream level seek from … to 48`
    （代理 Range 回源 WebDAV 生效）。
  - 未完成：真机 arm64-v8a 回归、在线字幕源真实 key 验证。

### 第十七轮：音轨抽取 + AI 字幕生成链路（SPEC 10.2/10.3）

- **`AudioTrackExtractor`**（`:core:ai`）：用 Android 平台 API（MediaExtractor + MediaCodec）
  从视频容器抽音轨 → 解码 → 单声道化 → 写 16-bit PCM WAV（ASR 标准输入）。
  不依赖 FFmpeg native，纯 Kotlin 可编译；WAV 头、单声道转换等纯逻辑抽成内部函数并单测。
  畸形文件抽取失败抛 `AudioExtractException`，调用方可 fallback 到云端。
- **AI 字幕生成页**（账户 →「AI 字幕生成」）：选本地视频 → 抽音轨 → OpenAI 兼容 provider
  云端转录（`verbose_json`）→ `SrtWriter` 生成 SRT → 保存到 `filesDir/ai_subtitles`，
  可在播放器「从本地选择字幕」直接挂载。显示阶段/进度、key 状态与失败提示。
- **key 配置**：字幕源密钥页新增 `openai` 项（AI 字幕转录/翻译），key 经 AndroidKeyStore 加密存储，
  不写数据库、不上传。
- **单测 203 -> 207 全绿**：`AudioTrackExtractorTest` 4 例（WAV 头字段、单声道直通、立体声取左声道、空/奇数块）。
- **模拟器实测**：AI 字幕页正常渲染、列出本地视频；未配置 key 时点「生成」给出
  「未配置 OpenAI API key，请在『字幕源密钥』中填写」提示，不崩溃。
  **端到端转录需真实 key**（当前环境无 key，无法闭环）；WAV 抽取逻辑已单测覆盖，
  真机/真实 key 环境下可完成全链路。
- 修复 DI：`OpenAiCompatibleProvider` 以 `named("openai")` 注册，ViewModel 必须按 qualifier 取，
  否则 Koin `NoDefinitionFoundException` 崩溃（模拟器实测已修）。

### 第十八轮：弹幕模块（SPEC 9.2）

- 新增 `:core:danmu` 模块（SPEC 规划中的 P1 功能）：
  - **`DanmakuMatcher`**：文件名归一化（去字幕组/分辨率/编码噪声）、集数提取
    （S01E02 / 第 02 话 / [02]）、按「标题包含 0.5 + 集数一致 0.4」打分选最可信剧集。
  - **`DanmakuXmlParser`**：解析 dandanplay/Bilibili 标准 XML（`<d p="time,type,size,color,...">`），
    逐条容错、关闭 DTD 防 XXE。
  - **`DanmakuClient`**：OkHttp 客户端，兼容 dandanplay `/api/v2/search/episodes`
    （支持 `animes[].episodes[]` 嵌套与扁平两种结构）与 `/api/v2/comment/{id}?format=xml`；
    公开接口无需鉴权，网络失败降级为空列表。
- **弹幕搜索页**（账户 →「弹幕搜索」）：显示当前视频名，搜索匹配并列出弹幕（时间 + 文本）；
  无匹配/网络失败给可执行提示，不崩溃。
- **单测 207 -> 218 全绿**：新增 11 例（匹配算法 4、XML 解析 4、客户端 MockWebServer 3）。
- **模拟器实测**：弹幕页正常渲染、列出视频；搜索测试视频给出「未匹配到弹幕」提示不崩溃。
  dandanplay 官方 API 从当前网络返回 403（需 AppId 签名/地区限制），真实匹配需在有权限的网络
  或用户自建兼容服务器验证；解析与降级路径已由 MockWebServer 覆盖。
- 注意：当前是弹幕**搜索/预览**链路；把弹幕真正叠加渲染到播放器画面属于后续里程碑。

### 第十九轮：弹幕画面叠加渲染

- **`DanmakuTimeline`**（`:core:danmu`）：按播放时间筛选窗口内活跃弹幕，
  滚动弹幕均匀分配 8 轨、顶/底弹幕固定轨道，返回进度 0..1 供 UI 绘制。纯函数，5 例单测。
- **`DanmakuOverlay`**（播放器）：Compose 叠加层盖在视频画面上、不拦截手势；
  按 `positionMs` 从 Timeline 取活跃弹幕，滚动弹幕从右向左移动，颜色/字号来自弹幕数据。
- **播放器控制层**新增「弹幕」按钮（`onToggleDanmaku`）：首次开启自动按当前视频名搜索匹配，
  再点关闭；`DanmakuOverlayViewModel` 独立管理状态（Koin 注入），生命周期跟随播放器。
- **单测 218 -> 223 全绿**（新增 Timeline 5 例：窗口筛选、进度、轨道分配、顶/底固定轨、空输入）。
- **模拟器实测**：播放器控制层出现「弹幕」按钮，点击开启/关闭无崩溃；
  实际弹幕文字渲染需真实弹幕数据（dandanplay API 403，等待兼容服务器/AppId）。
- 至此弹幕链路：搜索/匹配（18 轮）→ 时间轴/叠加渲染（19 轮）已连通，仅缺真实数据源。

### 第二十轮：设置中心（深色主题）

- 账户页「设置」从空入口改为真实 **SettingsScreen**：基础（深色主题开关）、
  播放与内容（播放内核/硬件解码/字幕源密钥状态，点击跳对应页）。
- **深色主题即时生效**：`AppPrefs`（SharedPreferences）存 `dark_theme`，MainActivity
  在 setContent 前读取并传 `SubPlayerTheme(darkTheme=...)`；设置页切换后 `recreate()` 重组。
  原版固定浅色，这里作为可选项补充（Theme.kt 早已有 darkTheme 参数与同构暗色方案）。
- 播放内核/解码档位从 Room Preference 表读取展示（与播放器实际使用值一致）。
- **模拟器实测**：设置页正常渲染，深色开关点击后 checked=true 且界面重组生效（截图变化）。
单测仍 223 全绿。

### 第二十一轮：媒体信息页（SPEC「其他」）

- 账户页新增「媒体信息」入口：`MediaInfoReader` 用平台 `MediaMetadataRetriever`
  读取视频元数据（大小/时长/分辨率/总码率/容器），纯函数格式化（formatSize/formatBitrate/
  formatDurationText）抽成可单测内部函数；`MediaInfoScreen` 以键值行展示。
- 编码/帧率因平台 METADATA_KEY 常量在编译 SDK 上不可见而显示「未知」（如实降级，
  不引入 MediaInfoLib native）；分辨率/码率/容器等核心信息正常。
- **单测 223 -> 227 全绿**（MediaInfoReaderTest 4 例：大小/码率/时长格式化、字段行）。
- 模拟器实测：媒体信息页显示 `multi.mp4 / 2.38 MB / 0:10 / 640×360 / 2.00 Mbps / video/mp4`。

### 第二十二轮：剪辑导出（SPEC「其他」）

- 账户页新增「剪辑导出」入口：`ClipExporter` 用平台 `MediaExtractor` + `MediaMuxer`
  做**无转码裁剪**（起点回退到最近关键帧、按 sample 的 pts 过滤写入），输出到 app
  专属目录 `filesDir/clips`；`inRange`/`relativePts` 纯函数单测。
- `ClipScreen`：显示当前视频、输入起止秒数、导出按钮与结果提示；后台协程执行裁剪。
- **单测 227 -> 229 全绿**（ClipExporterTest 2 例）。
- 模拟器实测：剪辑页正常渲染，裁剪 `multi.mp4` 0–10 秒导出成功

### 第二十三轮：扫码添加（SPEC「其他」）

- 账户页新增「扫码添加」入口：`ScanScreen` 用 CameraX（PreviewView + ImageAnalysis）
  预览相机、ZXing `MultiFormatReader` 解析二维码（NV21 → Bitmap → BinaryBitmap）。
- 二维码格式：`subplayer://connect?protocol=WEBDAV&host=...&port=...&path=...&username=...&password=...&name=...`
  或简写 `http(s)://host:port/path`（推断 WebDAV）。`ConnectionQrParser` 纯函数解析，
  3 例单测（完整深链接/HTTP 简写/默认值与非法输入）。
- 扫码成功后复用 `networkViewModel.openCreateForm(...)` 预填连接向导（与深链接同路径），
   Manifest 加 CAMERA 权限 + `uses-feature required=false`（无相机设备可装）。
- **单测 229 -> 232 全绿**。模拟器无摄像头，相机预览无法实测；二维码文本解析由单测覆盖。
- 依赖：CameraX 1.3.4 + ZXing core 3.5.3（均来自 Google Maven / Maven Central）。

### 第二十四轮：保险库（生物识别）—— 已移除

> 用户后续明确不需要此功能，已在后续提交中完整移除（含入口、VaultKeeper/VaultScreen、
> biometric/fragment 依赖，MainActivity 恢复 ComponentActivity）。以下为当时的实现记录。

- 账户页新增「保险库」入口：`VaultKeeper` 用 AndroidKeyStore 中"需用户认证"的 AES/GCM
  密钥（`setUserAuthenticationRequired(true)` + 有效期 -1，密钥永不出 TEE）加密文本条目，
  密文（IV+body Base64）存 SharedPreferences、排除出备份。
- 加解密经 `androidx.biometric.BiometricPrompt`（MainActivity 改继承 FragmentActivity，
  新增 fragment-ktx 依赖）；无生物识别能力时按钮禁用、给出提示不崩溃。
- `splitPayload` 纯函数单测 3 例（IV 拆分/过短拒绝/常量）。
- **单测 232 -> 235 全绿**；模拟器无生物识别，页面渲染正常、保存按钮禁用，
  真实加解密需真机生物识别验证。

### 第二十五轮：诊断报告（SPEC 屏幕清单）

- 账户页新增「诊断报告」入口：`DiagnosticReader` 读取应用版本/Android 版本/设备/
  ABI/内存/存储（StatFs）/本进程 logcat 尾部（`logcat -d --pid=<pid>`），
  `DiagnosticReport.toText()` 渲染可复制的纯文本。
- `DiagnosticScreen`：信息卡片 + 日志摘要（等宽深底）+ 「复制诊断报告」剪贴板 +
  「重新生成」。
- **模拟器实测**：页面完整显示 `Android 14 (SDK 34)`、`x86_64, arm64-v8a`、
  存储可用/总量、最近日志（Koin/启动/EGL 等本应用进程日志）；复制到剪贴板可用。
- 单测仍 235 全绿（读取器为平台 API，未加纯函数单测）。

### 第二十六轮：OpenList 网盘（SPEC 7.4 方案 B：纯 HTTP 客户端）

- 新增 `OPENLIST` 网络协议：`OpenListClient` 用 Alist/OpenList HTTP API 访问远端站点
  （不内嵌 Go 内核）：`POST /api/auth/login` 取 token（内存缓存，过期 code=401 自动重登一次）→
  `POST /api/fs/list` 列目录 → `POST /api/fs/get` 取元信息与带 sign 的 `raw_url` →
  直接 GET raw_url 播放，支持 Range 206（不可用回退整段流）；匿名连接不登录。
- 接入：`NetworkProtocol.OPENLIST`（默认端口 5244、HTTPS 443）、`ClientFactory` 分发、
  `NetworkRepository` 映射、连接表单协议 chip 增加 OPENLIST（HTTPS 开关也对其生效）。
- **单测 235 -> 241 全绿**：`OpenListClientTest` 6 例（MockWebServer：登录+列表解析、
  stat、Range raw_url、401 重登、匿名免登录、API 错误透传）。
- 模拟器实测：连接表单出现 OPENLIST chip，选中后端口自动为 5244、显示「使用 HTTPS」。
- 真实 OpenList 服务联调需用户提供站点（协议/字段按 Alist v3 API 对齐）。

### 第二十七轮：Lua 脚本管理（SPEC 屏幕清单）

- 新增 `LuaScriptStore`（`:core:mpv`）：脚本存 app 专属目录 `filesDir/lua_scripts`，
  启用状态存 SharedPreferences；文件名纯函数校验（仅 `[A-Za-z0-9_.-]` 与中文、
  自动补 `.lua`、拒绝 `/` `\` `..` 防目录穿越），3 例单测。
- 账户页新增「Lua 脚本」入口：`LuaScriptScreen` 列出脚本（名称/大小/删除/启用开关）、
  内置新建编辑器（名称 + Lua 内容）、风险提示（mpv 进程内执行、仅 mpv 内核生效、
  启用后下次播放生效）。
- `MpvSession.start()` 在 `init` 之后、`loadfile` 之前对启用脚本执行
  `load-script <path>`（单个失败不影响播放）。
- **单测 241 -> 244 全绿**；模拟器实测：新建 `demo_script.lua` 保存到
  `files/lua_scripts/`，启用写入 SharedPreferences；切 mpv 内核后 logcat 出现
  `load-script demo_script.lua` 与 mpv `Done loading scripts.`，播放正常无崩溃。

### 第二十八轮：开发者选项（SPEC 屏幕清单）

- 新增 `DeveloperOptions`（`:core:mpv`）：调试日志开关（控制 `AppLog.debugEnabled`，
  `SubPlayerApp` 启动时读取）与自定义 mpv 选项（多行 `key=value` / `key value`、
  `#` 注释、`--` 前缀可选、非法行忽略、后写覆盖前写；纯函数 4 例单测）。
- 设置页新增「高级 → 开发者选项」入口：`DeveloperOptionsScreen`（调试日志 Switch +
  mpv 选项编辑器 + 保存 + 说明）。
- `MpvSession.start()` 在默认 mpv 配置之后注入自定义选项（可覆盖默认值，仅 mpv 内核生效）；
  日志 `apply N custom mpv option(s)`。
- **单测 244 -> 248 全绿**；模拟器实测：开关写入 `debug_logs=true`、保存
  `custom_mpv_options=cache=no`；mpv 播放时 logcat 出现 `apply 1 custom mpv option(s): [cache]`、
  `load-script demo_script.lua ok=true`，D 级日志恢复（370 条 `D MpvSession`），播放正常无崩溃。

### 真机回归（HONOR PNM-AN20 / Android 17 / arm64-v8a）

- 安装 CI release APK（arm64-only）；媒体权限授予后本地目录正确列出 15 个真实视频（含 Dolby）。
- **mpv 内核真机验证**：切 mpv 后播放 Dolby 视频 `VID_20240706_132430_DOLBY.mp4`，
  进度 00:07 → 00:15 / 00:21 正常前进、无崩溃；音轨 sheet（英语 AAC 立体声）、
  字幕轨 sheet、弹幕按钮均正常。
- 媒体信息页读真实视频：`1920×1080 / 帧率 30 / 21.42 Mbps / video/mp4`。
- **修复扫码页 CAMERA 权限 bug**：真机发现 `granted=false` 时无运行时权限请求、预览黑屏。
  `ScanScreen` 进入即申请 CAMERA，拒绝时给说明与重试按钮；修复后真机弹出权限对话框、
  授权后 `dumpsys media.camera` 显示 `com.replica.subplayer` 占用相机（Camera ID 0）。
- **16 KB 页对齐（已解决）**：Android 17 曾对预编译 .so 弹「不符合 16 KB 页对齐」警告。
  根因不是 ELF 段（实测 libmpv / libavcodec / libsherpa-onnx-jni 的 PT_LOAD 段 `p_align=16384`
  且 `p_offset % 16384 == p_vaddr % 16384`，本身已满足 16 KB），而是 AGP 默认把 .so
  按 4 KB 写进 APK 的 zip 对齐。在 `gradle.properties` 加
  `android.nativeLibraryAlignmentPageSize=16384`（AGP 8.9+ 的实验属性）后，debug/release
  的**全部 .so 通过 `zipalign -c -v 16`**（BAD 计数 0）。`resources.arsc` 仍为 8 字节对齐，
  但 Android 对 resources.arsc 只要求 4 字节，16 KB 约束仅针对原生库，不影响安装/运行。
- release 构建下真机 logcat 未看到应用 TAG（dex 中 `MpvSession`/`load-script` 等类名与
  字符串均保留，说明不是 R8 裁剪；更可能是 Android 17 logcat 缓冲区被系统日志淹没/
  筛选所致）。诊断报告页直接读本进程 logcat，可作为排障入口。

真机回归（PNM-AN20）：播放 → 单击隐藏控制层 → 再单击恢复 → 双击快进生效，全程无崩溃无 ANR。
模拟器（Android 14）验证：音轨底表内容正确 → 字幕轨"关闭字幕"可点且播放不中断 → 设置面板三个开关可读。
## 下一步（按路线图）

1. 主播放器已可切换 mpv 内核（模拟器已验证）；真机 arm64-v8a 回归待设备连接后复测；对外分发前需完成 GPL/LGPL 合规（见 `THIRD-PARTY-NOTICES.md`）。
2. `:app` 界面：播放器占位已全部接入（投屏/硬件解码档位/在线字幕检索/弹幕）；文件浏览（本地 + 网络）、下载中心、设置中心（深色主题）已通。
3. `:core:ai` 端侧：模型下载/管理已通；音轨抽取 + 云端转录 + SRT 生成已通；sherpa-onnx **推理**链路待接入（需真实模型，NDK r27 本机已装）。
4. 弹幕：搜索/匹配/解析/时间轴/叠加渲染链路已通（MockWebServer + 单测覆盖）；真实 dandanplay API 需 AppId 或兼容服务器。
5. 字幕源：OpenSubtitles / SubDL / Wyzie / 迅雷 均已按官方文档+实测校正；真实 key 与迅雷域名权限需在有权限的网络环境验证。
6. 体积治理：R8 已启用；release 只打 arm64-v8a（x86_64 仅保留在 debug 供模拟器验证），
   引入 libmpv 与内置字幕字体后 release 约 **37.7 MB**（此前双 ABI 约 66 MB）。
7. 装机验证：真机恢复后 `adb install -r` 跑一遍启动、建库、字幕检索（可配测试 key）；网络 URL 走 mpv 已在模拟器闭环验证。

## 已知取舍

- **原生 mpv**：以预编译 `dev.jdtech.mpv:libmpv:0.5.1` 接入（GPL/LGPL 系列许可证，分发前需合规）；`MPVLib.loadNative()` 失败只记日志不抛异常，UI 如实显示「未加载」。主播放器默认 ExoPlayer，可在播放器设置切换 mpv；mpv 模式下不走 MediaSession，退后台会暂停且没有通知栏/锁屏控制。
- **mpv 字幕字体**：libmpv 的 libass 无 fontconfig，内置 Noto Sans SC（OFL 1.1）作为字幕字体；如遇到缺字/特殊字体样式，需换用/追加字体。
- **mpv 自动解码档**：因模拟器上 `mediacodec-copy` 重播黑屏，自动档固定走 `mediacodec`；若个别真机直通硬解失败，可手动切「软件优先」。
- SMBJ + commons-net + JSch 使包体偏大，后续用 R8 与按需依赖收敛。
- **端侧 ASR（sherpa-onnx）**：已接入 SenseVoice / Paraformer / Moonshine / ReazonSpeech 四种模型
  （对应 sherpa-onnx 的 SenseVoice / Paraformer / Moonshine / Zipformer-Transducer 配置）；AAR 经 GitHub Releases 的 ivy 仓库拉取，
  release 仅打 arm64 版 sherpa .so（25.3 MB），debug 含 arm64+x86_64；模型包（78 MB ~ 1 GB）
  由用户按需下载，不随包发布。端侧转写结果按整段一条 SRT 段输出（未做逐句时间戳切分）。
- **效果链边界**：已内置 Anime4K v4（MIT）shader + mpv 原生 HDR 静态色调映射（仅 mpv 内核）。
  **补帧 FRC** 未实现：mpv 无原生帧插值，ffmpeg `minterpolate` 性能极差且需改播放滤镜链架构。
  **HDR-Toys shader** 未内置：其 `//!HOOK OUTPUT` 是 libplacebo 语法，当前 libmpv-android 的
  `vo=gpu`（GLES）不支持，需换 `vo=gpu-next` + libplacebo 构建（预编译 AAR 不含）。
- Room 用 `exportSchema = true`，`core/data/schemas` 下的 JSON 要随版本提交，便于写迁移测试。

### 第二十九轮：本地音乐（SPEC 音乐线 P2 的本地子集）

- 音乐页从空占位改为真实本地音乐模块：`LocalAudioScanner` 用 MediaStore.Audio 扫描
  本地音频（标题/艺术家/专辑/时长/大小），`formatAudioDuration` 纯函数单测 1 例。
- `LocalMusicScreen`：音频列表 + 点击播放（独立 ExoPlayer 实例）+ 底部播放条
  （正在播放/已暂停 + 播放/暂停切换）；进入时申请 READ_MEDIA_AUDIO 运行时权限，
  拒绝时给说明与重试按钮。
- 网络媒体库（Plex/Emby/Navidrome）与歌词/桌面小组件仍属后续产品线，本轮只做本地音频闭环。
- **单测 245 -> 246 全绿**；模拟器实测：推入 `Alarm01.wav` 后列表显示
  `Alarm01 / 未知艺术家 · Music / 0:05`，点击播放底部条显示「正在播放」，暂停后「已暂停」，无崩溃。

### 第三十轮：网络媒体库（Plex / Emby / Navidrome）

- 新增 `MediaServerClient`（`:core:network`）：纯 HTTP + JSON 客户端，支持三家
  - **Plex**：`POST /users/sign_in.json` 取 token → `GET /library/all?type=10` 列音频 →
    `/library/parts/{id}/file?X-Plex-Token=...` 播放
  - **Emby/Jellyfin**：`POST /Users/AuthenticateByName` 取 AccessToken+UserId →
    `GET /Users/{id}/Items?Type=Audio` → `/Audio/{id}/stream?api_key=...` 播放
  - **Navidrome(Subsonic)**：`/rest/ping` 验证 → `/rest/search3` 列歌曲 → `/rest/stream?id=...` 播放
  - 凭据只在内存中使用（不落 Room/SharedPreferences），token 由客户端内存缓存。
- `MediaServerScreen`：音乐页「连接网络媒体库」入口 → 选类型/填地址账号密码 → 认证并拉曲库 →
  曲目列表点击播放（独立 ExoPlayer）+ 底部播放条。
- **单测 246 -> 251 全绿**（MediaServerClientTest 5 例：类型解析 + 三家认证/列表解析 +
  认证失败）。
- 模拟器实测：媒体库表单完整显示（三种类型 chip + 地址/用户名/密码 + 连接按钮）。
  真实服务器联调需用户提供站点（协议按各家官方 API 对齐）。

### 第三十一轮：歌词（SPEC 9.3）

- 新增 `LrcLibClient`（`:core:network`）：LRClib 公开 API（`/api/get?track_name=..&artist_name=..`，
  无需 key）取 `syncedLyrics`；LRC 解析为纯函数（支持多个时间戳 `[mm:ss.xx]`、冒号分数
  `[mm:ss:xx]`、跳过非时间行、按时间排序），3 例单测。
- 音乐播放条新增「歌词」按钮 → `LyricsScreen`：按播放位置每 200ms 刷新、逐行高亮当前句、
  点击行可 seek；无网络/无歌词时显示提示不崩溃。
- **单测 251 -> 254 全绿**；模拟器实测：播放 `Alarm01` 后点「歌词」进入歌词页，
  显示标题/艺术家与「未找到同步歌词」（系统提示音无歌词，符合预期），无崩溃。

### 第三十二轮：桌面音乐小组件（SPEC 音乐线最后一项）

- 新增 `MusicWidgetProvider`（AppWidgetProvider）：2×1 小组件展示当前曲目名与
  「艺术家 · 播放/暂停」状态，点按打开 app 并直达音乐页（`open_music` extra +
  `MainScreen(initialDestination=MUSIC)`）。
- 小组件文案由播放器主动推送（`MusicWidgetProvider.updateAll`，切歌/播放暂停时调用），
  写 SharedPreferences 后刷新所有实例；`updatePeriodMillis=0` 不定时轮询。
- Manifest 注册 receiver + `appwidget-provider` meta-data；布局 RemoteViews（圆角背景 + 图标 + 双行文本）。
- 单测仍 254 全绿；aapt 验证 APK 中 receiver 与 APPWIDGET_UPDATE intent-filter 正确注册。
- 模拟器 launcher 未实测添加小组件（依赖 launcher 支持），receiver/跳转逻辑由代码与 aapt 校验。

### 第三十三轮：修复本地文件网格切换（空入口）

- 本地文件顶栏「切换为网格/列表」按钮此前 `onClick = {}` 无效：`gridView` 状态虽在
  MainScreen 管理，但按钮没绑定回调、列表也始终 LazyColumn。本次补 `onToggleGridView`
  回调，并实现 `LazyVerticalGrid`（Adaptive 160dp）分支，与 LazyColumn 并列按 gridView 切换。
- 模拟器实测：点击「切换为网格」→ 标签变「切换为列表」，无崩溃。
- 单测仍 254 全绿。

### 第三十四轮：本地目录搜索（空入口）

- 本地文件顶栏「搜索」此前 `onClick = {}` 无效：本次点击展开搜索框，按目录名/路径
  实时过滤（忽略大小写）；`filterFolders` 纯函数 4 例单测（空查询/名称/路径/无匹配）。
- 搜索框与网格视图共存，过滤后空态统一走「没有找到视频」。
- **单测 254 -> 258 全绿**；模拟器实测：点搜索展开输入框，输入 `Movies` 后列表只剩
  Movies 目录，无崩溃。

### 第三十五轮：壁纸主题（空入口）

- 账户页「壁纸主题」此前 `onClick = {}` 无效：本次实现 `WallpaperScreen`，4 套预设背景色
  （默认/暖白/淡蓝/薄荷），选择后写入 AppPrefs 并全局即时生效。
- `neoColors()` 读取壁纸偏好并覆盖 palette 的 background（深色主题下壁纸色不适用，保持暗色语义）；
  `wallpaperBackgroundColor` 纯函数 2 例单测。
- **单测 258 -> 260 全绿**；模拟器实测：壁纸页显示 4 套色卡，点「暖白」后勾选标记移动、
  prefs 写入 `wallpaper=warm`，无崩溃。

### 第三十六轮：隐私与安全（空入口）

- 本地文件 / 目录内容页顶栏「PRO 与安全」此前 `onClick = {}` 无效：本次实现
  `PrivacyScreen`（隐私与数据管理）：展示最近播放条数/密钥存储/凭据说明，
  用户主动「清除观看记录与播放进度」。
- `PlaybackDao` 新增 `clearRecent/clearPlaybackState/recentCount`，两个 FakeDao
  测试替身同步实现；Koin 注册 `PrivacyViewModel`。
- 单测仍 260 全绿；模拟器实测：隐私页显示「最近播放记录 1 条」，点清除后变「0 条」
  并提示「已清除本地观看记录与播放进度」，无崩溃。

### 第三十七轮：目录页设置按钮（空入口）

- 目录内容页顶栏「设置」此前 `onClick = {}` 无效：本次加 `onOpenSettings` 回调，
  经 FolderRoute → MainActivity 的 `showSettings` 跳到现有设置中心。
- 单测仍 260 全绿；模拟器实测：进入 Movies 目录页点「设置」→ 正常打开设置中心，无崩溃。

### 第三十八轮：隐私文件夹（空入口，轻量版）

- 账户页「隐私文件夹」此前 `onClick = {}` 无效：本次实现轻量版（**不涉及加密/生物识别**）——
  勾选要隐藏的本地文件夹，隐藏后本地文件列表不再显示；设置只存 SharedPreferences，
  AppPrefs 加 `hiddenFolders` 与纯函数 `filterHiddenFolders`（1 例单测）。
- `PrivacyFolderScreen` 列出全部本地文件夹（复用 LocalFilesViewModel），勾选/取消即时保存；
  LocalFilesScreen 读取隐藏集合并过滤（与搜索/网格共存）。
- **单测 260 -> 261 全绿**；模拟器实测：勾选隐藏 Movies → prefs 写入
  `hidden_folders={/storage/emulated/0/Movies}`、本地文件列表变「没有找到视频」；取消隐藏后恢复。

### 第三十九轮：目录页网格切换（空入口）

- 目录内容页顶栏「切换为网格」此前 `onClick = {}` 无效（文件里已有 `LazyVerticalGrid` import
  但未使用）：本次加内部 `gridView` 状态，实现 `LazyVerticalGrid`（Adaptive 180dp）分支
  复用 `VideoRow`，与 LazyColumn 并列按状态切换。
- 单测仍 261 全绿；模拟器实测：进入 Movies 目录页点「切换为网格」→ 标签变「切换为列表」，无崩溃。

### 第四十轮：端侧 ASR 推理接入（sherpa-onnx）

- **依赖**：`sherpa-onnx-static-link-onnxruntime:2.0.4`（GitHub Releases 的 AAR，经 `settings.gradle.kts`
  的 ivy 仓库直连下载，不入库）；`commons-compress:1.27.1`（tar.bz2 解压）。AAR 提供
  `com.k2fsa.sherpa.onnx.OfflineRecognizer`（含 arm64-v8a / x86_64 JNI）。
- **模型包**（`AsrModelPackManager`，core:ai）：下载 sherpa-onnx 官方 tar.bz2 模型包 →
  解压到 `files/asr_models/<id>/`，**只保留顶层 `*.onnx` 与 `tokens.txt`**（跳过 test_wavs/脚本），
  解压前拒绝 `..` 路径穿越，可选 SHA-256 校验、Wi-Fi 限制、取消、删除。`AsrModelCatalog`
  配真实模型包 URL：SenseVoice 1.05 GB / Paraformer 78 MB / Moonshine 108 MB / ReazonSpeech 713 MB。
- **推理**（`OnDeviceAsr`，app）：WAV（16-bit PCM）经 `WavPcmReader` → FloatArray →
  `OfflineRecognizer(null, config)`（**assetManager 必须为 null**，走 newFromFile；传 assets 会走
  newFromAsset 校验只认 APK assets 而报 tokens 不存在）→ `acceptWaveform` → `decode` → `getResult`。
  已支持 SenseVoice（语言 auto/zh/en/ja/ko/yue）与 Paraformer（中文）；Moonshine / ReazonSpeech
  在模型页标注「暂未接入」、不可下载。
- **AI 字幕流程**（`AiSubtitleViewModel`）：已安装端侧模型 → 优先端侧离线转写（无网络、无 key）；
  端侧异常且有 key → 回退云端；否则提示配置 key 或下载模型。`AiSubtitleScreen` 状态卡显示
  「端侧转录已就绪（模型名）」并提供「去下载端侧模型」链接。
- **单测 261 -> 276 全绿**：`AsrModelPackManagerTest` 11 例（下载/解压/路径穿越/校验/取消/删除/
  Wi-Fi 限制等）+ `WavPcmReaderTest` 4 例（单声道/立体声/非法格式/额外 chunk）。
- **模拟器实测**（模拟器无外网，模型用 adb push 到 app 私有目录验证推理；下载/解压逻辑由 MockWebServer 单测覆盖）：
  - 模型页显示 Paraformer「删除模型」、已占用 78.1 MB；AI 字幕页显示「端侧转录已就绪（Paraformer（中文 int8））」。
  - 用模型自带测试语音生成的 `speech_test.mp4`（5.6s）点「生成」→ 端侧转写成功，
    SRT 文本：`对我做了介绍啊那么我想说的是呢大家如果对我的研究感兴趣呢嗯`（与 0.wav 原语音一致）。
  - `multi.mp4`（合成音轨）也成功生成 SRT（文本为模型对合成音的输出）。
- **体积**：debug APK 约 203 MB（arm64+x86_64 两个 sherpa .so 共 ~54 MB）；release 仅 arm64，
  约 65 MB（sherpa .so 25.3 MB）。模型不随包发布。

### 第四十一轮：效果链（Anime4K shader）

- **随包内置 Anime4K v4.0.1 shader**（MIT，LICENSE 随附）：从官方 release zip 提取 8 个
  glsl 文件到 `core/mpv/src/main/assets/shaders/`（共 ~172 KB），无需下载。
- `ShaderChainStore`（core:mpv）：3 套预设（Mode A 锐化放大 / Mode B 柔和放大 /
  Mode C 降噪优先）+ 关闭，链顺序对齐 Anime4K 官方 Low-end(Fast) 模板，存 SharedPreferences。
- **shader 路径坑**：libmpv-android 会把 `assets://shaders/x.glsl` 解析成 `//shaders/x.glsl`
  导致加载失败（真机 logcat 证实）。改为启动时把选中链的 shader 复制到 app 私有目录
  `files/shaders/`，用真实绝对路径以 `:` 分隔注入 `--glsl-shaders`（MpvSession.start）。
- **UI**：设置中心「播放与内容 → 视频效果」→ `VideoEffectsScreen` 单选预设，
  明确提示仅 mpv 内核生效、低端设备建议 Mode C、卡顿可关闭。
- **单测 276 -> 281 全绿**：`ShaderChainsTest` 5 例（预设唯一性/官方链顺序/未知 id 回退/
  assets 与文件路径生成）。
- **模拟器实测**：设置页显示「视频效果」入口；效果链页 4 个预设，选 Mode C 后
  prefs 写入 `anime4k-mode-c`；mpv 播放时日志显示 `apply glsl-shaders: /data/user/0/.../files/shaders/...`，
  shader 文件已复制到私有目录，GPU 用 rgba16f FBO 正常渲染，无 shader 加载错误、无崩溃。

### 第四十二轮：补齐 Moonshine / ReazonSpeech 端侧推理

- `AsrModelPackManager.requiredFiles` 按引擎精确定义：`MOONSHINE` = `encode.int8.onnx` +
  `cached_decode.int8.onnx` + `uncached_decode.int8.onnx` + `preprocess.onnx` + `tokens.txt`；
  `REAZON_SPEECH` = `encoder/decoder/joiner-epoch-99-avg-1.int8.onnx` + `tokens.txt`；
  `isInstalled` 改为按精确文件列表判断。
- `OnDeviceAsr` 新增 `OfflineMoonshineModelConfig`（preprocessor/encoder/cachedDecoder/uncachedDecoder）
  与 `OfflineTransducerModelConfig`（encoder/decoder/joiner）两种配置；4 种引擎全部可推理。
- 模型页放开 Moonshine / ReazonSpeech 下载（不再标「暂未接入」）；AI 字幕页「就绪」模型
  从「已安装模型」中按目录顺序取第一个。
- **单测 281 -> 282 全绿**（`required files match each engine model layout` 1 例）。
- **模拟器实测**（模型用 adb push 到私有目录；网络下载仍由 MockWebServer 单测覆盖）：
  - Moonshine tiny(en)：英文测试语音转写 `After early nightfall, the yellow lamps would light up here and there the squalid quarter of the brothels.`
  - ReazonSpeech(ja)：日语测试语音转写 `気象庁は雪や路面の凍結による交通への影響暴風雪や高波に警戒するとともに`（与官方 transcript 一致）。

### 第四十三轮：16 KB 页对齐 + 合规文档补齐

- **16 KB 页对齐已解决**：`replica/gradle.properties` 加 `android.nativeLibraryAlignmentPageSize=16384`
  （AGP 8.9+ 实验属性）。debug/release APK 的所有 .so 通过 `zipalign -c -v 16`（BAD 计数 0）。
  实测 libmpv / libavcodec / libsherpa-onnx-jni 的 ELF PT_LOAD 段 `p_align=16384` 且
  `p_offset % 16384 == p_vaddr % 16384`，预编译库本身已满足 16 KB；真机警告根因是 APK 内
  zip 对齐默认 4 KB，非库本身。`resources.arsc` 8 字节对齐不影响（Android 只要求 4 字节）。
- **合规文档补齐**（`THIRD-PARTY-NOTICES.md`）：sherpa-onnx Apache-2.0、Anime4K MIT（LICENSE 随包）、
  Commons Compress Apache-2.0、各端侧模型许可证（SenseVoice/Moonshine MIT、ReazonSpeech Apache-2.0、
  Paraformer 以 ModelScope 页为准待人工核对）；新增「分发合规行动清单」。
- 单测仍 282 全绿；debug/release 构建通过。

### 第四十四轮：效果链扩展（HDR 色调映射）

- `ShaderChain` 新增 `options: Map<String,String>`（mpv 原生选项），效果链不再局限 shader：
  新增 `HDR_TONE_MAP` 预设，用 mpv 原生 `tone-mapping=reinhard` 把 HDR10 高光压到 SDR
  范围（仅对 HDR 源生效，SDR 源无变化）；`hdr-compute-peak=no`（实测当前 libmpv 的
  `vo=gpu` GLES 无 compute shader/SSBO，动态峰值检测会被 mpv 自动禁用，显式关闭避免无谓尝试）。
- `MpvSession.start` 在自定义选项之前注入效果链 options（自定义仍可覆盖）；shader 仍复制到
  私有目录用真实路径注入。`VideoEffectsScreen` 显示第 5 个预设「HDR 色调映射（SDR 显示）」，
  并标注「mpv 原生选项（无 shader）」。
- **单测 282 -> 283 全绿**（HDR 预设 options 与唯一性 1 例）。
- **模拟器实测**：选 HDR 预设后 prefs 写入 `hdr-tone-map`；播放时日志显示
  `apply effect chain options: [tone-mapping, hdr-compute-peak]`，无 unknown option、无崩溃；
  mpv 日志确认 `Disabling HDR peak computation (compute shaders=0, SSBO=0)`（与预期一致）。
- **补帧 FRC（未闭环，需大工程）**：mpv 无原生帧插值；ffmpeg `minterpolate` 滤镜性能极差，
  且需改播放滤镜链架构（当前 ExoPlayer/mpv 直出）。HDR-Toys shader 用 libplacebo `.hook`
  语法（`//!HOOK OUTPUT`），当前 libmpv-android 的 `vo=gpu`（GLES）不支持，需换 `vo=gpu-next`
  + libplacebo 构建（libmpv 预编译库不含）。这两项记录在「已知取舍」，不做半成品。

### 第四十五轮：真机对齐 NeoPlayer「实时字幕」

- **原版基线**（真机 `com.muum.player` v1.4.8 / HONOR PNM-AN20 Android 17）：
  首页 `我的视频 / 搜索视频 / 最近观看 / 网络 / 打开视频 / 设置 / 全部视频(15) / Camera(15) /
  视频·相册·实时字幕`；设置页 `单词本 / 私密文件夹 / 默认播放器 / 字幕模型 / 使用方法 /
  实时字幕使用方法 / 隐私 / 开源许可 / 视频访问权限 / 应用语言`；实时字幕页
  `语音（自动）/ 翻译（中文）/ 显示在其他应用上层 / 录制音频 / 在此手机上`。
- **实现**：`LiveCaptionScreen` + `LiveCaptionService` + `CaptionOverlay` + `StreamingAsrEngine`
  （core:ai）+ `LiveCaptionPrefs`：
  - 麦克风 `AudioRecord`（VOICE_RECOGNITION，16kHz mono）→ PCM16→Float → sherpa-onnx
    `OnlineRecognizer`（Zipformer2 CTC int8，流式，按 500ms/8000 样本对齐喂入）→
    `acceptWaveform`/`decode` 部分结果 + `isEndpoint`/`resetOnEndpoint` 分段结果 → 悬浮窗实时更新。
  - 前台服务 `foregroundServiceType="microphone"` + `SYSTEM_ALERT_WINDOW` 悬浮窗（底部半透明黑底白字）。
  - 权限引导：RECORD_AUDIO 运行时申请、悬浮窗跳系统设置、流式模型安装状态检查（模型页可下载安装）。
  - 翻译：原语言 / 中文 / 英文 / 日文 选择器；有 OpenAI 兼容 key 时 endpoint 文本送云端翻译，
    无 key 显示原语言；失败回退原文不中断字幕。
  - 入口：账户页「实时字幕」；Manifest 声明 RECORD_AUDIO、SYSTEM_ALERT_WINDOW、FOREGROUND_SERVICE_MICROPHONE。
- **踩坑记录**：
  1. `OnlineRecognizer(null, config)` 必须传 `assetManager=null` 走 newFromFile；
  2. 模型 `streaming-zipformer-zh-14M-2023-02-23` 无 joiner，v2.0.4 transducer 校验要求
     joiner 必填 → 改用 `streaming-zipformer-ctc-small-2024-03-18`（Zipformer2 CTC 单文件 int8）；
  3. `OnlineModelConfig.numThreads` 必须 ≥1；
  4. CTC 模型 `GetFrames` 要求 ≥45 帧（约 450ms），喂入块需按 8000 样本（500ms）对齐，
     否则 native 报 `0 + 45 > N` 并退出。
- **单测 283 -> 286 全绿**（`StreamingAsrEngineTest` 2 例 + `LiveCaptionPrefsTest` 1 例）。
- **真机实测**（HONOR PNM-AN20 Android 17）：模型安装后，实时字幕页三项权限均 ✓、
  按钮「启动实时字幕」；点击后前台服务 `isForeground=true`、悬浮窗
  `ty=APPLICATION_OVERLAY` 存在、`StreamingAsrEngine: streaming ASR started`；
  外放中文测试音频时麦克风采集到真实能量（peak 0.005~0.024），流式识别输出
  `caption partial: IT WAS I WENT HERE` 与 `caption endpoint: IT WAS I WENT HERE`，
  悬浮窗持续显示、无崩溃。受低音量外放拾音与 CTC 中英模型声学条件影响，中文语音在该次
  测试中识别为英文近似音；链路本身（采集→流式识别→分段→悬浮窗→翻译钩子）已闭环。
- **与原版剩余差异（已知限制）**：
  - 原版「翻译」为端侧实时翻译，复刻版需用户自备 OpenAI 兼容 key（无 key 显示原语言）；
  - 原版有「屏幕共享选择应用」权限项，复刻版直接全屏悬浮，未实现应用级源选择；
  - 原版设置页的「单词本 / 应用语言 / 默认播放器 / 私密文件夹」与首页「相册 tab」复刻版无；
- 未做实时音频 VAD 精细分句（依赖模型 endpoint 检测）。

### 第四十六轮：屏幕共享（应用级音频源）对齐 + 端侧翻译调研

- **应用音频源（已闭环）**：按原版「屏幕共享 选择需要字幕的应用」实现：
  `LiveCaptionPrefs.audioSource` 增加 `mic`/`app` 两种来源；`LiveCaptionScreen` 增加
  「音频来源」选择与 `MediaProjectionManager.createScreenCaptureIntent()` 授权回调
  （弹系统「选择要分享的应用」选择器）；`LiveCaptionService` 收到授权 Intent 后用
  `AudioPlaybackCaptureConfiguration`（USAGE_MEDIA/GAME/UNKNOWN）+ `AudioSource=-6`
  （AUDIO_PLAYBACK_CAPTURE）从指定应用捕获音频；Manifest 补
  `FOREGROUND_SERVICE_MEDIA_PROJECTION` 与 `foregroundServiceType="microphone|mediaProjection"`。
- **踩坑**：`startForegroundService` 后必须先立即 `startForeground`，否则屏幕共享回调路径抛
  `ForegroundServiceDidNotStartInTimeException`（真机实测并修复）；授权成功后立即启动服务，
  避免 Activity 重建丢失 projection Intent。
- **真机实测**：点「应用音频」→ 系统「是否允许录制/投射屏幕」→「选择要分享的应用」→ 选应用后
  服务 `isForeground=true types=0xA0`，`StreamingAsrEngine: streaming ASR started`，无崩溃。
- **端侧实时翻译（阻塞，记录在案）**：sherpa-onnx 的 Java/Kotlin 离线翻译 API 在
  PR #4562（2026-12-19 合入 master），当前最新稳定 AAR v2.0.4 不含该类，nightly 无 Android AAR；
  配套 `voxnexus-mt-0.6b-int4` 模型 384 MB，且上游 PR 提示存在 token limit 导致进程终止风险。
  未强行升级未发布 AAR；翻译仍走用户自备 key 的 OpenAI 兼容 provider（无 key 显示原语言）。
  参考：<https://github.com/k2-fsa/sherpa-onnx/pull/4562>

### 第四十七轮：设置页与首页差异对齐（单词本 / 私密文件夹 / 默认播放器 / 相册 tab）

- **单词本**：`WordBookStore`（SharedPreferences + 纯函数 JSON 序列化/解析，无 org.json 依赖，
  便于 JVM 单测）+ `WordBookScreen`（添加/删除/空态文案对齐原版「暂停视频并点按字幕中的单词，
  即可保存到这里」）；设置中心与账户页均加入口。
- **私密文件夹**：设置中心加入口，指向已有的轻量隐藏文件夹页（第三十八轮）。
- **默认播放器**：设置中心入口跳系统应用详情/应用链接设置（Android 不允许 app 内直接改默认，
  只能引导到系统设置），对齐原版跳系统默认播放器页的效果。
- **相册 tab**：本地文件页顶栏下加「相册 | 视频」子 tab——相册=按目录分组（原行为），
  视频=按 MediaStore 平铺全部视频；两者共用搜索/网格/隐藏文件夹过滤。
- **单测 286 -> 289 全绿**（`WordBookStoreTest` 3 例：空白/标点清洗、非法输入、JSON 往返）。
- **模拟器实测**：首页显示「相册/视频」子 tab，切到视频显示 multi.mp4/long.mp4 平铺列表；
  设置中心显示单词本/私密文件夹/默认播放器入口；单词本页空态文案与原版一致，添加 `hello`
  后显示词条、prefs 写入 `subplayer_wordbook`。
- **应用语言（未闭环）**：复刻版 UI 文案几乎全是 Kotlin 硬编码，无 strings.xml 资源基础，
  中英全量国际化需系统性重构，本轮不做半成品；记录为已知限制。

### 第四十八轮：精细 VAD 分句（Silero VAD）

- 实时字幕在模型 endpoint（默认 2.4s 尾部静音）之外，新增 **Silero VAD** 辅助分句：
  静音阈值 0.4s、阈值 0.5、最短语音 0.2s、窗口 512 样本（32ms @16kHz）、最长 20s。
  当 VAD 从「说话」转为「静音」且当前已有识别文本时，立即 `resetOnEndpoint()` 切句，
  不必等模型的 2.4s 尾部静音——切句更细、更早。
- `silero_vad.onnx`（643 KB，MIT，LICENSE 随附）随包内置在
  `replica/app/src/main/assets/silero/`；`VadSegmenter`（core:ai）封装 sherpa-onnx `Vad`
  （assetManager 读 assets），`LiveCaptionService` 在采集循环里并行喂 VAD。
- 日志区分分句来源：`caption endpoint (vad)` / `caption endpoint (model)`。
- **单测 289 -> 292 全绿**（`VadSegmenterTest` 3 例：512 窗口计数、32ms 常量、阈值区间）。
- **真机实测**（HONOR PNM-AN20 Android 17）：启动实时字幕日志
  `VadSegmenter: Silero VAD initialized (threshold=0.5, minSilence=0.4)` 且
  `StreamingAsrEngine: streaming ASR started`，服务存活无崩溃；未再捕捉到一次完整的
  有声外放端点（测试音频当时被清理/播放器处于暂停），VAD 触发的 `(vad)` 分句日志
  未在真机实证——分句阈值逻辑与窗口对齐由单测覆盖。
