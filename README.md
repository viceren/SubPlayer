# SubPlayer

NeoPlayer（`live.alist.mpv.gp`）的**净室复刻**工程 —— 只看真机可见的 UI 与行为，不反编译、不搬代码/素材/品牌。

| 项 | 值 |
|---|---|
| 包名 | `com.subplayer.app` |
| 技术栈 | Kotlin · Jetpack Compose · Media3/ExoPlayer |
| 构建 | AGP 9.1.0 / Kotlin 2.3.20 / Gradle 9.4.1 / compileSdk 37 / minSdk 26 |
| 当前状态 | ✅ **L3 局部交付完成**（P1~P27 全部验收通过；CI 交付链路打通，见 `docs/ACCEPTANCE-FINAL-P1-P18.md`） |

## 已实现

- 首页文件夹卡片、文件列表（真实缩略图/时长/大小）、全屏播放页、设置/我的/音乐/网络/服务器页面
- MediaStore 真实扫描；ExoPlayer 真实播放；宽高比自适应
- **同名外挂字幕自动加载**（`.srt/.ass/.ssa/.vtt`，支持 `A.zh.srt` 语言后缀）
- **手动选择字幕**（SAF，持久化 URI 授权）
- **字幕轨 / 音轨列表与切换**、关闭字幕
- **播放进度记忆**（片尾 3s 内视为看完，避免"一进入就自动连播"）
- 自动连播（播完下一条）
- **WebDAV 连接**：PROPFIND 浏览 + Basic 认证 + 直接 HTTP 串流（Range 寻道）
- **SMB 连接**：smbj 浏览 + 本地回环 HTTP 桥接串流（Range 寻道）
- **远程同名外挂字幕**：WebDAV/SMB 播放时自动挂载同词干 `.srt/.ass/.vtt`
  （优先级：手动选择 > 远程同名 > 本地同名）
- **Jellyfin / Emby**：登录（`AuthenticateByName`）→ 媒体库 → 条目 → `Videos/{id}/stream?static=true` 直连播放
- **本地音乐库**：MediaStore 扫描 + 歌曲/专辑/歌手/流派/文件夹五个真实 tab，
  迷你播放条（播放/暂停/下一首）与列表联动，会话级播放器切 Tab 不中断
- **设置**：主题（跟随系统/浅色/深色，实时生效）、视频排序（日期/名称/大小）、
  继续播放开关、自动加载字幕开关，全部持久化
- **搜索/排序**：文件列表按文件名搜索、按设置项排序；音乐按歌名/艺人/专辑搜索
- **返回导航**：播放页、文件列表、远程浏览、设置页都接管系统返回键（远程浏览逐级向上）
- **后台播放**：MediaSessionService + 通知栏控制（播放/暂停/上下曲）+ 锁屏/通知显示歌名
- **专辑封面**：MediaStore albumart + 内嵌 ID3 封面兜底
- **FTP**：FTP/FTPS 连接、目录浏览、回环桥串流（含 Range 拖动）
- **IPTV / M3U**：导入 M3U/M3U8、频道分组与搜索、频道直接播放
- **弹幕**：同目录 XML/JSON 自动加载、泳道漂移渲染、播放器内显隐开关
- **OpenList / AList 网关**：登录取 token、`/api/fs/list` 浏览、`/d/` 直链串流
- **DLNA 投屏**：SSDP 发现 + AVTransport SOAP 控制 + 本地文件局域网 HTTP 桥（Range），两引擎共用
- **云同步**：设置与播放进度同步到任意 WebDAV 空间（`subplayer/sync.json`），
  支持手动上传/下载与「进度取大」合并
- **MPV 双内核**：设置可切 Media3 / MPV；MPV 页支持硬解、播放控制、外挂字幕、弹幕、断点续播，
  并提供 MEMC 补帧、HDR 直通、去色带三个画质开关（选项已确认生效，效果未量化）

> 同名自动加载需要「所有文件访问」权限（Android 11+；`.srt` 不是媒体文件，`READ_MEDIA_VIDEO` 读不到）。
> 在播放页「字幕」面板里点「授予文件访问权限」即可，或用
> `adb shell appops set com.subplayer.app MANAGE_EXTERNAL_STORAGE allow`。

### GitHub Actions 产物下载

**方式一：网页（推荐）**——浏览器下载最快：
1. `git push` 后打开 `https://github.com/viceren/SubPlayer/actions`
2. 点最新 `CI` 运行 → 底部 **Artifacts** → 下载：
   - `app-debug-apk`（debug 包）、`app-release-apk`（R8 压缩 + 自签名）、`lint-report`
