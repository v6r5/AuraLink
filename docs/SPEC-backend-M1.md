# SPEC · PR Agent 后端 M1 — 可观测与安全底座

> 2026-12-22 · 状态：已实现 · 依据 `docs/ROADMAP-overall.md`（Backend M1）、`docs/adr/0006-pr-agent-backend.md`
> 范围：审计哈希链、业务日志、GitHub App 认证与真实连通性、Webhook 验签与输入校验、Agent 边界规则。不含队列/熔断（M2）、记忆备份/回滚（M3）。

## 1. 功能需求

| 编号 | 需求 |
| --- | --- |
| FR-1 | **追加式审计哈希链**（`src/audit.mjs`）：append(`actor/action/object/detail`) → `{seq, at, actor, action, object, detail, prevHash, hash}` 写入 JSONL；首条 `prevHash=64×0`，hash=sha256(规范化载荷含 prevHash)；`verifyAuditLog(file)` 检查序号连续、prevHash 链、hash 重算；链损坏时 `append` 拒绝（`AUDIT_CORRUPT`）；提供 `audit:verify` CLI（退出码 0/1） |
| FR-2 | **业务日志**：`http.request`、`health.checked`、`webhook.received`、`audit.appended`、`github.token_issued`、`server.started/stopping` 等事件统一 JSON 行并带 `traceId`；不打印 token/私钥/secret |
| FR-3 | **GitHub App 客户端**（`src/github.mjs`）：RS256 JWT（iat=now-60s，exp=now+540s，iss=App ID）→ `POST /app/installations/{id}/access_tokens`；installation token 缓存至到期前 60s，支持强制刷新；错误分类（`NOT_CONFIGURED`/`INVALID_CREDENTIALS`/`RATE_LIMITED`/`UPSTREAM_UNAVAILABLE`）；`/health` 的 github 项改为真实连通性检查，失败返回 `degraded + 原因码`，不抛 500 |
| FR-4 | **Webhook 入口**（`POST /github/webhook`）：`X-Hub-Signature-256` HMAC-SHA256 验签（`timingSafeEqual`）；缺 `GITHUB_WEBHOOK_SECRET` → 503 `WEBHOOK_NOT_CONFIGURED`；签名非法/缺失 → 401 `INVALID_SIGNATURE`；请求体 >1MB → 413 `BODY_TOO_LARGE`；非 JSON → 400 `INVALID_JSON`；业务校验失败 → 400 `VALIDATION_FAILED`（含 `details.reason`）；合法事件 → 审计哈希链写入 `webhook.received`（actor=sender）→ 202 `{accepted:true, traceId, event, action, deliveryId, repo, prNumber}`；非 POST → 405 `Allow: POST` |
| FR-5 | **输入校验**（`src/validate.mjs`）：仓库路径拒绝绝对路径/盘符/反斜杠/控制字符/`.`/`..`/空段/超 400 字符；Git 引用名拒绝 `..`/空格/`~^:?*[\`/首尾斜杠/`//`/`.lock`；payload 拒绝原型污染键（`__proto__`/`prototype`/`constructor`）、超 12 层嵌套、超 100000 字符字符串、NUL 字符、过多文件；PR 标题 ≤512、正文 ≤65000；携带的文件列表逐项校验 |
| FR-6 | **Agent 边界规则**（`src/rules.mjs`）：受保护路径 = 内置清单（`.git/**`、`.github/workflows/**`、`deploy/**`、`**/*.pem`、`**/*.key`、`**/*.keystore`、`**/*.p12`、`**/id_rsa*`、`**/.env*`、`**/secrets/**` 等）+ `config.protectedPaths`，命中即拒绝，除非在 `whitelistPaths`；修改/删除既有测试文件拒绝（`added` 状态允许）；`formatOnly` 改动默认拒绝，`allowFormatOnly` 开启后放行；改动文件数 > `limits.maxAutoFiles`（默认 10）时 `requiresUserConfirmation=true`，`sourceType=agent_auto` 时 `autoAbandoned=true`；返回 `{allowed, decision, violations[], stats}` |

## 2. 新增文件

```
backend/src/audit.mjs        # 追加式哈希链审计 + verify
backend/src/audit-cli.mjs    # npm run audit:verify
backend/src/validate.mjs     # 路径/引用/ payload 校验
backend/src/rules.mjs        # Agent 边界规则
backend/src/github.mjs       # GitHub App JWT/installation token/连通性
backend/test/audit.test.mjs / validate.test.mjs / rules.test.mjs / github.test.mjs
```

`src/health.mjs` 支持注入异步 `githubCheck`；`src/server.mjs` 接入审计、GitHub 客户端与 `/github/webhook`。

## 3. 验收

| 编号 | 断言 | 证据计划 |
| --- | --- | --- |
| AC-1 | 审计链追加/校验/篡改检测/损坏拒绝追加/CLI 退出码 | `audit.test.mjs` 3 条 |
| AC-2 | 路径/引用/payload 校验拒绝恶意输入 | `validate.test.mjs` 4 条 |
| AC-3 | Agent 边界规则四类限制 + 白名单/开关 | `rules.test.mjs` 5 条 |
| AC-4 | JWT 签名、token 缓存刷新、health 连通性、错误映射 | `github.test.mjs` 3 条 |
| AC-5 | Webhook 验签/202/审计/拒绝分支/未配置 503/405 | `server.test.mjs` 新增 3 条（含 webhook 未配置、health 注入检查） |
| AC-6 | 原有 M0 能力不回归 | `config/log/health/metrics/server` 原有 21 条仍全绿 |
| AC-7 | 全量测试与语法 | `node --test backend/test/*.test.mjs` 39/39；`node --check` 通过；CI 同一 backend job 自动覆盖 |

## 4. 范围外

- 任务队列/优先级/去重/熔断/限流/告警（M2）
- PR 提案执行器与评审落库（M2/M3）
- 记忆快照/回滚、配置回滚命令、评审记录导出（M3）
- Webhook 事件的持久化队列（M1 仅校验、归一化、审计与日志；入队消费在 M2）
