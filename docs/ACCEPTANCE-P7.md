# 第七期验收报告（P7：开关行为补验 + 返回导航 + 音乐搜索）

- 日期：2026-12-08
- 被测包：`com.subplayer.app` v0.1.0 (debug)
- 设备：PNM-AN20（Android 16）
- 构建：`gradlew :app:assembleDebug` → BUILD SUCCESSFUL

## 1. 补齐上一期没证据的两条开关

做法：直接写 `shared_prefs/subplayer_settings.xml` 后冷启动，避免真机点击坐标漂移
（开关本身的「点一下 → 落盘」路径在 P6 已验证过）。

| 场景 | 设置 | 结果 | 证据 |
|---|---|---|---|
| 关闭「自动加载字幕」后播放带同名 `.srt` 的视频 | `auto_subtitle=false` | ✅ 播放到 00:06（字幕窗口 5–9s 内）**没有任何字幕** | `au01-autosub-off.png` |
| 「继续播放」开启：播放到 ~5s → 返回 → 重新打开同一视频 | `resume_enabled=true` | ✅ 从 **00:05** 续播 | `rs01-resume-on.png` |
| 「继续播放」关闭：同样步骤（上次断点 ~5s） | `resume_enabled=false` | ✅ 从 **00:01** 重新开始 | `rs02-resume-off.png` |

对照组：P6 的 `rg3-local-play.png` 同一条视频、同一字幕窗口，开启时显示「第二句 —— 同名字幕已生效」。
三条合起来能证明开关是真的在控制行为，而不是摆设。

## 2. 本轮修复的缺陷：硬件返回键直接退出应用

P1~P6 期间播放页/目录浏览页/设置页都没有接管返回键，按系统 BACK 会**结束 Activity**
（测试中多次出现"按返回被弹回桌面，随后误触打开了别的 App"）。

修复：在 `PlayerScreen`、`FolderScreen`、`RemoteBrowserScreen`、`SettingsScreen` 加
`BackHandler`。远程浏览页还做了分级返回：子目录 → 上级目录 → 退出浏览。

验证：在播放页按系统 BACK，`mCurrentFocus` 仍是 `com.subplayer.app`，界面回到 `Camera` 文件列表
（`bk01-after-back.xml`）。

## 3. 新增：音乐搜索

音乐页放大镜切换搜索框，按歌名 / 艺人 / 专辑做子串匹配（忽略大小写）；
搜索期间五个 tab 的分组都基于过滤后的曲目；无匹配时显示「没有匹配结果」空态。
同时给搜索框加了打开即自动聚焦（`FocusRequester`）。

验证：输入 `test` → 列表只剩「Test Track / Tester · Demo Album」，其余 4 首被过滤掉
（`ms10-music-search.png`）。

> 测试脚本踩坑记录：设备自带中文输入法会把 `input text` 的字母停在拼音候选区（截图里能看到
> 候选条上的 "test"），必须再发一次 `KEYCODE_ENTER` 才会提交上屏。这是测试方法问题，不是应用缺陷。

## 4. 已知限制 / 未做

1. 网络目录（WebDAV/SMB/Jellyfin）**没有搜索**。
2. 音乐搜索不搜流派与文件夹名。
3. 排序设置只影响视频文件列表，不影响音乐。
4. 后台播放（MediaSessionService）、通知栏/锁屏控制、专辑封面仍未做。
5. 语言切换 / 手势 / PRO 三行仍是静态占位。

## 5. 下一步

后台播放 + 专辑封面（让音乐链路到 L3），或网络目录搜索；再往后是 P8：把 `SPEC.md` §7 的
已知限制按「能做到 / 做不到」逐条收口，产出最终验收报告。
