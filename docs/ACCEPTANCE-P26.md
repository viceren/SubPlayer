# 第二十六期验收报告（P26：PRO 授权门禁完善）

- 日期：2026-12-10
- 状态：代码完成 + 编译通过；真机验证受设备锁屏阻塞（待设备稳定）

## 1. 改动

`SettingsSwitchRow` 增加 `enabled` 参数（默认 true），MPV 画质 4 个开关（MEMC/HDR/Anime4K/去色带）接入 `settings.proUnlocked` 门禁：

- **未解锁**：开关禁用（灰色），组标题显示「PRO 功能，未解锁」
- **已解锁**：开关可用，组标题显示「PRO 已解锁」

此前只有标题文案区分，开关仍可操作——这是门禁漏洞，本轮修复。

## 2. 验证

- 编译：BUILD SUCCESSFUL
- 单测 28 个：通过
- 真机：**验证通过（2026-12-10）**
  - 未解锁（pro_unlocked=false）：点击 MEMC 开关 → mpv_interp 保持 false（禁用生效）
  - 已解锁（pro_unlocked=true）：点击 MEMC 开关 → mpv_interp 变为 true（可用）
  - 注：此前一次误判门禁失效，实为点击坐标错误（点到了屏幕底部非开关区）

## 3. 下一步

设备稳定后：注入 pro_unlocked=false → 确认 MPV 画质开关灰色禁用 → 解锁 → 开关可用。真机验证步骤见 DEVICE-RESUME-CHECKLIST。
