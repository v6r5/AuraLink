# AuraLink Backend（PR Agent 后端）

> M0 骨架 + M1 可观测与安全底座 + M2 稳定性与评审编排：Node ≥ 22、ESM、**零第三方依赖**（只用 `node:*`）。实现依据 `docs/SPEC-backend-M0.md`、`SPEC-backend-M1.md`、`SPEC-backend-M2.md` 与 `docs/adr/0006-pr-agent-backend.md`。

## 快速开始

```bash
cd /root/工作台app开发/AuraLink/backend
npm test            # node --test test/*.test.mjs（66 条）
npm start           # 默认 http://127.0.0.1:8787
npm run audit:verify  # 校验审计哈希链（默认 <dataDir>/audit/audit.jsonl）
```

健康检查与指标：

```bash
curl -s http://127.0.0.1:8787/health
curl -s http://127.0.0.1:8787/metrics
```

启动失败（配置缺失/非法/含敏感键）会输出 JSON 错误并退出，不会带病启动。

## 环境变量

| 变量 | 必填 | 默认 | 用途 |
| --- | --- | --- | --- |
| `BACKEND_HOST` | 否 | `127.0.0.1` | 监听地址 |
| `BACKEND_PORT` | 否 | `8787` | 监听端口 |
| `AURALINK_CONFIG` | 否 | 仓库根 `auralink-config.json` | 配置文件路径 |
| `AURALINK_DATA_DIR` | 否 | 仓库根 | 数据根目录（`agent-memory/`、`config-history/`） |
| `GITHUB_APP_ID` | 联通 GitHub 时 | — | GitHub App ID |
| `GITHUB_INSTALLATION_ID` | 联通 GitHub 时 | — | 安装 ID |
| `GITHUB_APP_PRIVATE_KEY_FILE` / `GITHUB_APP_PRIVATE_KEY` | 联通 GitHub 时 | — | App 私钥文件路径或内容（PEM） |
| `GITHUB_WEBHOOK_SECRET` | Webhook | — | Webhook HMAC-SHA256 校验密钥；未设置时 `POST /github/webhook` 返回 503 `WEBHOOK_NOT_CONFIGURED` |

GitHub 未配置时服务仍可启动，`/health` 的 `github` 项为 `degraded / NOT_CONFIGURED`，整体 `degraded`、HTTP 200；配置齐全时 `/health` 会真实调用 GitHub App 换取 installation token 做连通性检查（失败返回 `degraded` + `INVALID_CREDENTIALS`/`RATE_LIMITED`/`UPSTREAM_UNAVAILABLE`）。私钥、Webhook secret 等**只能来自环境变量/密钥文件**，不得写入 `auralink-config.json`。

## 配置文件（`auralink-config.json` v1）

- 字段：`version`、`features{autoScan,prProposals,autoFix}`、`github{owner,repo,appId,installationId}`、`limits{maxAutoFiles,maxOpenAiPr,maxRetryCheck,pollIntervalSeconds}`、`protectedPaths[]`、`logging.level`。
- 未知字段拒绝（`CONFIG_UNKNOWN_FIELD`）；版本非 1 拒绝（`CONFIG_UNSUPPORTED_VERSION`）；类型/范围错误 `CONFIG_INVALID`。
- 任意层级出现敏感键（`secret`、`token`、`password`、`privateKey`、`private_key`、`apiKey`、`webhookSecret` 等）一律拒绝 `CONFIG_SECRET_FIELD`。
- 变更保存走 `ConfigStore.save(next, { actor })`：先校验 → 写 `config-history/<UTC时间戳>-<sha256前8位>.json` 快照 → 原子替换正式配置；快照失败不替换。

