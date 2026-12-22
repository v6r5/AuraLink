# SPEC v0.7 — 事件流增量刷新（`GET /events` 游标）

> 状态：已实现 · 2026-12-22 · 复用契约既有端点 `GET /events`（A19 / ADR 0004，不引入 WebSocket）

## 1. 目标

任务页可见时用游标拉增量，替代反复全量拉 `/tasks`；游标断档时明确提示并全量重取，避免把「没有拿到事件」显示成「没有变化」。

## 2. 功能需求

| 编号 | 需求 |
| --- | --- |
| FR-1 | 连接成功、前台探活成功后各拉一次 `/events`；首次调用只建基线（游标就位，存量任务不算新事件） |
| FR-2 | 之后携带 `cursor` 拉增量，按事件 `id` 去重后并入「最近活动」，最多保留 100 条，最新在前 |
| FR-3 | `gap=true` → 顶部提示断档 + 全量重取任务 + 游标归零；全量成功后提示消失，下次拉取重建基线 |
| FR-4 | 拉取失败显示原因，**游标不回退**（避免已收事件重复拉取）；下次可见时重试 |
| FR-5 | 能力门禁：未连接、离线、`events` 能力非 `ready` 时不发请求，不伪造活动 |
| FR-6 | 不做后台轮询/推送，离开工作台即停止（ADR 0004） |
| FR-7 | 已知事件类型显示中文标签（新任务 / 任务变化 / 任务移除），未知类型原样显示 |

## 3. 适配层实现（`GET /events`）

| 项 | 语义 |
| --- | --- |
| 事件来源 | 会话列表快照差分：新增 → `task.created`，状态变化 → `task.updated`（附 `previousStatus`），消失 → `task.removed` |
| 首次调用 | 只建基线，返回 `events: []`、`gap: false` |
| 游标 | `ev:<seq>`；`nextCursor` 为本次最后一条的序号 |
| 分页 | `limit` 默认 50、上限 100（超过按 100 截断）；非正整数 → 400 `VALIDATION_FAILED` / `INVALID_LIMIT` |
| 非法游标 | 400 `VALIDATION_FAILED` / `INVALID_CURSOR` |
| 断档 | 游标落在已淘汰区间或超前于当前序号（适配层重启）→ `gap: true`，由客户端全量重取 |
| 缓冲 | 内存日志上限 500 条，超出淘汰最早事件 |
| 能力 | `sessionQuery` 可用时 `events` 与 `tasks` 同源置 `ready`，只读（`writable: false`） |
| 无会话查询 | 503 `CAPABILITY_UNAVAILABLE` / `UNSUPPORTED` |

### 3.1 附：审批提供方接线

- 宿主可注入 `approvalProvider`（`list` / `get` / `decide`）；`GET /approvals`、`GET /approvals/{id}`、`POST /approvals/{id}/decision` 走同一提供方。
- 未注入时不画假队列：能力 `approvals` 置 `unavailable`，原因码 `NO_PROVIDER`（此前为 `UNSUPPORTED`），三个端点均 503。
- 决定端点校验：write 作用域、`Idempotency-Key`、字段白名单（`decision` / `reason` / `expectedVersion`）、`approve|reject`、拒绝必填理由（≤1000 字）；版本不一致 → 409 `VERSION_CONFLICT`（带 `currentVersion`），已结束 → 409 `ACTION_NOT_ALLOWED`。

## 4. 客户端实现

- `HostApi.fetchEvents(cursor, limit)` → `EventPage(events, nextCursor, gap, availability)`；`HostEvent` 只取 `id/type/at/payload.taskId/payload.status`。
- `EventFeed`：纯状态机（不持连接），`onPage` 合并 + 去重 + 截断，`onFailure` 只记错误，`afterFullRefresh` 清空重建；单测覆盖这些迁移。
- `AuraLinkViewModel.pullEvents()`：先判连接/离线/能力，再拉取；`gap` 时写审计 `events_gap` 并 `loadTasks()`；同一时刻只允许一个任务在跑。
- UI（任务 Tab）：断档横幅、最近活动卡片（取前 5 条，标签 · 任务号 · 状态 · 时间）、失败一行提示。

## 5. 验收

| 编号 | 断言 | 证据 |
| --- | --- | --- |
| AC-1 | 首调建基线、后续给增量、游标前进 | 适配层「GET /events：首调建基线…」 |
| AC-2 | 去重、最新在前、上限 100 | `EventFeedTest` 3 条 |
| AC-3 | `gap` 作废游标且保留已显示事件 | 适配层（游标超前/淘汰区）+ `EventFeedTest.gapVoidsCursorButKeepsVisibleEvents` |
| AC-4 | 失败不回退游标 | `EventFeedTest.failureKeepsCursorSoNothingIsRefetched` |
| AC-5 | 非法 `cursor` / `limit` → 400 带原因码 | 适配层「GET /events」用例 |
| AC-6 | 能力门禁（无 `sessionQuery` 时不声明 ready） | `/meta` 断言 + `pullEvents()` 门禁 |
| AC-7 | 构建、单测与产物 | JVM 36/36、契约 21/21、适配层 29/29；APK 0.7.0-debug |

## 6. 范围外

- SSE / WebSocket 推送（ADR 0004 明确不做）
- 后台轮询、通知推送
- 事件驱动任务详情局部更新（当前只刷新列表与「最近活动」）
- `vibecoding.workflow.events` 子能力、事件持久化（适配层仅内存 500 条）
- 真机端到端事件流验收（待宿主真实会话与 Shizuku 可用）
