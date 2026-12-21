# SPEC v0.3 — 写路径：派活 / 任务动作 / 审批决定

> 状态：已实现（App + 适配层）· 2026-12-21 · 契约 v1（`POST /dispatch`、`POST /tasks/{id}/actions`、`POST /approvals/{id}/decision`）
> 事件通道按 A19/ADR 0004 走游标 `GET /events`，本版不含 WebSocket。
> 门禁：G6（幂等 + 二次确认可复现）；铁律见 `docs/constitution.md` §三

## 1. 目标

在只读投影之上打通三条受控写路径，每条都必须：**二次确认 → 幂等键 → 服务端回执可见**；宿主不支持时按钮置灰并说明原因，**绝不本地假装成功、不本地代执行**。

## 2. 功能需求（FR）

| 编号 | 需求 |
| --- | --- |
| FR-1 | 派活：任务 Tab 提供 FAB「派活」，弹出表单（目标描述必填，≤2000 字）。提交前弹出确认对话框，显示目标全文与「将提交给宿主」提示。 |
| FR-2 | 派活请求带 `Idempotency-Key`（客户端生成，一次提交一个键；重试沿用同一个键，重新打开表单才换新键）。成功后显示回执：`taskId` / `operationId`，并刷新任务列表。 |
| FR-3 | 任务动作（暂停 / 继续 / 停止）：任务详情页底部按钮；点击后先二次确认（**停止**明确提示不可逆）；请求带 `expectedVersion`（取详情里最近一次版本，缺失则为 0）与新的 `Idempotency-Key`。 |
| FR-4 | 任务动作成功后展示 `status` 与 `taskVersion`，并重新拉取任务详情。`VERSION_CONFLICT` 时清空本地版本、提示「任务已变化，请刷新后重试」。 |
| FR-5 | 审批：收件箱「待审批」分类 + 独立审批区；列表不可用时（`unavailable`）只显示原因码，不画假队列。审批详情支持「同意 / 拒绝」，拒绝必须填理由；请求带 `expectedVersion` 与幂等键，二次确认后提交。 |
| FR-6 | 能力门禁：`/meta` 中 `dispatch` / `tasks` / `approvals` 非 ready 时，对应按钮置灰并显示原因码；不发送请求。 |
| FR-7 | 所有写操作结果显示在页面内（成功回执 / 失败原因 + 错误码 + 是否可重试），不使用 Toast 假成功。 |
| FR-8 | 幂等键格式：`app-<类型>-<时间戳36进>-<随机8位>`；同一操作重试必须复用；不同操作必须不同。 |

## 3. 非功能需求（NFR）

- 不记录 token 或幂等键到日志；幂等键只存在内存。
- 写请求统一超时与错误映射（复用 v0.1）。
- 任何写失败都不得改动本地缓存状态（不做乐观更新）。
- 只发契约已定义的三个写端点，不新增端点、不改契约。

## 4. 验收项（AC）

| 编号 | Given / When / Then | 证据 |
| --- | --- | --- |
| AC-1 | 派活未确认 → 不发请求；确认后带 `Idempotency-Key` 与 goal | `HostApiTest.dispatchSendsIdempotencyKeyAndParsesReceipt` |
| AC-2 | 派活 409 `IDEMPOTENCY_KEY_REUSED` → 可见错误 + 原因码 | `HostApiTest.dispatchIdempotencyConflictIsMapped` |
| AC-3 | 任务动作带 `expectedVersion` 与幂等键；成功显示 taskVersion | `HostApiTest.taskActionSendsExpectedVersionAndIdempotencyKey` |
| AC-4 | 任务动作 `VERSION_CONFLICT` → 提示刷新 | `HostApiTest.taskActionVersionConflictIsMapped` |
| AC-5 | 审批拒绝必须填理由；请求带 reason/expectedVersion/幂等键 | `HostApiTest.approvalDecisionCarriesReasonExpectedVersionAndKey` |
| AC-6 | 能力不可用 → 按钮置灰显示原因，不发请求 | 代码审查 + 单测（能力门禁逻辑） |
| AC-7 | 编译、单测、APK 通过 | 本地构建 / CI |

## 5. 范围外

- DAG 编辑、vibecoding 步骤派活与确认门、模型选择、审批提供方实现。
- 批量操作、撤销、离线排队。
