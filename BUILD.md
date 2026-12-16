# 构建产物（GitHub Actions）

本仓库的 Android 构建由 GitHub Actions 完成：每次推送 `main`（或手动触发）都会跑单元测试并打出 debug APK。

## 当前状态

| 项 | 值 |
| --- | --- |
| 工作流 | `.github/workflows/android.yml`（`Android CI`） |
| 最近一次运行 | [#4](https://github.com/viceren/TPlayer/actions/runs/49752785507) — **success** |
| 触发方式 | push 至 `main`（commit `0c5b4c1394`） |
| 耗时 | 约 4 分 43 秒 |
| APK 制品 | [`subplayer-replica-debug`](https://github.com/viceren/TPlayer/actions/runs/49752785507#artifacts)（23.61 MB 压缩，解包后 80,630,635 字节） |
| SHA-256 | `be90e8ec9f472923443f136bf655b6874cf593fa086892a92be34be006c95caa` |
| 本地留存副本 | `ci-build/app-debug.apk`（与本仓库 `*.apk` 一同被 `.gitignore` 排除，不入库） |

校验方式（与 CI 的 `sha256sum` 对比）：

```powershell
Get-FileHash "ci-build\app-debug.apk" -Algorithm SHA256
# 应输出 be90e8ec9f472923443f136bf655b6874cf593fa086892a92be34be006c95caa
```

## CI 流程做了什么

1. `actions/checkout` + `setup-java@v4`（temurin 17）
2. 安装/接受 Android SDK 许可——注意这里是 `yes | sdkmanager --licenses` 的非交互写法；
   `android-actions/setup-android@v3` 会卡在交互式许可提示上，所以没有用它
3. `./gradlew --no-daemon testDebugUnitTest`（41 个 Kotlin 单元测试）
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
$run = 49752785507
$art = Invoke-RestMethod -Uri "https://api.github.com/repos/viceren/TPlayer/actions/runs/$run/artifacts" -Headers $h
Invoke-WebRequest -Uri "https://api.github.com/repos/viceren/TPlayer/actions/artifacts/$($art.artifacts[0].id)/zip" -Headers $h -OutFile "$env:TEMP\apk.zip"
Expand-Archive -LiteralPath "$env:TEMP\apk.zip" -DestinationPath "$env:TEMP\apk" -Force
```

## 关于推送的约定

仓库地址 https://github.com/viceren/TPlayer 已配置为 `origin`。**后续只有你明确要求时才推送**：
日常改动只提交到本地（`git commit`），确需推送时我会先把要推的内容列清楚再执行。

## 已知的 CI 调整记录

- 第一次运行失败：`android-actions/setup-android@v3` 在 `sdkmanager --licenses` 的交互提示上挂住 → 改为管道喂 `yes`
- 第二次失败：`LocalStreamProxyTest` 的端口关闭探测在 Linux 上不稳定 → 改为断言 OS 无关的可观测状态
  （`isRunning()` / `bindAddress()` / `getStreamUrl()`），并新增 `bindAddress()` 访问器
- 期间还修掉一个本地断言错误：`ServerSocket.getLocalPort()` 在 `close()` 后并不保证返回 `-1`
