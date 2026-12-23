# 增量提案：审批域支持 resource=feedback（APPR-FB）

> 状态：**待批（未实现，未改契约）**。契约 v1.2 已有 `GET /approvals`、`GET /approvals/{id}`、`POST /approvals/{id}/decision`，但无按业务资源过滤、也无 feedback 关联字段。

## 缺口
- 反馈单敏感附件/导出需走审批，但 App 侧拿不到「与该反馈单关联的审批」。
- 现端点只能全量列审批，无法按 `resource=feedback&resourceId=<ticketId>` 精确取。

## 建议增量（纯加法，不改既有语义）
1. `GET /approvals` 增可选查询参数 `resource`（如 `feedback`）与 `resourceId`；不传 = 现行为（全量）。
2. `Approval` 对象增可选字段 `resource`、`resourceId`（缺省不输出，保持旧响应兼容）。
3. `POST /approvals/{id}/decision` 不变。
4. 不新增端点、不新增能力键；`approvals` 语义不变。

## App 侧（获批后 adapter-first 全链）
- 适配层：`/approvals` 透传 query。
- HostApi：`Approval` DTO 增 `resource/resourceId` 可空；`fetchApprovals(resource?, resourceId?)`。
- VM：反馈详情拉本单审批，四态 + 能力门禁。
- UI：反馈详情 Dialog 增「审批状态」段（四态，缺失置灰注原因）。

## 待批问题
- 是否批准两个可选查询参数与两个可选响应字段（minor，加法）？
- `resource` 词表：只开 `feedback` 还是预留通用字符串？推荐预留通用字符串，文档注明当前仅 `feedback` 使用。

## 影响/回退
- 只增可选参数与可选字段，v1.x 兼容；不传即旧行为。
- 契约 minor：JSON + version 1.2→1.3 + 契约测试断言 + 副本同步。
