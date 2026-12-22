# 增量提案：通知设置端点（NOTI-003 / SET-007）

> 状态：**待批（未实现，未改契约）**。契约 v1.1 有 `notifications` 能力键与 `GET /notifications`，但**无** `/notification-settings`。实现 NOTI-003 需新增端点，属契约 minor，需用户签核后走版本流程。

## 背景

规格 NOTI-003 通知设置页 / SET-007：分类开关、声音、振动、锁屏、免打扰时段。属写操作，故先提案后实现。

## 建议新增（纯增量，不改既有语义）
- `GET /notification-settings` → `data{categories:[{key,label,enabled}], dnd:{enabled,startMinute,endMinute}, sound:bool, vibration:bool, lockscreen:bool, version:int}`，能力键 `notification-settings`（读）。
- `PUT /notification-settings`：body 同结构（不含 version）；需 `Idempotency-Key` + `expectedVersion`；成功 `data{version}`；`VERSION_CONFLICT`→409；`VALIDATION_FAILED`→400；缺 provider→503 `CAPABILITY_UNAVAILABLE`+`NO_PROVIDER`。

## App 侧（获批后 adapter-first 全链）
- 适配层：provider 注入 `notificationSettingsProvider`（get/put）；route `/notification-settings`（GET/PUT，幂等，版本冲突 409）。
- HostApi：`NotificationSettings` DTO + `fetchNotificationSettings` + `saveNotificationSettings`。
- VM：`notifSettingsView` + `loadNotificationSettings`/`saveNotificationSettings`（门禁 `notifications`，幂等键、expectedVersion、冲突提示）。
- UI：「我的·通知设置」卡：分类开关 + 免打扰时段 + 声音/振动/锁屏；能力/ provider 缺失置灰并注明原因；保存二次确认。

## 待批
- 是否批准新增 `GET/PUT /notification-settings` 与能力键 `notification-settings`？
- 免打扰时段粒度（分钟）与是否支持多时段？默认单时段。

## 影响 / 回退
- 只增端点与键，v1.x 兼容；未启用即 503，App 入口置灰（不假可用）。
- 契约 minor 流程：JSON + version 1.1→1.2 + 契约测试断言同步。