## 接口（M0）

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/health` | 返回 `{status, version, uptimeSeconds, traceId, checkedAt, checks:{agent, config, memory, github}}`。关键项（agent/config/memory）fail → HTTP 503；仅 github degraded → HTTP 200 |
| GET | `/metrics` | 返回 `{counters, gauges}`，含任务/PR/CI/记忆等约定计数器（初值 0）与 `uptime_seconds` |
| POST | `/github/webhook` | HMAC-SHA256 验签（`X-Hub-Signature-256`）+ 输入校验；合法事件写审计哈希链并返回 202；未配置密钥 503、签名非法 401、请求体 >1MB 413、非法事件/字段 400；非 POST 405 |

- 未知路径 404（`NOT_FOUND`）、非法方法 405（`METHOD_NOT_ALLOWED`，带 `Allow`）。
- 每个请求读取/生成 `X-Trace-Id` 并在响应头回传；日志为 JSON 行（`ts/level/event/traceId`），对敏感键、Bearer token、PEM 私钥块自动脱敏。

## 审计哈希链（M1）

- 文件：`<AURALINK_DATA_DIR>/audit/audit.jsonl`（默认仓库根 `audit/`，已加入 `.gitignore`）
- 每条：`{seq, at, actor, action, object, detail, prevHash, hash}`；首条 `prevHash` 为 64 个 `0`，`hash=sha256(规范化载荷含 prevHash)`
- 篡改任一字段或删行都会被 `verify` 检出；链损坏时 `append` 拒绝（`AUDIT_CORRUPT`）
- 校验：`npm run audit:verify`（或 `node src/audit-cli.mjs verify <file>`），正常退出码 0，异常非 0
- `POST /github/webhook` 合法事件以 `actor=发送者`、`action=webhook.received` 写入

## 队列 / 熔断 / 限流 / 告警（M2）

- **任务队列** `src/queue.mjs`：持久化 `<AURALINK_DATA_DIR>/queue/queue.json`（已 gitignore）；优先级 `user_request(100) > review(50) > agent_auto(10)`、同优先级 FIFO；pending 满（默认 100）返回 `QUEUE_FULL`；重启时 `running → pending`；失败可重试（默认最多 3 次）；`release` 支持延迟重试。
- **去重**：`computeFingerprint(scope, payload)`；active 任务直接复用，完成/失败 24h 窗口内复用（`DUPLICATE_ACTIVE`/`DUPLICATE_RECENT`）。
- **熔断** `src/breaker.mjs`：GitHub API 连续失败 3 次打开、冷却 30s、半开单探测；打开期间 `RATE_LIMITED/CIRCUIT_OPEN` 下提案任务释放回队列。`/health` 的 github 原因码含 `CIRCUIT_OPEN`。
- **限流** `src/ratelimit.mjs`：GitHub 客户端默认 60 次/分钟（滑动窗口）；提案生成受 `proposal-generate` 限制（需注入 limiter）。
- **告警** `src/alerts.mjs`：PR 连续失败、Webhook 错误窗口、巡检/生成错误窗口、GitHub token 将过期/已过期；同类冷却期内不重复；`sink` 可注入（默认记日志）。
- **PR 提案编排** `src/pipeline.mjs`：`enqueueProposal` / `processNext`（需注入 `proposalGenerator.generate()` 与 GitHub 客户端）/ `handleReviewEvent`（changes_requested 计数+审计+入 review 跟进队列，approved/merged/CI 失败审计与计数）。未注入生成器时 `processNext` 显式抛错，不伪造 PR。
- **agent-memory 最小存储** `src/memory.mjs`：JSONL 追加/读取 + 读写指标（快照/恢复在 M3）。
- **指标**：`/metrics` 中 `tasks_*`、`pr_created_total`、`pr_review_request_changes_total`、`ci_failed_total`、`memory_reads_total/memory_writes_total` 在对应流程埋点。

## Agent 边界规则（M1 模块，M2 接入编排）

`src/rules.mjs` 的 `evaluateProposal(files, {sourceType, config, whitelistPaths, allowFormatOnly})`：
- 受保护路径（内置清单 + `config.protectedPaths`）拒绝，除非显式白名单；
- 修改/删除既有测试文件拒绝（`status: added` 允许新增测试）；
- `formatOnly` 文件默认拒绝，开启 `allowFormatOnly` 才放行；
- 文件数超过 `limits.maxAutoFiles` → `requiresUserConfirmation=true`，`agent_auto` 直接 `autoAbandoned=true`。

## 输入校验（M1）

`src/validate.mjs`：路径（绝对路径/`..`/反斜杠/控制字符/NUL/超长）、Git 引用名、payload 原型污染键（`__proto__`/`prototype`/`constructor`）、嵌套深度、超长字符串、PR 标题/正文长度与文件列表。

## 目录

```
backend/
├── package.json          # type=module, engines.node>=22, 无依赖
├── src/
│   ├── server.mjs        # HTTP 路由、traceId、优雅关闭、启动入口
│   ├── config.mjs        # schema 校验/敏感键拒绝/ConfigStore(历史快照)
│   ├── log.mjs           # JSON 行日志 + 脱敏 + traceId 校验
│   ├── health.mjs        # agent/config/memory/github 分项检查
│   └── metrics.mjs       # 计数器/仪表注册表
│   ├── audit.mjs         # 追加式哈希链审计 + verify
│   ├── audit-cli.mjs     # audit:verify CLI
│   ├── github.mjs        # GitHub App JWT / installation token / 连通性检查
│   ├── validate.mjs      # 路径/引用/payload 输入校验
│   ├── rules.mjs         # Agent 能力边界规则
│   ├── queue.mjs         # 持久化任务队列（优先级/背压/恢复/去重）
│   ├── breaker.mjs       # 熔断器
│   ├── ratelimit.mjs     # 滑动窗口限流
│   ├── alerts.mjs        # 告警引擎
│   ├── memory.mjs        # agent-memory 最小读写
│   └── pipeline.mjs      # PR 提案编排 + 评审事件闭环
└── test/                 # node:test 测试（15 个文件，66 条）
```

## 范围（M0 之外）

M3 再做：记忆与配置快照/回滚、评审记录导出、自动 Changelog。真实 LLM 生成器与独立 worker 调度后续接入；详见 `docs/ROADMAP-overall.md`。

## 容器/守护（M0 建议）

M0 不附带 Dockerfile（尚无外部依赖与持久化编排需求）。单进程即可：

```bash
nohup env BACKEND_PORT=8787 node src/server.mjs >> /tmp/auralink-backend.log 2>&1 &
```

容器部署与首次初始化文档在 M0 已给出环境变量/启动流程（见上），完整编排与排障文档在后续里程碑补齐（H-43/H-44）。
