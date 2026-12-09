# SubPlayer 复刻规格 (SPEC)

| 项目 | 内容 |
|---|---|
| 复刻目标 | NeoPlayer `live.alist.mpv.gp` v1.8.5-playstore（设备实测版本，lastUpdate 2026-12-07） |
| 复刻产物 | Android 应用 **SubPlayer**，包名 `com.subplayer.app` |
| 工作模式 | **净室（clean room）**：只观察真机可见 UI 与行为；不反编译、不抓包破鉴权、不复制原版代码/素材/品牌 |
| 验证设备 | PNM-AN20（2172×2352 @ 480dpi，Android 16/API 36） |
| 交付深度 | **分期至 L3 局部**（用户确认），默认目标 L3，L4/L5 明确不覆盖 |
| 技术栈 | Kotlin + Jetpack Compose + Media3/ExoPlayer；AGP 9.1.0 / Kotlin 2.3.20 / Gradle 9.4.1 / compileSdk 37 |

> 净室声明：本规格的所有结论均来自 `evidence/` 下的截图与 `uiautomator` 语义树，
> 不引用 `D:\A - neo` 中既有的反编译分析材料。

---

## 1. 深度等级与验收口径

| 级别 | 本项目取舍 | 说明 |
|---|---|---|
| L0 截图拼装 | 已超越 | — |
| L1 界面还原 | ✅ 本期达成 | 5 个主页面 + 文件列表 + 播放页 + 设置页布局/Token 一致，可导航 |
| L2 交互可用 | ✅ 本期基本达成 | 导航切换、文件夹进出、真实媒体扫描、真实播放/暂停/拖拽/上一个下一个 |
| L3 效果一致 | ⏳ 分期目标 | 已达成：本地视频真播放、时长/进度/自动下一集；待补：外挂字幕、音轨切换、播放进度记忆 |
| L4 状态与边界 | ❌ 不覆盖 | 失败/取消/恢复/并发/权限边界仅做最小处理 |
| L5 商业化 | ❌ 不覆盖 | 账号、额度、支付、风控、推送一律不做 |

---

## 2. 页面清单（证据编号 ↔ 屏幕）

| # | 屏幕 | 入口 | 证据 | 复刻状态 |
|---|---|---|---|---|
| P01 | 首页 / 本地视频（文件夹卡片） | 侧栏「视频」 | `n001-home.png`, `s002/s003-home.png` | ✅ 已还原 |
| P02 | 视频文件列表 | 首页文件夹卡片 | `n010-filelist.png`, `s004-filelist.png` | ✅ 已还原 |
| P03 | 播放页（全屏） | 文件列表条目 / FAB | `n011-player.png`, `n012-player-controls.png`, `s005-player.png` | ✅ 已还原 + 真实播放 |
| P04 | 本地音乐 | 侧栏「音乐」 | `n006-folder-camera.png`（误路由捕获）, `s006-music.png`, `mu02/mu04/mu08/mu10` | ✅ 已还原 + 六 tab 真实数据 |
| P05 | 本地网络（SMB/FTP/WebDAV） | 侧栏「网络」 | `n003-rail1316.png`, `s007-network.png`, `net13/net14/smb02` | ✅ 已还原 + WebDAV/SMB 真连接 |
| P06 | 媒体服务器（Jellyfin/Emby） | 侧栏「媒体库」 | `n004/n005-rail1496.png`, `s008-server.png`, `jf02/jf05/jf07` | ✅ 已还原 + Jellyfin 真连接 |
| P07 | 我的 | 侧栏「我的」 | `n008-profile.png`, `s009-profile.png` | ✅ 已还原 |
| P08 | 设置 | 齿轮图标 | `n007-settings.png`, `s010-settings.png`, `st01/st13` | ✅ 已还原 + 4 项真实生效 |
| P09 | 搜索 / 排序弹层 | 顶栏图标 | — | ⏳ 未做（图标占位） |
| P10 | 网络连接添加向导 | P05「添加」 | — | ⏳ 未做 |

---

## 3. 导航图

```
                        ┌──────────── 侧栏（常驻，宽 72dp）────────────┐
                        │  Logo(切换播放模式)                          │
                        │  ▸ 视频  ✦  音乐   网络   媒体库   我的       │
                        └──────────────────────────────────────────────┘
 P01 首页 ──点文件夹卡片──▶ P02 文件列表 ──点条目/FAB──▶ P03 播放页(全屏)
   ▲                                                      │
   │◀──────────────── 返回 ────────────────────────────────┘
 P01 ──齿轮──▶ P08 设置 ──返回──▶ P01
 P04 / P05 / P06 / P07 为侧栏一级页面，互不嵌套
 P03 为独立全屏 Surface，不渲染侧栏
```

