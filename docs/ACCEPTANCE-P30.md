# 第三十期验收报告（P30：下载/边下边播纯逻辑层，对照 NeoPlayer 报告第 13 节）

- 日期：2026-12-10
- 参考：`D:\A - neo\NeoPlayer_APK_逆向技术分析报告.md`（仅能力参照，净室实现）
- 状态：本地完成 + 单测/lint 通过；未推送 GitHub（AGENTS.md 推送红线）

## 1. 实现（data/DownloadEngine.kt）

| 能力 | 对应报告 | 内容 |
|---|---|---|
| 分块 Range 规划 | DirectChunkEngine | `planRanges(size, chunks)`：按块数切连续区间，余数摊到前几块 |
| Range 恢复 | `Range: bytes=n-` | `parseContentRange()` 从 Content-Range 提取下一个字节位置 |
| m3u8 解析 | HlsM3u8Engine | `parseM3u8()`：EXT-X-KEY(AES-128)/EXTINF/MEDIA-SEQUENCE/ENDLIST → 片段列表 + 直播标志 |
| AES-128 IV | decryptAes128 | `defaultIv(seq)` 默认大端序号；`parseHexIv()` 解析 IV；`decrypt/encryptAes128` 加解密（JVM 回退 PKCS5） |
| 任务模型 | AppDownloadManager | `DownloadTask` / `DownloadStatus` |

## 2. 验证

- 单测 8 例（均分块/余数/上限、Content-Range、m3u8 key+segment+live/点播、默认 IV、hex IV、AES 往返），全过
- 累计 **44 个单测**通过
- lint：0 errors / 10 warnings

## 3. 未做（明确标注）

本期只实现**纯逻辑层**（可 JVM 单测），尚未接：
- 真实 HTTP 下载执行（OkHttp + Range + .part 续传 + 通知栏）
- 边下边播 LocalStreamProxy（Socket 服务）
- HLS 分片实际下载与密钥网络获取

这些需要网络 I/O 与前台服务，属于后续工程化分期。
