# ADR-0003 v0.1 连接信息存储

- 状态：已采纳（临时，v0.2 复核）
- 日期：2026-12-21

## 决定

主机地址、设备 token、hostId、hostName 存 `SharedPreferences(MODE_PRIVATE)`；token 不写日志、不进仓库。明文 http 只允许本机回环地址。

## 为什么不是 Keystore（现在）

v0.1 目标是尽快验证「能装能连」；私有 prefs 已满足「token 不离开应用私有目录」的底线。Keystore 加密与 token 刷新列入 v0.2（DECISIONS A8 / O3）。

## 后果

- 备份/迁移需注意 prefs 里的 token；`allowBackup=false` 已关闭系统备份。
- token 轮换、配对码流程、Keystore 加密需在 v0.2 一起设计。
