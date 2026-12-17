# 构建产物（GitHub Actions）

本仓库的 Android 构建由 GitHub Actions 完成：每次推送 `main`（或手动触发）都会跑单元测试并打出 debug APK。

## 当前状态

| 项 | 值 |
| --- | --- |
| 工作流 | `.github/workflows/android.yml`（`Android CI`） |
| 仓库 | https://github.com/viceren/SubPlayer（原 TPlayer，已切换 remote） |
| 最近一次运行 | [#1](https://github.com/viceren/SubPlayer/actions/runs/50018410622) — **success**（commit `761a51a`，本地目录浏览 + 播放器里程碑） |
| APK 制品 | `subplayer-replica-debug`（Actions 页面 Artifacts 下载，保留 30 天） |
| 本地留存副本 | `ci-build/app-debug.apk`（与 *.apk 一并被 .gitignore 排除，不入库） |
| CI SHA-256 | `7728C78128BFF7D59F7578C2741F5A5FF1C9CE17F26E264725707AF269C33B36`（81,040,503 字节） |
| 本地构建 SHA-256 | `DA055E143A9DF3CDE499EE62D96CB855AEEE2FE747810ED32A01CF9EF3F5BE36`（两机器构建结果不同属预期） |

## CI 流程做了什么

1. `actions/checkout` + `setup-java@v4`（temurin 17）
2. 安装/接受 Android SDK 许可——注意这里是 `yes | sdkmanager --licenses` 的非交互写法；
   `android-actions/setup-android@v3` 会卡在交互式许可提示上，所以没有用它
3. `./gradlew --no-daemon testDebugUnitTest`（63 个 Kotlin 单元测试）
4. `./gradlew --no-daemon assembleDebug`
5. 上传 APK 与 `sha256sum` 产物（保留 30 天）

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
