# 第十六期验收报告（P16：MPV 轨道切换 + 手动选字幕）

- 日期：2026-12-09
- 被测包：`com.subplayer.app` v0.1.0 (debug)
- 设备：PNM-AN20（Android 16）
- 构建：`gradlew :app:assembleDebug --offline` → BUILD SUCCESSFUL

## 1. 目标

P15 之后 MPV 页仍缺两项与 Media3 页对等的能力：**音轨/字幕轨切换面板**、**手动选字幕文件**。
本期补齐。

## 2. 实现

| 能力 | 做法 |
|---|---|
| 读轨道列表 | `MPVLib.getPropertyNode("track-list")` → `MPVNode.toJson()` → `org.json` 解析成 `MpvTrack(id/type/title/lang/selected/external)` |
| 切换轨道 | `setPropertyInt("aid"/"sid", id)`；`sid=-1` 关闭字幕 |
| 面板 UI | 底部分栏面板：字幕含「关闭字幕 / 各字幕轨 / 选择字幕文件…」，音轨列出各音轨；当前项打勾 |
| 手动选字幕 | SAF `OpenDocument` → 复制到 `cacheDir` → `MPVLib.command("sub-add", path, "select")`（mpv 不认 `content://`，必须先落地成文件） |

## 3. 测试素材

用 ffmpeg 现造了一个多轨 MKV 做验证（`testdata/tracks/multitrack.mkv`）：

```
0 video
1 audio eng
2 audio chi
3 subtitle eng
4 subtitle chi
```

推到 `/sdcard/DCIM/Camera/multitrack.mkv` 并触发媒体扫描（`content query` 可见 Row 15）。

## 4. 实测

| 项 | 结果 | 证据 |
|---|---|---|
| 引擎切到 MPV 播放 multitrack.mkv | ✅ 正常起播 | logcat |
| 字幕面板列出内嵌轨道 | ✅ 「关闭字幕 / eng / chi / 选择字幕文件…」 | `mt04-subpanel.xml` |
| 切到 chi 字幕 | ✅ 日志 `set sid=2` | logcat |
| 音轨面板列出音轨 | ✅ 「eng / chi」 | `mt05-audiopanel.xml` |
| 切到 chi 音轨 | ✅ 日志 `set aid=2` | logcat |
| 切换后继续播放 | ✅ 画面正常 | `mt06-playing.png` |

## 5. 未验证项（如实标注）

- **手动选字幕的端到端流程没跑通验证**：需要走系统文件选择器（SAF），
  在真机自动化里选文件不稳定（此前多次遇到 DocumentsUI 导航与输入法问题）。
  代码路径是「取流 → 写缓存 → `sub-add`」，与已验证的侧车字幕调用同一个命令，
  但**"选择器选中后是否真的挂载"没有截图/日志证据**。
- 面板不支持显示外挂字幕的语言标签（只有 `external` 标记），因为侧车字幕由 mpv 自动命名。

## 6. 现在两套内核的差距

| 能力 | Media3 页 | MPV 页 |
|---|---|---|
| 播放/暂停/进度/上下首 | ✅ | ✅ |
| 外挂字幕（同名自动） | ✅ | ✅ |
| 手动选字幕 | ✅ | ⚠️ 代码就绪、未验证 |
| 字幕/音轨切换面板 | ✅ | ✅ |
| 弹幕 | ✅ | ✅ |
| 断点续播 | ✅ | ✅ |
| 投屏 | ✅ | ❌ |
| 画质开关（MEMC/HDR/去色带） | ❌ | ✅ |

## 7. 状态

| 需求项 | 状态 |
|---|---|
| FTP / IPTV / 弹幕 / OpenList / 云同步 | ✅ |
| MPV 双内核（含轨道切换、字幕、续播、画质选项） | ✅ |
| DLNA 投屏 | ⚠️ 端到端受网段限制 |
| Anime4K 超分 | ❌ 缺 shader 资源 |
| AI 实时字幕 | ❌ 缺 ASR 模型 |
| PRO 内购 | ❌ 缺 Play 商品与支付资质 |
