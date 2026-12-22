# SPEC · PR Agent 后端 M2 — 稳定性与评审编排

> 2026-12-22 · 状态：已实现 · 依据 `docs/ROADMAP-overall.md`（Backend M2）、`docs/adr/0006-pr-agent-backend.md`
> 范围：任务队列/优先级/背压/恢复、指纹去重、GitHub 熔断与限流、告警引擎、业务指标埋点、PR 提案编排与评审事件闭环、agent-memory 最小读写。不含真实 LLM 生成器、快照/回滚（M3）、RBAC（v1.0）。

## 1. 功能需求

| 编号 | 需求 |
| --- | --- |
| FR-1 | **持久化任务队列**（`src/queue.mjs`）：`queue.json` 原子写；优先级 `user_request(100) > review(50) > agent_auto(10)`，同级按 seq FIFO；pending 数达 `maxPending`（默认 100）抛 `QUEUE_FULL`；加载时把遗留 `running` 重置为 `pending`（重启恢复不卡死）；`claim/complete/fail/release`；可重试失败（`retryable && attempts < maxAttempts`）回 `pending`；`release(delayMs)` 放回 pending 且延迟可领取 |
| FR-2 | **需求/告警指纹去重**：`computeFingerprint(scope, payload)` 规范化 JSON 的 sha256；active（pending/running）直接复用，完成/失败在 `dedupeWindowMs`（默认 24h）内复用（`DUPLICATE_ACTIVE` / `DUPLICATE_RECENT`），过期后可重新入队 |
| FR-3 | **熔断器**（`src/breaker.mjs`）：closed→open→half-open；连续失败达阈值（默认 3）打开并冷却（默认 30s），期间抛 `CIRCUIT_OPEN`；冷却后放行单个半开探测，成功关闭、失败重开；半开期间并发拒绝 |
| FR-4 | **速率限制**（`src/ratelimit.mjs`）：滑动窗口 `consume(key, cost)` 返回 `{allowed, remaining, retryAfterMs}`；GitHub 客户端默认 60 次/分钟，超限抛 `RATE_LIMITED`；提案生成受 `proposal-generate` 限制，超限释放队列并延迟重试 |
| FR-5 | **告警引擎**（`src/alerts.mjs`）：连续 PR 创建失败（成功清零）、Webhook 错误窗口计数、巡检/生成错误窗口计数、GitHub token 将过期/已过期；同类告警冷却期内不重复；通道由 `sink` 注入（可接 App 通知/Webhook），失败不影响主流程 |
| FR-6 | **业务指标埋点**：任务 `tasks_total/tasks_success_total/tasks_failed_total`、`pr_created_total`、`pr_review_request_changes_total`、`ci_failed_total`、`memory_reads_total/memory_writes_total` 在对应流程递增；`/metrics` 可见 |
| FR-7 | **PR 提案编排**（`src/pipeline.mjs`）：`enqueueProposal`（优先级 + 指纹去重 + 背压结果）；`processNext`：领取 → 可注入 `proposalGenerator.generate()` → 提案形状校验 → `rules.evaluateProposal` 边界校验 → GitHub 建 PR → 审计/指标/告警/队列完成；GitHub 熔断/限流时 `release` 回队列延迟重试（不创建 PR、不记业务失败）；不可重试失败写审计/告警；可重试上游错误回 pending |
| FR-8 | **评审/CI 事件闭环**：`handleReviewEvent` 处理 `pull_request_review`（changes_requested：指标+审计+入 `review` 跟进队列，同 reviewId 重复投递不重复计数/审计；approved：审计）、`pull_request closed`（merged/closed 审计）、`workflow_run failure`（`ci_failed_total`+审计）；其他事件返回 `handled:false` |
| FR-9 | **agent-memory 最小读写**（`src/memory.mjs`）：JSONL 追加/读取，损坏行跳过并告警，读写计数埋点；M3 再扩展快照/恢复/回滚 |
| FR-10 | **服务器接线**（`src/server.mjs`）：创建 queue/alerts/memoryStore/pipeline；`/github/webhook` 合法事件调用 `handleReviewEvent` 并返回 `handled`；Webhook 错误（坏签名/非法 JSON/校验失败/超大）记 `webhook_error` 告警；GitHub token 签发回调 `github_token` 告警；对外暴露 `queue/alerts/memoryStore/pipeline` 供后续 worker/调度 |

## 2. 新增模块

```
backend/src/queue.mjs      # 持久化队列 + 优先级/背压/恢复/指纹去重
backend/src/breaker.mjs    # 熔断器
backend/src/ratelimit.mjs  # 滑动窗口限流
backend/src/alerts.mjs     # 告警引擎
backend/src/memory.mjs     # agent-memory 最小读写 + 指标
backend/src/pipeline.mjs   # 提案编排 + 评审/CI 事件闭环
backend/src/github.mjs     # 扩展：熔断/限流/request/createPullRequest/onTokenIssued
backend/src/server.mjs     # 接线：queue/alerts/memory/pipeline + webhook 处理 + 告警
```

## 3. 验收

| 编号 | 断言 | 证据 |
| --- | --- | --- |
| AC-1 | 队列优先级/FIFO、持久化恢复、背压、去重、失败重试、release 延迟 | `queue.test.mjs` 6 条 |
| AC-2 | 熔断阈值/冷却/半开成功与失败/半开并发拒绝 | `breaker.test.mjs` 3 条 + `github.test.mjs` 熔断集成 1 条 |
| AC-3 | 限流窗口/批量/reset；GitHub 客户端限流 `RATE_LIMITED`；提案生成限流释放 | `ratelimit.test.mjs` 2 条 + `github.test.mjs` 1 条 + `pipeline.test.mjs` 1 条 |
| AC-4 | 告警阈值/清零/冷却/滑动窗口/token 到期；Webhook 错误触发 sink | `alerts.test.mjs` 3 条 + `server.test.mjs` 告警集成 1 条 |
| AC-5 | 指标埋点（任务/PR/评审/CI/记忆读写） | `pipeline.test.mjs`、`memory.test.mjs`、`server.test.mjs` |
| AC-6 | 提案→PR→审计闭环、规则拦截、失败/重试、熔断延迟、去重 | `pipeline.test.mjs` 7 条 |
| AC-7 | 评审 changes_requested/approved/closed/CI 失败处理及重复投递去重 | `pipeline.test.mjs` + `server.test.mjs` 集成 1 条 |
| AC-8 | 全量测试与语法 | `node --test backend/test/*.test.mjs` 66/66；`node --check` 通过 |

## 4. 范围外 / 说明

- **真实代码生成器**：`proposalGenerator` 由宿主/后续 Agent 注入（M2 提供编排与校验，不内置 LLM 调用）；无生成器时 `processNext` 明确报错，不伪造 PR。
- **跟进修改**：`REQUEST_CHANGES` 只入队 `review` 类型任务并计数/审计；真正修改分支并推送更新 PR 在后续接入生成器时实现。
- **调度器/Worker 进程**：M2 暴露 queue/pipeline 并处理 Webhook 事件；独立轮询 worker 与容器守护文档在后续补（H-37 容器侧）。
- **记忆快照/回滚/导出、Changelog**：M3。
