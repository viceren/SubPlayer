# AGENTS.md — SubPlayer 项目协作约定

> 本文件是该项目对所有协作者（人类或 AI 代理）的**强制性约定**。

## 1. 构建与交付（最重要）

**不要在本地构建 APK。** 唯一的构建通道是 GitHub Actions：

```
本地写代码 → git push → Actions 自动编译 → 下载 Artifacts 里的 APK
```

> **⚠️ 推送红线（最高优先级）：未经用户明确指令，禁止 `git push` 到 GitHub。**
> - 只有用户明确说出「推送 / push / 提交到 GitHub / 传到远端」等字样时才可 push。
> - 用户说「提交」仅指本地 `git commit`，**不等于**允许 push。
> - 本轮若用户没有明确推送指令，完成改动后只做本地 commit，绝对不要执行 `git push`。
> - 违反此条属于严重违规。

- push 后到仓库 **Actions** 页看 `CI` 运行结果（构建单测/lint/debug+release）。
- APK 产物在运行页底部 **Artifacts**：
  - `app-debug-apk`（debug 包）
  - `app-release-apk`（R8 压缩 + 自签名）
  - `lint-report`
- 本地只做：改代码、git 提交/push、`adb install` 已下载的产物、推测试素材。
- 本地禁止运行 `./gradlew assembleDebug/assembleRelease/testDebugUnitTest/lintDebug` 作为交付手段
  （仅当本地需要一次性排障且明确告知用户已由 Actions 覆盖时例外）。
- `local.properties` 仅本地有效，已被 `.gitignore` 排除，不影响 CI。
- **下载产物走系统代理 `127.0.0.1:7897`**（直连 Azure CDN 极慢，见 README「产物下载」）。
- CI 上用 `-Psubplayer.compileSdk=36` 构建（`android-37.0` 平台目录名非标准，runner 上
  AGP 9.1.0 解析不到；`android-36` 是传统命名，本地默认仍为 37）。
- CI 的 debug keystore 与本地不同，换签名安装前先 `adb uninstall com.subplayer.app`。

## 2. 代码风格

- Kotlin + Jetpack Compose + Media3/ExoPlayer（默认引擎）+ MPV（预编译 AAR）。
- SharedPreferences 统一用 KTX：`prefs.edit { putX(...) }`（需
  `import androidx.core.content.edit`）。
- URI 统一 `"...".toUri()`（需 `import androidx.core.net.toUri`）；
  变量尤其是不含 scheme 的路径仍用 `Uri.parse`。
- 新增纯逻辑（解析/合并/比较）优先写成**顶层 internal 纯函数**，并补 JVM 单测
  （`app/src/test/`，JUnit4，无需 Android 依赖）。
- lint 目标保持 **0 errors**。

## 3. 验收与证据

- 每期改动写 `docs/ACCEPTANCE-Pxx.md`，附命令、结果、日志/截图证据。
- 无法真实验证或无授权的部分必须明确标注（设备限制、外部资源、计费资质）。
- 真机验证步骤统一维护在 `docs/DEVICE-RESUME-CHECKLIST.md`。

## 4. 合规（净室复刻）

- Anime4K shader 来自官方 MIT 仓库（bloc97/Anime4K）。
- 参考：`docs/SPEC.md`（复刻规格）、`README.md`（总览）。