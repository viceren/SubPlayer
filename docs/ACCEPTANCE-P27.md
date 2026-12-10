# 第二十七期验收报告（P27：GitHub Actions CI 交付链路全打通）

- 日期：2026-12-10
- 仓库：https://github.com/viceren/SubPlayer（`origin`，master → main）
- 约定：**不在本地构建**，统一 push → Actions 编译 → 下载 Artifacts

## 1. CI 踩坑修复过程（13 次运行收敛）

| # | 问题 | 修复 |
|---|---|---|
| 1-2 | 仓库是 SHA-256 对象格式，本地 git 无法 push | 用户重建为默认 SHA-1 空仓 |
| 3 | `android-actions/setup-android@v3` 已归档失效 | 改官方 cmdline-tools + sdkmanager 直装 |
| 4-8 | 单测失败 `Failed to find target with hash string 'android-37'` | ①真包名是 `platforms;android-37.0` ②软链触发 AGP "inconsistent location" ③runner AGP 解析不到 android-37.0 命名 |
| 9+ | 注解被 `{ } > $LOG` 重定向吞掉 | 安装逻辑脚本化、注解移到组外 |
| 13 | ✅ 最终方案 | `-Psubplayer.compileSdk=36`（android-36 传统命名，AGP 完全支持），本地默认仍 37 |

## 2. Run #13 结果：SUCCESS

- 单测 28 个、lint 0 errors、debug/release 全部通过
- Artifacts：`app-debug-apk` 50MB / `app-release-apk` 26.7MB（V2 签名）/ `lint-report`

## 3. 产物下载（走系统代理）

直连 Azure CDN（blob.core.windows.net）被限速 ~20KB/s；改用系统代理
`--proxy http://127.0.0.1:7897` 后 51MB/17s 完成。

产物已落地 `D:\A - SubPlayer\ci-artifacts\run-13\`。

## 4. 真机验证（PNM-AN20）

- **安装**：先 `adb uninstall`（CI 的 debug keystore 与本地不同，签名不匹配报
  `INSTALL_FAILED_UPDATE_INCOMPATIBLE`），再 `adb install` → Success
- **启动**：权限弹窗出现后正常进入首页
- **首页渲染**：`SubPlayer` 标题 / `Camera` 文件夹 / `21 Videos`（截图证据见
  `evidence/ci-home.xml`）

## 5. 交付链路（固定流程）

```
本地改代码 → git commit → git push origin master:main
→ Actions 自动编译 → 网页或代理下载 Artifacts → adb 安装 → 真机验证
```