侧栏选中态：52dp 圆形淡紫底色 `#BCCAFB` + 深色图标；未选中仅图标 `#4C5162`。

---

## 4. 设计 Token（从截图区域主色采样）

| Token | 值 | 用途 | 采样来源 |
|---|---|---|---|
| `bg` | `#FAF8FE` | 全屏背景 | 首页空白区 100% |
| `title` | `#505D87` | 页面大标题（30sp Bold） | 「NeoPlayer」文字 27% |
| `textPrimary` | `#303239` | 主文本（文件名、设置标题） | 文件列表 |
| `textSecondary` | `#5D5F67` | 次文本（文件夹名、正文） | 卡片标题 |
| `textTertiary` | `#7C7F8C` | 辅助（路径、副标题、空态说明） | 空态正文 |
| `iconIdle` | `#4C5162` | 未选中图标/侧栏 | 侧栏图标 8% |
| `accentSoft` | `#BCCAFB` | 选中胶囊、FAB 底、开关 | FAB 90% |
| `accentDeep` | `#4B3886` | 品牌紫（logo 几何、主色） | logo 51% |
| `accentText` | `#34426B` | 淡紫底上的图标/文字 | FAB 图标 |
| `chipBg` | `#E7E7F0` | 尺寸/Videos 胶囊、设置图标块 | chip 69% |
| `folderIconBg` | `#DDE3F0` | 文件夹卡片底 | 文件夹图标块 |
| `folderIcon` | `#747FA1` | 文件夹图标实色 | 100% |
| `playerAccent` | `#4F5D87` | 播放器进度条已播段 | 控制条 1% |
| `divider` | `#E4E6F0` | 分隔线 | 设置列表 |

字号：大标题 30–34sp Bold；文件夹名 19sp Medium；文件名 16sp；副标题/路径 13sp；
chip 13sp；播放器顶部标题 15sp；时间码 13sp。

圆角：文件夹图标块 18dp；缩略图 12dp；chip 8dp；FAB 20dp；图标圆按钮 圆形。

---

## 5. 状态矩阵

### P01 首页
| 状态 | 触发 | 期望 |
|---|---|---|
| 空库 | 无视频或未授权 | 空态 + 引导授权 |
| 有库 | 扫描到 MediaStore bucket | 每个 bucket 一张卡片：名称 / 父路径 / N Videos / 总大小 |
| 多文件夹 | ≥2 bucket | 按名称升序 |

### P02 文件列表
| 状态 | 触发 | 期望 |
|---|---|---|
| 列表 | 进入 folder | 缩略图 + 时长角标 + 文件名 + 大小胶囊 |
| 缩略图缺失 | 解码失败/API<29 | 灰底占位（不崩） |
| 点击条目 | 任意行 | 以该行 index 进入播放页 |

### P03 播放页
| 状态 | 触发 | 期望 |
|---|---|---|
| 播放中 | 进入 | 自动起播，进度条实时刷新（1s 轮询） |
| 暂停 | 点中央按钮 | 图标切换，进度停 |
| 拖拽 | 拖动进度条 | 立即 seek |
| 播放结束 | STATE_ENDED | 清除断点 → 自动切下一条（最后一条回到第一条） |
| 画面比例 | `onVideoSizeChanged` | 按视频宽高比居中适配（letterbox） |
| 断点续播 | 该文件有历史位置 | 起播即 `seekTo`；位置落在片尾 3s 内视为已看完，从头播 |
| 同名字幕 | 同目录存在 `同名.srt/.ass/.vtt`（含 `A.zh.srt`） | 自动挂载并渲染在第 268dp 高度处 |
| 手动字幕 | 字幕面板「选择字幕文件…」 | SAF 选择后立即挂载，`takePersistableUriPermission` |
| 关闭字幕 | 字幕面板「关闭字幕」 | `setTrackTypeDisabled(TEXT, true)`，勾选态跟随 |

### P04–P08 静态页
空态统一形态：112dp 圆角块图标 + 标题 20sp + 说明 14sp + 可选胶囊按钮。

---

## 6. 分期计划

