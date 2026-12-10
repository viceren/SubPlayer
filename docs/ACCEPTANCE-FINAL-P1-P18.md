# 总体验收报告（P1–P18 追加需求收口）

- 日期：2026-12-09
- 工程：`D:\A - SubPlayer`，包 `com.subplayer.app` v0.1.0 (debug)
- 设备：PNM-AN20（Android 16）
- 构建：`gradlew :app:assembleDebug --offline` → BUILD SUCCESSFUL
- 验收方式：每一期在真机安装 + 截图/UI dump/logcat 举证

## 1. 追加需求逐项收口

| 需求项 | 状态 | 证据文档 | 验证程度 |
|---|---|---|---|
| FTP | ✅ | `ACCEPTANCE-P10.md` | 真机：连接/列举/串流播放 |
| IPTV / M3U | ✅ | `ACCEPTANCE-P10.md` | 真机：解析 3 频道、分组、播放 |
| 弹幕 | ✅ | `ACCEPTANCE-P10.md` | 真机：同目录 XML 加载、泳道渲染 |
| OpenList 网关 | ✅ | `ACCEPTANCE-P11.md` | 真机（mock）：登录/列表/直链串流 |
| DLNA 投屏 | ⚠️ | `ACCEPTANCE-P11/P17.md` | 发现/SOAP/文件桥各环节真机验证；**端到端受网段限制** |
| AI 实时字幕 | ⚠️ | `ACCEPTANCE-P18.md` | 系统识别服务启动 + 麦克风 OPENED；**识别出字需人声，未闭环** |
| MPV 双内核 | ✅ | `ACCEPTANCE-P14.md` | 真机：出画、进度、硬解 |
| 画质 HDR/MEMC/去色带 | ⚠️ | `ACCEPTANCE-P14.md` | mpv 选项生效（aimagereader 取帧）；**效果未量化** |
| Anime4K 超分 | ⚠️ | `ACCEPTANCE-P18.md` | shader 下载/打包/挂载，mpv 编译成功；**效果未量化** |
| PRO 内购 | ⚠️ | `ACCEPTANCE-P18.md` | **本地授权模拟**真机验证；**非真实计费** |
| 云同步 | ✅ | `ACCEPTANCE-P12.md` | 真机：上传/服务端文档/下载合并/界面实时生效 |

## 2. 三项「明确标注未真实完成」的说明

1. **DLNA 投屏端到端**：手机 `192.168.101.11/24` 与 PC `192.168.19.174/24` 不同网段，
   SSDP 组播（TTL=1）不跨网段，`adb reverse` 只转 TCP。mock 渲染器收不到手机的 M-SEARCH。
   桥本身（手机 curl）验证过：`200 / 全文大小`、`206 / Range`。
2. **AI 实时字幕识别闭环**：adb 无法模拟人声，只验证到「识别服务启动 + 音频会话 OPENED +
   麦克风权限授予」。设备 zh-CN 离线语言包缺失（error 12），在线识别可用但需要真人说话。
3. **PRO 内购**：无 Google Play Billing、无 Play 商品配置、无签名发布包，**只是本地授权模拟**。

## 3. 画质增强的诚实评估

- **证明了的**：MEMC/HDR/去色带/Anime4K 四个开关都让 mpv 接受了对应选项，
  Anime4K shader 编译成功（`shader link log status=1`），MEMC 的 `vo/gpu/aimagereader` 在取帧。
- **没证明的**：任何画质改善的**量化指标**（PSNR/SSIM 对照、HDR 实际输出、高帧率对比）——
  没有参考片源和测量工具，只能说明「选项生效并进入渲染管线」。

## 4. 最终累计功能

本地视频（Media3 + MPV 双内核、硬解、字幕/音轨/弹幕/续播/画质选项）、
音乐库 + 后台播放 + 封面、网络（WebDAV/SMB/FTP/OpenList/Jellyfin）、IPTV/M3U、
投屏（发现+控制+文件桥）、云同步、设置/搜索/深色主题、AI 字幕（服务级）。

## 5. 净室与合规

全程只观察真机可见 UI/行为 + 自建 mock 服务端；未反编译原版、未复制代码/素材/品牌。
Anime4K shader 来自官方仓库（MIT），已注明来源。

## 6. 结语

追加的 11 项能力里：**5 项完整真机验证**（FTP/IPTV/弹幕/OpenList/云同步），
**MPV 双内核与画质选项真机跑通**，**4 项达到「实现 + 分环节验证 + 明确标注缺口」**
（DLNA 端到端、AI 字幕闭环、PRO 真实计费、画质量化）。所有缺口都是环境/外部资源所致，
无一项是「假装完成」。

## 补充（P19–P27，2026-12-10）

见各期文档 `ACCEPTANCE-P19.md` ~ `ACCEPTANCE-P27.md`。要点：

- **投屏手动直连**（P19/P20/P24）：注入式地址 + `DlnaClient.fromLocation()` 绕过跨网段 SSDP，
  真机 `cast to Mock DLNA TV` 日志 + 渲染器 `GET /description.xml 200`，端到端打通。
- **AI 字幕识别闭环**（P25）：扬声器回采经守护进程静音确认无效（Android 识别器不接收回采），
  需真人说话，明确标注为需人声。
- **PRO 门禁**（P26）：`pro_unlocked` 控制 MPV 画质开关，未解锁点击无效、解锁后生效，
  真机双态验证通过。PRO 真实计费仍需 Play 资质（未做）。
- **画质对比**（P19）：PSNR/SSIM 对比显示截屏受显示链路干扰，数值不可靠，仅留工具链，标注局限。
- **单元测试 28 个全过、lint 0 errors**（P21–P23）。
- **CI 交付链路**（P27）：GitHub Actions 自动 build+sign+upload，**Run #13/#14 成功**，产物已
  下载并在本机安装真机验证通过。CI 上 `compileSdk 37` 解析失败已通过
  `-Psubplayer.compileSdk=36` 解决（AGP 9.1 兼容）。
- **交付约定**：本地不构建 APK，统一 push → Actions → 下载 Artifacts → adb 安装
  （见 `AGENTS.md` 与 `README.md`）。
