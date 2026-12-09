# 第二十二期验收报告（P22：KTX 清理）

- 日期：2026-12-09
- 工程：D:\A - SubPlayer
- 设备：PNM-AN20 仍离线（纯 JVM/构建工作）

## 目标

lint 从 33 warnings 降到 5：把 `prefs.edit().putX(...).apply()` 改为 KTX `prefs.edit { ... }`，把字面量 `Uri.parse("...")` 改为 `"...".toUri()`。

## 改动

| 文件 | 改动 |
|---|---|
| SettingsStore.kt | 10 处 prefs.edit 改 KTX |
| PlaybackPrefs.kt | 3 处（含 persist 的 putString） |
| CloudSync.kt | 4 处（含 2 个 putLong） |
| RemoteStore.kt | 1 处 putString |
| M3uParser.kt | 2 处（putString + remove） |
| AlbumArt.kt | Uri.parse 字面量 → toUri |
| IptvScreen.kt | Uri.parse(channel.url) → channel.url.toUri() |
| WebDavClient.kt | Uri.parse(withoutQuery) → withoutQuery.toUri() |
| PlayerScreen.kt | 3 处（remoteSubtitle + 2 个 package: URI）→ toUri |

## 保留项（有意不改）

- NetworkScreens.kt:334 `Uri.parse(RemoteAccess.playUrl(...))`：变量不是字面量，`toUri()` 对无 scheme 字符串会解析失败，保持 `Uri.parse` 更安全（lint 只是建议）。

## 验证

- lint：0 errors / 5 warnings（33→5）
- 单元测试：11/11 通过
- assembleDebug：BUILD SUCCESSFUL