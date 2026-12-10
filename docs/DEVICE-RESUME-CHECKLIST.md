# 设备恢复后的验证执行清单

- 日期：2026-12-09（2026-12-10 更新：设备恢复，两项已验证完成）
- 状态：PNM-AN20 断连中（USB + Wi-Fi adb 均不可达），此为设备恢复后的排队计划

## 1. 投屏手动直连端到端 ✅ 已完成（2026-12-10 验证）

P20 已完成注入机制：`CastSheet` 读 `Settings.Global` 的 `subplayer_test_dlna_url` 默认地址。
恢复后执行：
```
adb reverse tcp:18090 tcp:18090
adb shell settings put global subplayer_test_dlna_url http://127.0.0.1:18090/description.xml
# 播放视频 → Cast → 手动输入渲染器地址 → 预填地址 → 连接
# 预期：fromLocation() 解析出 Mock DLNA TV + SOAP SetAVTransportURI/Play 200
# 证据：渲染器日志（tools/dlna_renderer.py）出现 SOAP SetAVTransportURI/Play
```

## 2. 回归 ✅ 已完成（2026-12-10）

- AI 字幕：RECORD_AUDIO 弹窗 → 授予 → 识别服务启动 ✅ 验证（Soda/Network 引擎 OPENED）
- AI 引擎释放：退出播放器后无泄漏日志 ✅
- Media3 / MPV 双引擎播放 ✅ 均验证（进度推进）

## 3. 仍需外部条件的项（等待提供）

| 项 | 需要 |
|---|---|
| AI 字幕识别闭环 | 真人说话（adb 无法模拟声源） |
| 画质量化（HDR/MEMC/Anime4K） | 参考片源 + PSNR/SSIM 工具 |
| PRO 真实计费 | Play Console 商品 + 签名包 |
| DLNA 真机完整投屏 | 同网段真实电视/盒子 |