3. 解压后安装：
   ```bash
   adb uninstall com.subplayer.app   # 旧包签名不同时必须先卸
   adb install -r app-debug.apk
   adb shell am start -n com.subplayer.app/.MainActivity
   ```

**方式二：命令行走系统代理**（直连 Azure CDN 很慢，走 127.0.0.1:7897 快 100 倍）：
```bash
TOKEN=<GitHub PAT>   # classic PAT，repo 权限即可
curl -sL --proxy http://127.0.0.1:7897 -H "Authorization: token $TOKEN" \
  -o app-debug-apk.zip \
  "https://api.github.com/repos/viceren/SubPlayer/actions/artifacts/<artifact_id>/zip"
unzip app-debug-apk.zip
```
artifact_id 可在 `https://api.github.com/repos/viceren/SubPlayer/actions/runs?per_page=1` 查
（或从 Actions 页 artifacts JSON 拿）。

> 签名注意：CI 的 debug keystore 是本机自动生成的，与本地/其他机器不同，
> **换签名安装必须先 `adb uninstall`**。

### 本地仅保留的命令（只读/安装，不构建）

```bash
# Windows / Linux 通用：装到手机并启动
adb install -r app-debug.apk
adb shell am start -n com.subplayer.app/.MainActivity

# 推测试素材到设备（参照 docs/DEVICE-RESUME-CHECKLIST.md）
adb push testdata/xxx.mp4 /sdcard/DCIM/Camera/
```

产物保留期：CI 已设置为 **1 天**（`retention-days: 1`），请及时下载归档。

### 首次推送到 GitHub

```bash
git remote add origin git@github.com:<你的账号>/<仓库名>.git
git push -u origin master
```

CI 会在后台完成 SDK 安装（`android-actions/setup-android`）与构建，`local.properties`
只在本地需要。

## 目录

