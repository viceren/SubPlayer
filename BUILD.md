# 构建产物（GitHub Actions）

本仓库的 Android 构建由 GitHub Actions 完成：每次推送 `main`（或手动触发）都会跑单元测试并打出 debug APK。

## 当前状态

| 项 | 值 |
| --- | --- |
| 工作流 | `.github/workflows/android.yml`（`Android CI`） |
| 仓库 | https://github.com/viceren/SubPlayer（原 TPlayer，已切换 remote） |
| 最近一次运行 | [#58](https://github.com/viceren/SubPlayer/actions/runs/51292026468) — **success**（commit `dc61177`，精细 VAD 分句） |
| APK 制品 | `subplayer-replica-debug`（约 194 MB，双 ABI，含 sherpa-onnx 两个 .so，模拟器验证用）与 `subplayer-replica-release`（约 62 MB，仅 arm64-v8a，R8 + debug 签名），保留 30 天；含 libmpv/FFmpeg 原生库、sherpa-onnx 端侧 ASR JNI 与 Noto Sans SC 字幕字体 |
| 本地留存副本 | `ci-build/app-debug.apk` / `ci-build/app-release-signed.apk`（*.apk 被 .gitignore 排除，不入库） |
| CI debug SHA-256 | `50F8108089A45D7030D4D9E452F0B96EA9EB9ED4CA99FD863A3488CEA9BF62AB`（204,179,261 字节） |
| CI release SHA-256 | `AADF2E47C33AC81359FE6C083DEE044E764BF98511CD3F6DD461F96180536455`（65,819,224 字节） |

历史运行：

| # | commit | 内容 | 结果 | 制品 SHA-256 |
| --- | --- | --- | --- | --- |
| [#1](https://github.com/viceren/SubPlayer/actions/runs/50018410622) | `761a51a` | 目录内容页 + 播放器 + 续播 | success | `7728C781…`（81,040,503 B） |
| [#2](https://github.com/viceren/SubPlayer/actions/runs/50049224958) | `299fcca` | 账户页最近播放 + 播放全部 + 三处修复 | success | `F6317016…`（81,138,807 B） |
| [#3](https://github.com/viceren/SubPlayer/actions/runs/50057084665) | `977211d` | 播放器沉浸模式修复 | success | `116AE32C…`（81,138,807 B） |
| [#4](https://github.com/viceren/SubPlayer/actions/runs/50066786182) | `b338055` | 沉浸模式空指针修复（模拟器验证） | success | `8E0DA482…`（81,138,807 B） |
| [#5](https://github.com/viceren/SubPlayer/actions/runs/50194888143) | `a0c3f58` | 音轨/字幕轨初版 | **failure** | CI 默认英文语区下单测失败 → 已修 |
| [#6](https://github.com/viceren/SubPlayer/actions/runs/50198838007) | `bc2833d` | 轨道标签固定中文 | success | — |
| [#7](https://github.com/viceren/SubPlayer/actions/runs/50214213233) | `8fcb8ae` | 双指缩放 + 双指竖滑手势 | success | — |
| [#8](https://github.com/viceren/SubPlayer/actions/runs/50265246992) | `6e02372` | 本地网络浏览 | **failure** | MockWebServer 在 CI 容器 hostName 解析失败 → 已修 |
| [#9](https://github.com/viceren/SubPlayer/actions/runs/50267009322) | `7156e37` | 上条修复 + 失败时上传测试报告 | success | `FD72CB7B…`（81,434,415 B） |
| [#10](https://github.com/viceren/SubPlayer/actions/runs/50297522202) | `a9a82b1` | 远程播放闭环（Range 管道 → ExoPlayer） | success | `E078C2FD…`（81,450,799 B） |
| [#11](https://github.com/viceren/SubPlayer/actions/runs/50303569392) | `90f7ef1` | Range 响应长度算反修复 | success | `89C22A5A…`（81,450,799 B） |
| [#12](https://github.com/viceren/SubPlayer/actions/runs/50308754522) | `81e7693` | Range 偶发 EOF 重试 + 整段流兜底 | success | `1B2954B4…`（81,467,183 B） |
| [#13](https://github.com/viceren/SubPlayer/actions/runs/50328813564) | `8ec735a` | 在线字幕检索（搜索四源 → 下载 → 挂载） | success | `796E739B…`（81,581,930 B） |
| [#14](https://github.com/viceren/SubPlayer/actions/runs/50376428458) | `d0f6b79` | 下载中心（直链 + 分片断点续传） | success | `98D05FE9…`（81,713,002 B） |
| [#15](https://github.com/viceren/SubPlayer/actions/runs/50380473540) | `c5b8885` | R8 压缩 + 资源缩减（release 7.34 MB） | success | debug `E6C2C505…` / release `C104AA57…` |
| [#16](https://github.com/viceren/SubPlayer/actions/runs/50390617744) | `c1f6991` | 硬件解码档位（自动/硬件优先/软件优先） | success | debug `EC505607…` / release `01695D3F…` |
| [#17](https://github.com/viceren/SubPlayer/actions/runs/50414269490) | `9efa812` | 投屏（DLNA SSDP 发现 + SOAP 控制） | success | debug `1FFAB104…` / release `ED8B8CF3…` |
| [#18](https://github.com/viceren/SubPlayer/actions/runs/50420536451) | `96defc1` | 端侧 ASR 模型管理（下载/校验/删除） | success | debug `4BB4F416…` / release `F169E697…` |
| [#19](https://github.com/viceren/SubPlayer/actions/runs/50440670077) | `5a62da8` | 字幕源接口校正（SubDL/Wyzie/迅雷） | success | debug `4247C68D…` / release `35231684…` |
| [#20](https://github.com/viceren/SubPlayer/actions/runs/50466521977) | `018bf31` | 原生 mpv 内核集成（真实 libmpv-android 0.5.1） | success | debug `7D68831E…` / release `026FFBE6…` |
| [#21](https://github.com/viceren/SubPlayer/actions/runs/50496373903) | `09f69dc` | 主播放器可切换 mpv 内核 + Noto Sans SC 字幕字体 | success | debug `2371F2BB…` / release `0C5278AB…` |
| [#22](https://github.com/viceren/SubPlayer/actions/runs/50505918506) | `460780e` | release 只打 arm64-v8a（66 MB → 38 MB） | success | debug `505CEDC1…` / release `DB34AC73…` |
| [#23](https://github.com/viceren/SubPlayer/actions/runs/50550832338) | `88dbae4` | 关于页 GPL 源码入口 + ABI 变体隔离修复 | success | debug `85D97471…` / release `BB92DDAA…` |
| [#24](https://github.com/viceren/SubPlayer/actions/runs/50585052597) | `72e6481` | 音轨抽取 + AI 字幕生成链路 | **failure** | 下载取消测试 CI 偶发超时 → 已修 |
| [#25](https://github.com/viceren/SubPlayer/actions/runs/50585800265) | `ebe501e` | 修复下载取消旗标竞态 | success | debug `FC455139…` / release `FBFF4900…` |
| [#26](https://github.com/viceren/SubPlayer/actions/runs/50590382341) | `fc119c2` | 弹幕模块（dandanplay 搜索/匹配/解析） | success | debug `F8F002B4…` / release `3531E835…` |
| [#27](https://github.com/viceren/SubPlayer/actions/runs/50593232365) | `f8ea0ef` | 弹幕画面叠加渲染 + 时间轴 | success | debug `7AA0D219…` / release `34A8A8E1…` |
| [#28](https://github.com/viceren/SubPlayer/actions/runs/50595197074) | `80ecaf7` | 设置中心 + 深色主题 | success | debug `BA80B878…` / release `8E88986A…` |
| [#29](https://github.com/viceren/SubPlayer/actions/runs/50597708727) | `e314b84` | 媒体信息页 | success | debug `AAA20672…` / release `0080EFF1…` |
| [#30](https://github.com/viceren/SubPlayer/actions/runs/50604030251) | `919d7cb` | 剪辑导出 + 下载取消测试稳定性 | success | debug `DE0394C4…` / release `E3E53F31…` |
| [#31](https://github.com/viceren/SubPlayer/actions/runs/50619530165) | `008a5dd` | 扫码添加（CameraX + ZXing） | success | debug `A9720415…` / release `AF7D22E5…` |
| [#32](https://github.com/viceren/SubPlayer/actions/runs/50624387912) | `2f4170a` | 保险库（生物识别加密） | success | debug `096EF60A…` / release `355926DB…` |
| [#33](https://github.com/viceren/SubPlayer/actions/runs/50633500278) | `9c83fcd` | 诊断报告页 | success | debug `3E88DDD7…` / release `D5F47678…` |
| [#34](https://github.com/viceren/SubPlayer/actions/runs/50694827437) | `89a8f35` | OpenList 网盘（纯 HTTP 客户端） | success | debug `208E9F30…` / release `5BFE5C8F…` |
| [#35](https://github.com/viceren/SubPlayer/actions/runs/50698550792) | `a7d14e9` | Lua 脚本管理（mpv load-script） | success | debug `536EAA12…` / release `293F343E…` |
| [#36](https://github.com/viceren/SubPlayer/actions/runs/50702710364) | `e76c67b` | 开发者选项（调试日志 + 自定义 mpv 选项） | success | debug `5E7C6FBF…` / release `437478A0…` |
| [#37](https://github.com/viceren/SubPlayer/actions/runs/50707796175) | `405a681` | 真机回归：修复扫码 CAMERA 运行时权限 | success | debug `8AF0912E…` / release `094E61AF…` |
| [#38](https://github.com/viceren/SubPlayer/actions/runs/50714397663) | `cfd1118` | 移除保险库功能 | success | debug `664DE9AF…` / release `8C354333…` |
| [#39](https://github.com/viceren/SubPlayer/actions/runs/50725153642) | `ac51a8a` | 本地音乐模块（MediaStore + ExoPlayer） | success | debug `B2431E9D…` / release `50B3C4CC…` |
| [#40](https://github.com/viceren/SubPlayer/actions/runs/50728865030) | `327c645` | 网络媒体库 Plex/Emby/Navidrome | success | debug `CDAF45A5…` / release `171B1A00…` |
| [#41](https://github.com/viceren/SubPlayer/actions/runs/50733077729) | `506888b` | 歌词（LRClib 公开 API） | success | debug `4EB17FDA…` / release `B3682FEF…` |
| [#42](https://github.com/viceren/SubPlayer/actions/runs/50739342300) | `32b21f3` | 桌面音乐小组件 | success | debug `2E99F1DD…` / release `BCF59B25…` |
| [#43](https://github.com/viceren/SubPlayer/actions/runs/50746009037) | `ba9a562` | 修复本地文件网格切换 | success | debug `2C10F274…` / release `0B74A77E…` |
| [#44](https://github.com/viceren/SubPlayer/actions/runs/50752262617) | `5666cc7` | 本地目录搜索 | success | debug `F7491E03…` / release `9D29C6EA…` |
| [#45](https://github.com/viceren/SubPlayer/actions/runs/50760268590) | `03ed61f` | 壁纸主题 | success | debug `681A0DA4…` / release `A6F1B775…` |
| [#46](https://github.com/viceren/SubPlayer/actions/runs/50771523491) | `2b2b6bd` | 隐私与安全页 | success | debug `895609F7…` / release `0EF7F5C8…` |
| [#47](https://github.com/viceren/SubPlayer/actions/runs/50790215996) | `198ceee` | 目录页设置按钮接入设置中心 | success | debug `C2B900F2…` / release `953F949D…` |
| [#48](https://github.com/viceren/SubPlayer/actions/runs/50796441157) | `c47f200` | 隐私文件夹（轻量隐藏） | success | debug `74A774EC…` / release `386CC75A…` |
| [#49](https://github.com/viceren/SubPlayer/actions/runs/50835232599) | `0ae1d63` | 目录页网格切换 | success | debug `0784CDA8…` / release `F8FCEDDC…` |
| [#50](https://github.com/viceren/SubPlayer/actions/runs/50963782937) | `386d88b` | 端侧 ASR 推理（sherpa-onnx） | success | debug `52B5BFD7…` / release `4D882B10…` |
| [#51](https://github.com/viceren/SubPlayer/actions/runs/50965253423) | `acca020` | 端侧 ASR 文档更新（276 单测） | success | debug `A04FD67E…` / release `11477692…` |
| [#52](https://github.com/viceren/SubPlayer/actions/runs/50990770815) | `6802c72` | 效果链（Anime4K shader，仅 mpv） | success | debug `C3005EC2…` / release `443F0E29…` |
| [#53](https://github.com/viceren/SubPlayer/actions/runs/50998035162) | `a97b8af` | 补齐 Moonshine/ReazonSpeech 端侧推理 | success | debug `D3F01401…` / release `B306F807…` |
| [#54](https://github.com/viceren/SubPlayer/actions/runs/51005837214) | `4d2844a` | 16KB 页对齐 + 合规文档补齐 | success | debug `FD5F5209…` / release `D16349F7…` |
| [#55](https://github.com/viceren/SubPlayer/actions/runs/51011558180) | `d29bac9` | 效果链 HDR 色调映射 | success | debug `01D853E2…` / release `839CC9A4…` |
| [#56](https://github.com/viceren/SubPlayer/actions/runs/51038560654) | `c90f070` | 真机对齐 NeoPlayer 实时字幕 | success | debug `1FF9590F…` / release `DC2A1BDF…` |
| [#57](https://github.com/viceren/SubPlayer/actions/runs/51054023375) | `0eb5655` | 设置页与首页差异对齐 | success | debug `D5136025…` / release `51B6F9B5…` |
| [#58](https://github.com/viceren/SubPlayer/actions/runs/51292026468) | `dc61177` | 精细 VAD 分句（Silero VAD） | success | debug `50F81080…` / release `AADF2E47…` |

## CI 流程做了什么

1. `actions/checkout` + `setup-java@v4`（temurin 17）
2. 安装/接受 Android SDK 许可——注意这里是 `yes | sdkmanager --licenses` 的非交互写法；
   `android-actions/setup-android@v3` 会卡在交互式许可提示上，所以没有用它
3. `./gradlew --no-daemon testDebugUnitTest`（292 个 Kotlin 单元测试）
4. `./gradlew --no-daemon assembleDebug`
5. 验证 APK 已打包 `libmpv.so` / `libplayer.so` / `libavcodec.so`（arm64-v8a 与 x86_64）
6. 上传 debug APK 与 `sha256sum` 产物（保留 30 天）
7. `./gradlew --no-daemon assembleRelease`（R8 + 资源缩减）
8. 用 debug keystore 给 release 包签名（`apksigner`，仅供安装验证），断言包内无 x86_64 原生库，
   并上传 `subplayer-replica-release`（仅 arm64-v8a，约 62 MB，含 sherpa-onnx arm64 .so 25.3 MB）

## 手动触发

仓库 Actions 页选择 `Android CI` → `Run workflow`，或本地：

```bash
gh workflow run android.yml
```

## 下载制品

```powershell
$h = @{ Authorization = "Bearer $env:GH_TOKEN"; Accept = "application/vnd.github+json" }
$run = 50018410622
$art = Invoke-RestMethod -Uri "https://api.github.com/repos/viceren/SubPlayer/actions/runs/$run/artifacts" -Headers $h
Invoke-WebRequest -Uri "https://api.github.com/repos/viceren/SubPlayer/actions/artifacts/$($art.artifacts[0].id)/zip" -Headers $h -OutFile "$env:TEMP\apk.zip"
Expand-Archive -LiteralPath "$env:TEMP\apk.zip" -DestinationPath "$env:TEMP\apk" -Force
```

> 下载制品走 GitHub API 需要认证；本机用 git 凭证管理器里存的 token（`git credential fill` 取 password）即可。

## 关于推送的约定

仓库地址 https://github.com/viceren/SubPlayer 已配置为 `origin`（git 代理走系统 127.0.0.1:7897）。
**后续只有你明确要求时才推送**：日常改动只提交到本地（`git commit`），确需推送时我会先把要推的内容列清楚再执行。

## 已知的 CI 调整记录

- 第一次运行失败：`android-actions/setup-android@v3` 在 `sdkmanager --licenses` 的交互提示上挂住 → 改为管道喂 `yes`
- 第二次失败：`LocalStreamProxyTest` 的端口关闭探测在 Linux 上不稳定 → 改为断言 OS 无关的可观测状态
  （`isRunning()` / `bindAddress()` / `getStreamUrl()`），并新增 `bindAddress()` 访问器
- 期间还修掉一个本地断言错误：`ServerSocket.getLocalPort()` 在 `close()` 后并不保证返回 `-1`
- 播放器里程碑：`MediaSessionService` 必须带
  `androidx.media3.session.MediaSessionService` 的 intent-filter，否则 MediaController 的
  `SessionToken` 在真机上直接抛异常（已修，见提交 761a51a）
- 真机 ANR：`PlayerActivity.onStart` 每次显式 `startForegroundService` 播放服务，空闲后再次进入
  触发 `ForegroundServiceDidNotStartInTimeException` → 移除显式调用（提交 299fcca）
- 真机点击渗透：播放器没隐藏系统栏，底部图标被桌面任务栏盖住，点击落到其它应用 → 沉浸模式
  + `statusBarsPadding`/`navigationBarsPadding`（提交 977211d）
- 模拟器实测崩溃：Android 11+ 在 `setContent` 之前调 `window.insetsController` 抛 NPE →
  `enterImmersive` 移到 `window.decorView.post` 并加 `runCatching` 保底（提交 b338055）
