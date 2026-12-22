# Acceptance · PR Agent 后端 M2

> 2026-12-22 · 对照 `docs/SPEC-backend-M2.md` · 证据为本机可复现输出

运行：`cd backend && node --test test/*.test.mjs`

| 编号 | 断言 | 状态 | 证据 |
| --- | --- | --- | --- |
| AC-1 | 队列优先级/FIFO、重启恢复、背压、指纹去重（active/窗口内/过期）、失败重试、release 延迟 | 通过 | `queue.test.mjs` 6 条 |
| AC-2 | 熔断打开/冷却拒绝/半开成功关闭/半开失败重开/并发探测拒绝；GitHub health 返回 `CIRCUIT_OPEN` | 通过 | `breaker.test.mjs` 3 条；`github.test.mjs`「M2 熔断」 |
| AC-3 | 滑动窗口限流、批量/reset；GitHub 本地限流 `RATE_LIMITED`；提案生成限流释放队列 | 通过 | `ratelimit.test.mjs` 2 条；`github.test.mjs`「M2 本地 GitHub 调用限流」；`pipeline.test.mjs`「熔断/限流/生成限速」 |
| AC-4 | 告警：连续失败阈值+成功清零+冷却、Webhook/巡检窗口、token 将过期/已过期；Webhook 错误累积触发 sink | 通过 | `alerts.test.mjs` 3 条；`server.test.mjs`「Webhook 错误累积触发告警」 |
| AC-5 | 指标：任务 total/success/failed、PR 创建、REQUEST_CHANGES、CI 失败、记忆读写、uptime | 通过 | `pipeline.test.mjs`、`memory.test.mjs`、`server.test.mjs`（`/metrics` 断言） |
| AC-6 | 提案闭环（生成→规则→PR→审计/队列/指标）、受保护路径/大改动拦截、发布失败不可重试 vs 可重试、熔断延迟、生成失败/非法提案、去重 | 通过 | `pipeline.test.mjs` 7 条 |
| AC-7 | 评审/CI：changes_requested 计数+审计+跟进任务（重复投递去重）、approved/merged、CI 失败；Webhook 集成 | 通过 | `pipeline.test.mjs`、`server.test.mjs`「Webhook 评审/CI 事件」 |
| AC-8 | 全量测试与语法 | 通过 | 实测 `tests 66 / pass 66 / fail 0`；`node --check backend/src/*.mjs backend/test/*.mjs` 通过 |

## 测试计数（66）

| 文件 | 条数 | 文件 | 条数 |
| --- | --- | --- | --- |
| `config.test.mjs` | 6 | `queue.test.mjs` | 6 |
| `audit.test.mjs` | 3 | `breaker.test.mjs` | 3 |
| `validate.test.mjs` | 4 | `ratelimit.test.mjs` | 2 |
| `rules.test.mjs` | 5 | `alerts.test.mjs` | 3 |
| `github.test.mjs` | 6 | `memory.test.mjs` | 1 |
| `health.test.mjs` | 4 | `pipeline.test.mjs` | 7 |
| `log.test.mjs` | 4 | `server.test.mjs` | 10 |
| `metrics.test.mjs` | 2 | **合计** | **66** |

## 未验证 / 范围外

- 真实 GitHub App 联网创建 PR（需用户提供凭证；测试用注入 fetch / 假 GitHub 客户端）
- 真实 LLM/DSH Agent 作为 `proposalGenerator`（M2 只定义注入接口与编排；无生成器时 `processNext` 明确报错）
- 独立 worker 调度与容器守护、跟随 `REQUEST_CHANGES` 修改分支并更新 PR（后续接入）
- 记忆快照/回滚/导出（M3）
