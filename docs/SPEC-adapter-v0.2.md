# SPEC v0.2 — 适配层：/tasks 与 /tasks/{id}（真实数据映射）

> 状态：已实现，单测通过（16/16）；未安装进 profile · 2026-12-21
> 位置：`adapters/auralink-host-adapter/` · DSH 0.3.0-rc.2 实际服务（`cordis_inspect` 核实）

## 1. 目标

把 DSH 的**会话**映射为契约里的**任务**，让 App 的「任务」页显示真实数据；`/inbox` 仍诚实不可用，其余写端点不变。

## 2. 数据来源与映射

服务：`ctx.sessionQuery`（`inject: ['webServer', 'sessionQuery']`）。

| 契约字段 | 来源 | 规则 |
| --- | --- | --- |
| TaskSummary.id | `SessionRecord.header.id` | 原样 |
| TaskSummary.title | `readTitleSnapshots(ids)` 的 `title.title` | 缺失时回退 `cwd` 的 basename，再回退 id |
| TaskSummary.status | `SessionRecord.live` | `live`（有活动实例）/ `persisted`（仅持久化） |
| TaskSummary.projectId | `header.cwd` | 可选；无则不输出 |
| TaskSummary.updatedAt | `title.updatedAt ?? header.createdAt` | ISO-8601 UTC |
| TaskSummary.version | 不输出 | 契约未定义，App 容错 |
| TaskDetail.overview | 同上 | availability ready |
| TaskDetail.messages | `readSurface(id).events` 中 `user/message`、`assistant/message` | 取 content 里的 text block 拼接，最多最近 50 条；item 为 `{id, title, subtitle}`；读取失败 → unavailable `UPSTREAM_ERROR` |
| TaskDetail.subtasks / outputs | 暂无映射 | availability `unavailable` + `UNSUPPORTED`，items=null |

## 3. 功能需求（FR）

| 编号 | 需求 |
| --- | --- |
| FR-1 | `/meta`：仅当 `sessionQuery` 可用时 `capabilities.tasks.status=ready`、`writable=false`；`inbox` 等保持 `unavailable/UNSUPPORTED`。 |
| FR-2 | `GET /tasks?limit&cursor&status&projectId`：`limit` 1–100（默认 50）；`cursor` 为不透明游标（当前实现 `offset:<n>`），非法 → 400 `VALIDATION_FAILED` + `INVALID_CURSOR`；`status` 只接受 `live`/`persisted`；`projectId` 精确匹配 cwd；`agentId` 暂不支持 → 400。 |
| FR-3 | 返回 `{items, nextCursor}`；`nextCursor` 仅在还有下一页时为非空。 |
| FR-4 | `GET /tasks/{id}`：id 取 URL 解码后的会话 id；未知 → 404 `NOT_FOUND`；成功外壳 `availability=partial`（原因含 `UNSUPPORTED`，因为 subtasks/outputs 未映射）。 |
| FR-5 | 写端点（`POST /tasks/{id}/actions` 等）维持原行为：read token → 403，write token → 503 `UNSUPPORTED`。 |
| FR-6 | token 不回显、不写日志；不修改任何会话数据。 |

## 4. 验收项（AC）

| 编号 | 场景 | 证据 |
| --- | --- | --- |
| AC-1 | 有 sessionQuery 时 `/meta` 的 tasks=ready、inbox=unavailable | `test/adapter.test.mjs` |
| AC-2 | 会话 → TaskSummary 映射、limit 分页、offset 游标、status 过滤 | 同上 |
| AC-3 | 非法游标/limit/agentId → 400 | 同上 |
| AC-4 | 详情 overview + messages 真实文本；subtasks/outputs `UNSUPPORTED` 且 items=null | 同上 |
| AC-5 | 未知 id → 404；`/inbox` 仍 503 | 同上 |
| AC-6 | 插件 `apply` 注入 sessionQuery 后 `/tasks` 可用 | 同上 |

## 5. 范围外 / 限制

- `/inbox` 未实现（无可靠审批/门禁数据源）；`/tasks/{id}/actions` 等写路径未实现；subtasks、outputs 未映射。
- `status` 是会话活跃度而非业务任务状态；契约未定义 TaskSummary 字段语义，此映射在 SPEC-v0.2 §4 记为契约缺口。
- 未在真实 DSH profile 安装验证（安装需用户同意并先备份 profile）。
