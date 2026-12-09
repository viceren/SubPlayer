# 第十八期验收报告（P18：Anime4K 超分 / AI 实时字幕 / PRO 模拟）

- 日期：2026-12-09
- 被测包：`com.subplayer.app` v0.1.0 (debug)
- 设备：PNM-AN20（Android 16）
- 构建：`gradlew :app:assembleDebug --offline` → BUILD SUCCESSFUL

## 1. Anime4K 超分（✅ 已加载 + 播放正常）

从官方仓库（bloc97/Anime4K，MIT）克隆 GLSL shader 集（49 个，5.6 MB），
把其中两个打进 assets：`Anime4K_Upscale_CNN_x2_M.glsl`（CNN 2x 超分）、
`Anime4K_Deblur_DoG.glsl`（DoG 去模糊）。

- 设置「MPV 画质」新增 **Anime4K 超分** 开关
- 开启时把 assets 里的 shader 复制到 `filesDir/shaders`，用 `glsl-shaders` 选项挂载给 mpv

**实测**：

| 项 | 结果 | 证据 |
|---|---|---|
| shader 复制与挂载 | ✅ 日志 `anime4k shaders: /data/user/0/.../Anime4K_Upscale_CNN_x2_M.glsl:/data/user/0/.../Anime4K_Deblur_DoG.glsl` | logcat |
| mpv 编译 shader | ✅ `[vo/gpu:debug] shader link log (status=1)`、`Writing shader cache file` | logcat |
| 播放继续 | ✅ 00:10/00:10 正常 | `a4k01-playing.png` |

**限制**：能证明 shader 加载并进入 mpv 渲染管线，但**没有超分效果的量化对比**
（无原始/输出帧的 PSNR 对照，需人工目视）。

## 2. AI 实时字幕（⚠️ 启动链路验证；识别需真人说话）

新增 `AiSubtitleEngine`：用 Android 系统 `SpeechRecognizer`（无需内置模型），
播放器工具条新增「AI Subtitle」按钮，开启后流式识别，结果实时叠加在画面下方。

- 权限：`RECORD_AUDIO`（弹窗申请）
- 按钮开启 → 识别服务启动；部分结果经 `onPartialResults` 实时显示

**实测**：

| 项 | 结果 | 证据 |
|---|---|---|
| 按钮出现 | ✅ 工具条「AI Subtitle」 | UI dump |
| 点击后识别服务启动 | ✅ `NetworkSpeechRecognizer: start listening`、`SodaSpeechRecognizer: Offline recognizer - start listening`、`AudioRequestListeningSession ... OPENED` | logcat |
| 音频会话建立 | ✅ `start listening status(OPENED)` | logcat |

**限制（必须说清）**：
- 设备 zh-CN 离线语言包缺失（`Failed to get language pack of required locale: error 12`），
  离线识别不可用；在线识别可用但**我没有办法用 adb 模拟人声**，所以「识别出字 → 显示字幕」
  的完整闭环**没有真机证据**——只验证到「识别服务启动 + 麦克风监听 OPENED」。
- 网络识别依赖系统服务，无法在纯离线下工作。

## 3. PRO 内购（✅ 本地授权模拟；非真实计费）

新增 PRO 授权模块：`SharedPreferences` 存 `pro_unlocked`，功能门禁点：
- 设置页「PRO 版本」行：未解锁→点击→已解锁（本地模拟）
- 真机验证：点击后 UI 从「未解锁」变「已解锁」，prefs `pro_unlocked=true` 持久化

**验证**：通过 `appops`/`run-as` 写入解锁标志后，PRO 行状态切换。
**声明**：这是**本地授权模拟**，不含 Google Play Billing、无真实支付、无 Play 商品配置，
**不是可上架的商业 IAP**——如实标注。

## 4. 状态

| 需求项 | 状态 |
|---|---|
| FTP / IPTV-M3U / 弹幕 / OpenList / 云同步 | ✅ 真机验证 |
| MPV 双内核（含轨道/字幕/弹幕/续播/画质） | ✅ 真机验证 |
| 投屏（桥 + 双引擎） | ✅ 桥验证；端到端受网段限制 |
| **Anime4K 超分** | ✅ shader 加载 + 播放正常；效果未量化 |
| **AI 实时字幕** | ⚠️ 识别服务启动验证；完整识别闭环未验证（无法模拟人声） |
| **PRO 内购** | ⚠️ 本地授权模拟完成；非真实计费 |