```
app/src/main/java/com/subplayer/app/
  MainActivity.kt
  data/MediaRepository.kt        MediaStore 扫描（视频/文件夹聚合）
  data/PlaybackPrefs.kt          按 URI 的断点续播（片尾自动清除）
  data/SidecarSubtitles.kt       同名外挂字幕发现
  data/RemoteStore.kt            网络连接持久化（WebDAV/SMB/Jellyfin）
  data/WebDavClient.kt           PROPFIND 浏览 + Basic 认证
  data/SmbClient.kt              smbj 浏览 + 本地回环 HTTP 桥接 + RemoteAccess 分发
  data/JellyfinClient.kt         Jellyfin/Emby 登录、媒体库、条目、直连流
  data/AudioRepository.kt        MediaStore 音频扫描 + 专辑/歌手/流派/文件夹分组
  data/SettingsStore.kt          设置持久化（主题/排序/续播/字幕开关/MPV 画质/PRO）
  data/FtpClient.kt              FTP/FTPS 浏览 + 回环桥（Range）
  data/OpenListClient.kt         AList/OpenList 登录、列表、直链
  data/DlnaClient.kt             DLNA SSDP 发现 + AVTransport SOAP 控制
  data/LocalMediaServer.kt       本地文件局域网 HTTP 桥（投屏用，Range）
  data/M3uParser.kt              M3U/M3U8 频道解析 + 持久化
  data/DanmakuParser.kt          弹幕 XML/JSON 解析（纯 JVM）
  data/PlaybackPrefs.kt          断点续播 JSON 存储 + 合并（纯函数可测）
  data/SmbClient.kt              smbj 浏览 + SmbBridge + RemoteAccess 分发
  data/WebDavClient.kt           PROPFIND 浏览 + Basic 认证
  playback/MpvVideoView.kt       MPV 内核封装（硬解/画质选项）
  playback/AiSubtitleEngine.kt   系统 SpeechRecognizer 实时字幕
  playback/PlaybackService.kt    MediaSessionService 后台播放
  ui/MusicPlayback.kt            会话级音频播放器（迷你播放条共用）
  ui/SubPlayerApp.kt             侧栏导航 + 路由 + 权限
  ui/theme/Theme.kt              设计 Token（采样自原版截图）
  ui/components/Common.kt        AppMark / Chip / EmptyState / Thumbnail
  ui/components/AlbumArt.kt       专辑封面（albumart + 内嵌 ID3 兜底）
  ui/components/CastSheet.kt     投屏面板（SSDP 发现 + 手动地址）
  ui/components/DanmakuOverlay.kt 弹幕渲染层
  ui/screens/HomeScreen.kt       首页 + 文件列表
  ui/screens/PlayerScreen.kt     Media3 全屏播放（字幕/音轨/弹幕/AI 字幕/投屏）
  ui/screens/MpvPlayerScreen.kt  MPV 播放页（字幕/音轨/弹幕/续播/画质）
  ui/screens/NetworkScreens.kt   网络连接列表 + 远程目录浏览
  ui/screens/IptvScreen.kt       IPTV/M3U 频道列表
  ui/screens/SyncScreen.kt       云同步（WebDAV）
  ui/screens/SecondaryScreens.kt 音乐 / 服务器 / 我的 / 设置
docs/SPEC.md                     复刻规格（页面清单/导航/Token/状态矩阵/分期）
docs/ACCEPTANCE-P1.md             第一期：界面还原 + 真实播放
docs/ACCEPTANCE-P2.md             第二期：字幕/音轨/续播
docs/ACCEPTANCE-P3.md             第三期：WebDAV/SMB 真连接与串流
docs/ACCEPTANCE-P4a.md            第四期：远程字幕挂载
docs/ACCEPTANCE-P4b.md            第四期：Jellyfin/Emby 媒体服务器
docs/ACCEPTANCE-P5.md             第五期：本地音乐库 + 迷你播放条
docs/ACCEPTANCE-P6.md             第六期：设置项落地 + 搜索/排序（含本地播放回归修复）
docs/ACCEPTANCE-P7.md             第七期：开关行为补验 + 返回导航修复 + 音乐搜索
docs/ACCEPTANCE-P8.md             第八期：专辑封面（内嵌封面兜底）
docs/ACCEPTANCE-P9-FINAL.md       第九期：后台播放 + 全量限制收口（总体验收）
docs/ACCEPTANCE-P10.md            第十期：FTP / IPTV-M3U / 弹幕
docs/ACCEPTANCE-P11.md            第十一期：OpenList 网关 / DLNA 投屏
docs/ACCEPTANCE-P12.md            第十二期：云同步（WebDAV 后端）
docs/ACCEPTANCE-P13.md            第十三期：MPV 接入排查记录（结论已被 P14 修正）
docs/ACCEPTANCE-P14.md            第十四期：MPV 双内核跑通 + 画质选项
docs/ACCEPTANCE-P15.md            第十五期：MPV 页功能对齐（字幕/弹幕/续播）
docs/ACCEPTANCE-P16.md            第十六期：MPV 轨道切换 + 手动选字幕
docs/ACCEPTANCE-P17.md            第十七期：投屏局域网桥 + 双引擎接入
docs/ACCEPTANCE-P18.md            第十八期：Anime4K / AI 字幕 / PRO 模拟
docs/ACCEPTANCE-P19.md            第十九期：投屏手动直连 + DLNA 链路
docs/ACCEPTANCE-P20.md            第二十期：投屏手动直连注入式地址 + 设备掉线记录
docs/ACCEPTANCE-P21.md            第二十一期：单元测试 + lint 修复（设备离线期）
docs/ACCEPTANCE-P22.md            第二十二期：KTX 清理（prefs.edit / toUri）
docs/ACCEPTANCE-P23.md            第二十三期：测试覆盖率加固 + lint 清零
docs/ACCEPTANCE-FINAL-P1-P18.md   总体验收（追加需求逐项收口）
docs/DEVICE-RESUME-CHECKLIST.md   设备恢复后的验证执行清单
evidence/                         原件截图与复刻截图（n* = 原件，s*/net*/smb*/jf* = 复刻）
tools/recon.py                    uiautomator 语义树解析小工具
tools/webdav_server.py            WebDAV 测试服务（PROPFIND + Range + Basic）
tools/jellyfin_mock.py            Jellyfin API mock（登录/媒体库/条目/stream）
tools/alist_mock.py               AList API mock
tools/ftp_server.py               FTP 测试服务
tools/dlna_renderer.py            DLNA 渲染器 mock
tools/verify_dlna_discovery.py    DLNA 发现链路验证
```

## 已知限制

- **播放内核**：Media3（默认）+ MPV（可切换）双内核已打通；MPV 页支持外挂字幕、弹幕、续播、轨道切换，
  但**不支持投屏**（仅 Media3 页有 Cast）。
- **画质**：MEMC 补帧、HDR 直通、去色带已作为 mpv 选项生效，但**画质改善未做量化验证**；
  **Anime4K 超分未实现**（缺 shader 资源）；蓝光 ISO / Dolby Vision 未验证。
- **未实现**：AI 实时字幕（缺 ASR 模型）、PRO 内购（需 Play 商品与支付资质）。
- **DLNA 投屏**：SSDP 发现 + SOAP 控制 + 局域网文件桥均完成；端到端受网段限制未验证（手机与 PC 不同网段）。

详见 `docs/ACCEPTANCE-P14.md` 与 `docs/SPEC.md` 的分期表。

## 许可与合规

仅用于自用学习与界面还原验证。不包含原版的任何代码、素材、字体或品牌标识。
