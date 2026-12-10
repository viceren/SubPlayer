# SubPlayer 剩余待实现项清单

- 生成时间：2026-12-10
- 对照基准：`D:\A - neo\NeoPlayer_APK_逆向技术分析报告.md` 的功能矩阵（§2.3）及各子系统章节
- 说明：清单基于**代码实际盘点**（搜索空 lambda / 缺失类），不是凭记忆

---

## A 类：有 UI 但功能是空的（`onClick = {}` 或 `{}`）

最优先，因为用户点得到但没反应，属"假按钮"。

| 位置 | 按钮 | 应有功能 |
|---|---|---|
| HomeScreen:68 | Private | 私密文件夹入口（需生物识别） |
| HomeScreen:69 | Search | 首页/文件搜索（**P34 只做了设置页搜索**） |
| HomeScreen:70,167 | Layout ×2 | 列表/网格布局切换 |
| HomeScreen:168 | Settings | 该页设置入口 |
| MusicScreen:102 | Sort | 音乐列表排序 |
| NetworkScreens:77 | Refresh | 网络目录刷新 |
| NetworkScreens:79 | Settings | 网络页设置 |
| PlayerScreen:473 | Playlist | 播放列表面板（**P36 队列逻辑已就绪，缺 UI**） |
| PlayerScreen:474 | Zoom | 画面缩放/裁剪模式 |
| PlayerScreen:475 | Decoder | 硬件/软件解码器切换 |
| PlayerScreen:476 | PiP | 画中画（`enterPictureInPictureMode`） |
| PlayerScreen:488 | Loop | 循环模式切换（**P36 `RepeatMode` 已就绪，缺 UI**） |
| PlayerScreen:489 | Audio mode | 仅音频/背景播放 |
| PlayerScreen:490 | Screenshot | 截取当前帧 |
| SecondaryScreens:288 | 壁纸主题 | 壁纸/主题选择 |
| SecondaryScreens:291 | 关于 | 关于页（版本、开源许可） |
| SecondaryScreens:390 | 切换语言 | 应用内语言切换 |
| SecondaryScreens:534 | 手势 | 滑动寻道/音量亮度 |

---

## B 类：完全没有代码的功能

### 播放
- **悬浮窗播放**（FloatingPlayerService，WindowManager + 内部 ExoPlayer）
- **更多 scheme**：rtmp / rtsp / mms / tcp / udp（现在只有 http/file/content/smb-webdav 桥）

### 画质（报告 §8）
- **Anime4K 全套 23 个 shader**（现在只有 `Upscale_CNN_x2_M` + `Deblur_DoG` 两个）
- **HDR Toys 4 档色调映射**（现只有 `target-colorspace-hint` 开关）
- **FRC 运动插帧**（现只有 mpv `interpolation` 选项，报告是独立 native 渲染线程）
- **VR360 视角控制**
- **色彩/锐度/暗部调节滑条**（brightness/saturation/contrast/gamma/hue/sharpen）
- **MediaInfo 技术信息页**（需 libmediainfo.so）
- **硬件解码决策链**（mediacodec_embed 直出 / gpu-next / Vulkan）

### 音乐（报告 §12）
- **歌单 / 收藏 / 播放历史**（数据表 + UI）
- **16 种桌面小部件**（AppWidget + RemoteViews）
- **锁屏 / 桌面歌词**
- **模糊背景**（report 用 libblur.so，可用 Compose blur 替代）
- **ReplayGain 音量归一化**
- **在线歌词源**（酷狗/QQ/lastfm）

### 下载（报告 §13）
- **真实 HTTP 下载执行**（Range 续传 + `.part` + 进度回调）
- **HLS 实际下载**（分片 + 密钥拉取）
- **边下边播 Socket 监听本体**（P37 只做了纯逻辑）
- **下载管理 UI + 前台通知 + 暂停/恢复**

### 投屏（报告 §2.3）
- **DLNA 接收端**（让手机当 MediaRenderer，被别人投）
- **Google Cast**（需 GMS + play-services-cast）

### 系统
- **mpv 配置编辑器**（mpv.conf / input.conf）
- **Lua 脚本管理**
- **崩溃兜底页**（CrashActivity + 独立进程）
- **OpenList 内置 Go 服务**（报告是内嵌 libgojni.so 158MB；SubPlayer 是外部连接模式）

---

## C 类：技术可行但有阻塞

| 项 | 阻塞原因 | 处理建议 |
|---|---|---|
| 弹弹play 在线弹幕 | 报告里的 `appId/appSecret` 是**逆向出的第三方凭据**，使用属盗用 | 需申请自己的弹弹play 开发者账号 |
| 字幕在线搜索（OpenSubtitles/Subdl/Wyzie/迅雷） | 同上，且报告里 Key 是硬编码的他人密钥 | 需自建 key 或让用户自带 |
| AI 离线字幕（sherpa-onnx + SenseVoice） | 需引入 onnxruntime native（21.7MB）+ 模型 99–640MB 运行时下载 | 体积大，需产品决策 |
| 10 引擎字幕翻译 | 多数需用户自带 API key | 可先做 MLKit 离线翻译（需 GMS） |
| PRO 真实计费 | 需 Play Console 商品 + 发布签名 | 需你的开发者账号 |
| 画质效果量化 | 截屏受显示链路干扰（P19 已实验确认） | 需 MPV framebuffer dump 接口 |

---

## D 类：依赖真机/外部环境验证

| 项 | 需要什么 |
|---|---|
| **弹幕显示修复验证**（本地提交 `8425f58`） | 推送后 CI 出包（当前唯一已知"功能不工作"缺陷） |
| DLNA 投屏真实电视 | 同网段 DLNA 设备 |
| AI 实时字幕识别闭环 | 真人说话 |
| 画质选项实际效果 | 参考片源 + 专业测量 |

---

## 建议的下一步优先级

1. **A 类播放器按钮**（Playlist/Loop/PiP/Screenshot/Zoom/Decoder）——队列和循环逻辑已就绪，接 UI 成本低、用户感知强
2. **A 类首页搜索 + 布局切换**——P34 已有搜索函数可复用
3. **下载执行层**——P30/P37 逻辑已就绪，接 OkHttp 即可
4. **Anime4K 补齐 23 shader**——用官方 MIT 仓库，合规
5. **MediaInfo / 悬浮窗 / 小部件**——工程量大，按需再做