| 期 | 内容 | 状态 |
|---|---|---|
| **P1** | 工程脚手架 + 5 个一级页 + 文件列表 + 播放页 + 真实扫描/播放 | ✅ 完成 |
| P2 | 外挂字幕（同名自动加载 + SAF 手选）、字幕/音轨轨选择、播放进度记忆 | ✅ 完成（见 `ACCEPTANCE-P2.md`） |
| P3 | SMB / WebDAV 真实连接、目录浏览、串流播放（含 Range 寻道） | ✅ 完成（见 `ACCEPTANCE-P3.md`） |
| P4a | 远程字幕挂载（WebDAV/SMB 同名词干匹配） | ✅ 完成（见 `ACCEPTANCE-P4a.md`） |
| P4b | 媒体服务器 Jellyfin/Emby（登录、媒体库浏览、直连串流） | ✅ 完成（对 mock 验证，见 `ACCEPTANCE-P4b.md`） |
| P5 | 音乐库（MediaStore audio + 六 tab + 迷你播放条联动） | ✅ 完成（见 `ACCEPTANCE-P5.md`） |
| P6 | 设置项落地（主题/排序/续播/字幕开关）、文件列表搜索与排序 | ✅ 完成（见 `ACCEPTANCE-P6.md`） |
| P7 | 开关行为补验、返回导航修复、音乐搜索 | ✅ 完成（见 `ACCEPTANCE-P7.md`） |
| P8 | 专辑封面（MediaStore albumart + 内嵌封面兜底） | ✅ 完成（见 `ACCEPTANCE-P8.md`） |
| P9 | 后台播放（MediaSessionService）+ 最终收口验收 | ✅ 完成（见 `ACCEPTANCE-P9-FINAL.md`） |

## 追加需求（用户后续要求补齐原「不做」清单）

| 期 | 内容 | 状态 |
|---|---|---|
| P10 | FTP / IPTV-M3U / 弹幕 | ✅ 完成（见 `ACCEPTANCE-P10.md`） |
| P11 | OpenList 网关 / DLNA 投屏 | ✅ OpenList 完成；DLNA 代码完成、端到端受网段限制（见 `ACCEPTANCE-P11.md`） |
| P12 | MPV 双内核 / HDR / Anime4K / MEMC | 待做（需 NDK native 与 GPU shader） |
| P12 | 云同步（WebDAV 后端：设置 + 播放进度） | ✅ 完成（见 `ACCEPTANCE-P12.md`） |
| P13 | MPV 双内核接入 | ⚠️ 当时未跑通（保留排查记录，见 `ACCEPTANCE-P13.md`） |
| P14 | **MPV 双内核跑通** + 画质选项（MEMC/HDR/去色带） | ✅ 内核跑通（真机出画）；画质选项生效但效果未量化（见 `ACCEPTANCE-P14.md`） |
| P15 | MPV 页功能对齐（外挂字幕 / 弹幕 / 续播） | ✅ 完成（见 `ACCEPTANCE-P15.md`） |
| P16 | MPV 轨道切换 + 手动选字幕 | ✅ 完成（手选字幕未端到端验证，见 `ACCEPTANCE-P16.md`） |
| P17 | 投屏局域网桥 + 双引擎接入（LocalMediaServer，Range 服务） | ✅ 桥与发布验证；端到端受网段限制（见 `ACCEPTANCE-P17.md`） |
| P18 | Anime4K 超分 / AI 实时字幕（SpeechRecognizer）/ PRO 本地授权模拟 | ✅ Anime4K shader 加载验证；AI 字幕服务启动验证（识别需人声）；PRO 模拟真机验证（见 `ACCEPTANCE-P18.md`） |
| P5 | 音乐库（MediaStore audio）+ 迷你播放条真实联动 | 待做 |
| P6 | 设置项真实生效（语言/深色/手势）、搜索与排序 | 待做 |

---

## 7. 已知限制（不假装完成）

1. **播放内核**：用 Media3/ExoPlayer，非原版 MPV+Exo 双内核。不支持 4K 原盘 ISO、Dolby Vision P7、Anime4K 超分、MEMC 补帧、Vulkan 渲染。
2. **AI 字幕**：原版内置离线 ASR 模型与云端翻译；本项目仅规划「外挂字幕加载」，不做 ASR。
3. **网络能力**：OpenList/AList 网关、DLNA 投屏、IPTV(M3U)、自建弹幕接口均未实现。
4. **账号体系**：原版 PRO 内购与云同步不实现。
5. **品牌**：应用名、图标、文案均为自造，不给原版品牌做背书。
6. **P03 底部工具条**：15 个图标仅渲染 9 个占位，点击无功能。

---

## 8. 证据索引

- 原件侦察：`evidence/n001`–`n012`（截图 + uiautomator XML 成对）
- 复刻验证：`evidence/s001`–`s010`
- 侦察工具：`tools/recon.py`（`tree` / `clickables` / `rail` / `token` 四种模式）
