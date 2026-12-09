# 第六期验收报告（P6：设置项落地 + 搜索/排序）

- 日期：2026-12-08
- 被测包：`com.subplayer.app` v0.1.0 (debug)
- 设备：PNM-AN20（Android 16）
- 构建：`gradlew :app:assembleDebug` → BUILD SUCCESSFUL

## 1. 实现

`SettingsStore`（SharedPreferences + Compose 状态）：

| 设置 | 取值 | 生效范围 |
|---|---|---|
| 主题 `theme_mode` | SYSTEM / LIGHT / DARK | 全局配色，实时切换 |
| 视频排序 `video_sort` | 日期 / 名称 / 大小 | 文件列表排序 |
| 继续播放 `resume_enabled` | 开/关 | 播放器是否按 URI 续播 |
| 自动加载字幕 `auto_subtitle` | 开/关 | 是否挂载同名外挂字幕与远程字幕 |

- **主题**：`Theme.kt` 改成双调色板（浅色沿用原版采样值，深色同色相反相），
  通过 `SideEffect` 在 `SubPlayerTheme(darkTheme)` 时切换 `Tokens` 的 15 个颜色。
  `Tokens` 现在是 Compose 状态，所有读取它的界面会自动重绘。
- **设置页**：8 行里 4 行接成真实控件——外观（点击循环三态，右侧显示当前值）、
  视频排序（点击循环）、继续播放与自动加载字幕（Switch）。
- **搜索**：文件列表标题栏放大镜切换搜索框，按文件名子串（忽略大小写）过滤；
  列表与 FAB 都基于过滤后的结果，索引不会错位。
- **排序**：`List<VideoItem>.sortedBy(VideoSort)` 作用于文件夹内列表。

## 2. 实测

| 项 | 结果 | 证据 |
|---|---|---|
| 设置页真实控件与当前值 | ✅ 外观=跟随系统、视频排序=按日期、两个 Switch 默认开 | `st01-settings.png` |
| 切深色 → 全局变深 | ✅ 首页/设置全部变深（标题浅蓝、chip 深灰、FAB 深靛） | `st03-home-dark.png`, `st13-settings.png` |
| 设置持久化 | ✅ `shared_prefs/subplayer_settings.xml`：`theme_mode=DARK`、`video_sort=NAME`、`auto_subtitle=false/true` 均落盘 | 见报告正文 |
| 排序生效 | ✅ 按日期时首条 `VID_20240610_185321`，切「按名称」后首条变成 `VID20260102111704` | `st11` |
| 搜索过滤 | ✅ 输入 `185` 后只剩两个 `185xxx` 文件 | `st08-search-filtered.png` |
| 本地播放 + 同名字幕 | ✅ 00:05/00:10，显示「第二句 —— 同名字幕已生效」 | `rg3-local-play.png` |
| 远程（WebDAV）播放 + 远程字幕 | ✅ 00:06/00:10，字幕正常 | `rg6-remote-play.png` |

## 3. 本轮发现并修复的重要缺陷（非本期引入）

**本地视频从 P4 起就一直播不了**。P4 为了给远程播放加 `Authorization`，把播放器的
媒体源工厂换成了纯 `DefaultHttpDataSource.Factory`，于是本地 `content://` URI 直接失败：

```
E ExoPlayerImplInternal: Caused by: java.net.MalformedURLException: unknown protocol: content
  at androidx.media3.datasource.DefaultHttpDataSource.makeConnection
```

P4/P5 两期我只测了远程播放与音乐（音乐用的是独立播放器），本地视频一直没回归，所以没被发现。

修复：改用 `DefaultDataSource.Factory(context, httpFactory)` 作为底层，按 URI 协议分发
（content / file / http(s)），HTTP 头只对 http 生效。修复后本地与远程都验证通过（见上表）。

## 4. 未验证 / 未实现

1. **关闭「自动加载字幕」的行为**没有拿到可用截图：两次尝试里播放器都停在 0s
   （当时本地播放还是坏的，正是第 3 节的缺陷），修好后只验证了「开」的一侧。
   开关本身的持久化已验证（`auto_subtitle=false` 落盘）。**这一条要留到下期补。**
2. **「继续播放」开关**只验证了持久化，没有做「关掉后重新进入是否从头播」的端到端验证。
3. **语言切换、手势、PRO 版本**三行仍是静态占位（原版也不在本次复刻范围内）。
4. **搜索只做了视频文件列表**；音乐、网络目录没有搜索。
5. 主题实现用「可变全局 Tokens + SideEffect」而非 CompositionLocal，属于技术债：
   首次组合会先用上一套配色画一帧。已在代码注释标注。

## 5. 下一步

补上面两条开关的行为验证；然后音乐搜索、列表页搜索，以及 P5 遗留的后台播放
（MediaSessionService）与专辑封面。
