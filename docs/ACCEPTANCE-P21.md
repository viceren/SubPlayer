# 第二十一期验收报告（P21：单元测试 + lint 修复 —— 设备离线期间的代码质量加固）

- 日期：2026-12-09
- 工程：`D:\A - SubPlayer`，包 `com.subplayer.app`
- 设备：PNM-AN20 仍离线（本轮全部为不依赖真机的 JVM 工作）

## 1. 新增单元测试（11 个，全部通过）

| 测试类 | 覆盖 | 结果 |
|---|---|---|
| `M3uParserTest` | M3U 频道解析（名称/分组/logo/URL）、无 EXTINF 回退、空输入 | ✅ 4 个 |
| `DanmakuParserTest` | B 站 XML 弹幕（时间/颜色/实体解码）、JSON 数组、格式自动识别 | ✅ 4 个 |
| `FormattingTest` | `formatBytes`（B/KB/MB/GB）、`formatDuration`、`formatDurationBadge` | ✅ 3 个 |

**测试抓到 2 个真实缺陷并修复**：
1. **弹幕颜色解析错误**：B 站 `<d p="time,mode,fontsize,color,...">` 颜色是第 4 位，
   原代码取第 3 位（字号 25）导致颜色永远错。单测断言 `0xFFFF0000` 失败暴露，已修。
2. **手写 JSON 解析器的字符串值 bug**：正则把 `"hello"` 只捕获到引号，`trim('"')` 后变空串。
   用 PowerShell 复现定位，改为「引号字符串值 / 裸数字」双分支正则，已修。

顺带把 `parseJson` 从 Android `org.json` 改成纯 JVM 实现（原本 JVM 单测不可用）。

## 2. lint 从 25 errors 修到 0

| 修复 | 说明 |
|---|---|
| **PlaybackService MissingPermission** | `notify()` 前检查 `POST_NOTIFICATIONS`（Android 13+），无权限则跳过非前台通知（前台通知豁免）——真实崩溃风险 |
| **SidecarSubtitles NewApi** | `Environment.isExternalStorageManager()` 需 API 30+，加版本守卫（minSdk 26 时 API<30 返回 false）——真实崩溃风险 |
| **SyncScreen NonObservableLocale** | `Locale.getDefault()` 在 Composable 里不可观察，`remember` 捕获一次 |
| **UnsafeOptInUsageError ×19** | media3 `@UnstableApi` 在类/函数级加 `@OptIn` |

结果：**lint 0 errors / 33 warnings**（警告为提示性，不影响构建）。

## 3. 验证

- `:app:testDebugUnitTest` → 11 tests 全过
- `:app:assembleDebug` → BUILD SUCCESSFUL
- `:app:lintDebug` → 0 errors

## 4. 结论

设备离线期间完成两项真实质量改进：单测覆盖核心解析逻辑并揪出 2 个实际 bug；
lint 清零 3 类真实问题（权限崩溃、API 级别、Compose 可观察性）。等设备恢复后，
原有投屏端到端与回归清单（`DEVICE-RESUME-CHECKLIST.md`）不变。
