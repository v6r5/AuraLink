# SPEC 适配层 v0.3 — 写路径（派活 / 任务动作）

> 状态：已实现 · 2026-12-21 · 契约 v1 · 单测 24/24

## 1. 目标

让 App 的写路径能在真实 DSH 宿主上端到端跑通：**派活 = 建一个会话并把目标作为首条提示词投进去**；**停止 = 取消该会话当前回合**。所有写端点强制幂等键，能力不可用时如实降级。

## 2. 端点实现

| 端点 | 实现 | 依赖 |
| --- | --- | --- |
| `POST /dispatch` | 校验 `Idempotency-Key` → 校验字段（`goal` 必填 ≤2000，可带 `cwd`/`agentPreset`/`title`）→ `sessionController.create()` → `sessionController.prompt(mode='queue')` → 201 `{taskId}` | `sessionController` |
| `POST /tasks/{id}/actions` | 校验幂等键与 `expectedVersion` → 动作必须是 `pause/resume/stop` → 存在性校验 → 版本校验（`state.cursor`）→ `stop` 调 `sessionController.cancel()` | `sessionController` + `sessionQuery` |
| `GET /meta` | `dispatch` ready+writable、`tasks` writable 由依赖动态决定 | — |

## 3. 幂等语义（对齐契约 writeSemantics）

- 缺键 → 400 `VALIDATION_FAILED` `details.reason=IDEMPOTENCY_KEY_REQUIRED`
- 同键 + 同端点 + 同体（24h 内）→ 返回首次响应，附 `Idempotency-Replayed: true`
- 同键 + 异体/异端点 → 409 `CONFLICT` `details.reason=IDEMPOTENCY_KEY_REUSED`
- 指纹 = 规范化 JSON 的 sha256（字段键序无关）
- 回执仅存进程内；适配层重启会丢回执，24h 窗口随之失效（可接受，宿主侧无持久回执表）

## 4. 版本与降级

- `taskVersion` 取 `sessionController.state({sessionId}).cursor`（DSH 事件序号，单调递增）。
- `expectedVersion=0` 视为「无版本期望」，跳过冲突校验（App 当前从详情拿不到版本）。
- `expectedVersion` 非 0 且与 `cursor` 不等 → 409 `CONFLICT` `details.reason=VERSION_CONFLICT` + `details.currentVersion`。
- `pause` / `resume` → 503 `CAPABILITY_UNAVAILABLE` `details.reason=UNSUPPORTED`（DSH 无暂停能力）。
- 建会话成功但 `prompt` 抛错 → 502 `UPSTREAM_UNAVAILABLE`，`details.taskId` 回填，**不写幂等回执**。

## 5. 明确不做

- 不做 DAG 编辑、vibecoding 步骤派活、审批决定（宿主无审批数据源）。
- 不做跨进程幂等表、不做写队列、不做离线重放。
- 不修改 DSH 内核，只调用其既有服务。

## 6. 证据

- `adapters/auralink-host-adapter/test/adapter.test.mjs`：24 条断言覆盖鉴权、幂等、字段校验、版本冲突、降级。
- 契约测试 `contract-v1/tests/contract.test.mjs`：21/21（未因本次实现改动契约）。
