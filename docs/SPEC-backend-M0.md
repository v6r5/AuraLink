# SPEC · PR Agent 后端 M0 — 骨架 + 配置 + 可观测底座

> 2026-12-22 · 状态：已实现 · 依据 `docs/adr/0006-pr-agent-backend.md` 与 `docs/HARDENING-GAP-ROADMAP.md`
> 范围：仅 M0（骨架/配置/日志/健康/指标/CI），不含队列、Webhook 处理、PR 生成、RBAC。
> 约束：Node ≥ 22、ESM、**零第三方依赖**（只用 `node:*`），测试用 `node:test`。

## 1. 目标

建立独立 `backend/` 服务的最小可运行骨架：能加载并校验 `auralink-config.json`（禁止密钥）、输出带 `traceId` 的 JSON 日志、提供分项 `/health` 与 `/metrics`、变更配置自动留历史快照，并接入 CI。为 M1（安全与可观测补全）、M2（队列/熔断/去重）提供地基。

## 2. 功能需求

| 编号 | 需求 |
| --- | --- |
| FR-1 | 新建 `backend/`：`package.json`（`"type":"module"`、`engines.node >=22`、`scripts.start`、`scripts.test`、版本 0.1.0）、`src/`、`test/`、`README.md`；不引入任何 npm 依赖 |
| FR-2 | **配置加载**：读取 `auralink-config.json`，按 schema 校验（字段类型/范围/未知字段）；缺失或非法时启动失败并给出明确原因，**不得带病启动** |
| FR-3 | **密钥隔离**：配置中任何层级出现 `secret` / `token` / `password` / `privateKey` / `private_key` / `apiKey` / `webhookSecret` 等键名一律拒绝（`CONFIG_SECRET_FIELD`）；GitHub App 私钥、Webhook secret 只从环境变量/密钥文件读取 |
| FR-4 | **配置历史**：`ConfigStore.save(next, {actor})` 先校验 → 写 `config-history/<UTC时间戳>-<sha256前8位>.json` 快照 → 原子替换 `auralink-config.json`；快照失败不替换；提供 `history()` 列出快照 |
| FR-5 | **traceId 与日志**：入口读取 `X-Trace-Id`（合法则沿用，非法/缺失则 `randomUUID()`），响应头回传；每行日志为 JSON：`{ts, level, event, traceId, ...}`；日志级别可配；不打印任何 token/私钥/secret 值 |
| FR-6 | **GET /health**：返回 `{status, version, uptimeSeconds, traceId, checkedAt, checks:{agent, github, memory, config}}`；每项含 `status`（ok/degraded/fail）与 `detail` 或 `reason`；任何关键项（agent/config/memory）fail → HTTP 503；仅 github 未配置/凭证无效 → `degraded` 且 HTTP 200 |
| FR-7 | **GET /metrics**：返回 JSON `{counters, gauges}`，至少包含 `tasks_total`、`tasks_success_total`、`tasks_failed_total`、`pr_created_total`、`pr_review_request_changes_total`、`ci_failed_total`、`memory_reads_total`、`memory_writes_total`（初值 0）与 `uptime_seconds`；提供进程内 `inc(name)` / `setGauge(name,n)` API |
| FR-8 | **健康检查细节**：`agent` = 进程存活/uptime；`config` = 已加载且 schema 有效；`memory` = `agent-memory/` 存在且可读写（写探针文件后删除，失败 → fail）；`github` = 检查 `GITHUB_APP_ID`、`GITHUB_INSTALLATION_ID`、`GITHUB_APP_PRIVATE_KEY(_FILE)` 是否齐备且私钥可解析为 PEM（不发起网络请求；网络连通性检查归 M1） |
| FR-9 | **配置默认文件**：仓库根新增 `auralink-config.json`（version=1，features、github owner/repo、limits、protectedPaths、logging.level 等），不含任何密钥；`agent-memory/index.jsonl` 初始化空文件或注释行；`config-history/` 建目录并 `.gitkeep` |
| FR-10 | **启动/关闭**：`npm start` 监听 `BACKEND_HOST`（默认 `127.0.0.1`）与 `BACKEND_PORT`（默认 `8787`）；SIGINT/SIGTERM 优雅关闭；未知路径 404 JSON、非法方法 405 |
| FR-11 | **CI**：`.github/workflows/ci.yml` 增加后端测试步骤（`node --test backend/test/*.test.mjs`），不请求真实 GitHub/网络 |

## 3. 配置 schema（`auralink-config.json` v1）

```json
{
  "version": 1,
  "features": { "autoScan": false, "prProposals": true, "autoFix": false },
  "github": { "owner": "", "repo": "", "appId": "", "installationId": "" },
  "limits": {
    "maxAutoFiles": 10,
    "maxOpenAiPr": 5,
    "maxRetryCheck": 3,
    "pollIntervalSeconds": 120
  },
  "protectedPaths": [".github/**", "deploy/**", "**/*.pem", "**/*.keystore"],
  "logging": { "level": "info" }
}
```

- 未知字段拒绝（`CONFIG_UNKNOWN_FIELD`）；`version` 必须为 1；`logging.level` ∈ `debug|info|warn|error`；`limits` 各项为整数且 `>=0`（`maxAutoFiles` 默认 10 对应"大改动保护"阈值）。
- `github` 段只放非敏感标识（owner/repo/appId/installationId）；密钥类值一律走环境变量。

## 4. 环境变量

| 变量 | 必填 | 用途 |
| --- | --- | --- |
| `BACKEND_HOST` / `BACKEND_PORT` | 否 | 监听地址/端口，默认 `127.0.0.1:8787` |
| `AURALINK_CONFIG` | 否 | 配置文件路径，默认仓库根 `auralink-config.json` |
| `AURALINK_DATA_DIR` | 否 | 记忆/历史根目录，默认仓库根 |
| `GITHUB_APP_ID` | GitHub 联通时 | GitHub App ID |
| `GITHUB_INSTALLATION_ID` | GitHub 联通时 | 安装 ID |
| `GITHUB_APP_PRIVATE_KEY_FILE`（或 `GITHUB_APP_PRIVATE_KEY`） | GitHub 联通时 | App 私钥文件路径/内容 |
| `GITHUB_WEBHOOK_SECRET` | M1 | Webhook 校验密钥 |

## 5. 文件结构

```
backend/
├── package.json
├── README.md
├── src/
│   ├── server.mjs       # http server + 路由 + traceId 中间件 + 优雅关闭
│   ├── config.mjs       # schema 校验 / 密钥键拒绝 / ConfigStore(历史快照)
│   ├── log.mjs          # JSON 行日志 + traceId
│   ├── health.mjs       # 分项健康检查
│   └── metrics.mjs      # 计数器/仪表
└── test/
    ├── config.test.mjs
    ├── log.test.mjs
    ├── health.test.mjs
    ├── metrics.test.mjs
    └── server.test.mjs
```

## 6. 验收

| 编号 | 断言 | 证据计划 |
| --- | --- | --- |
| AC-1 | 合法配置加载成功；未知字段/非法类型/非法 version 被拒并给出原因码 | `config.test.mjs` |
| AC-2 | 配置任意层级含 `secret`/`token`/`password`/`privateKey` 等键 → 拒绝 `CONFIG_SECRET_FIELD` | `config.test.mjs`（含嵌套对象/数组） |
| AC-3 | `save()` 写快照后再替换，快照内容=新配置且带时间戳/hash；非法新配置不产生快照、不改原文件 | `config.test.mjs` |
| AC-4 | 日志行可 `JSON.parse`，含 `ts/level/event/traceId`；合法 `X-Trace-Id` 沿用、非法则重生成 | `log.test.mjs` + `server.test.mjs` |
| AC-5 | `/health` 四检查项齐备；memory 探针可读写；缺 GitHub 凭证 → `degraded` + `NOT_CONFIGURED` 且 HTTP 200；memory 不可写 → `fail` 且 HTTP 503 | `health.test.mjs` |
| AC-6 | `/metrics` 返回全部约定键且初始为 0；`inc` 后可见 | `metrics.test.mjs` + `server.test.mjs` |
| AC-7 | 未知路径 404、非法方法 405、响应头含 `X-Trace-Id` | `server.test.mjs` |
| AC-8 | `node --test backend/test/*.test.mjs` 全绿；`node --check` 语法通过；CI 含该步骤 | 本地运行输出 + `.github/workflows/ci.yml` |

## 7. 范围外（后续里程碑）

- **M1**：结构化日志覆盖各业务事件、真实 GitHub 连通性探测、Webhook HMAC 校验、输入校验（恶意文件名/payload）、大改动保护与既有测试保护规则、审计哈希链（`actor` + 链式校验）
- **M2**：任务队列 + 优先级、需求指纹去重、GitHub API 熔断冷却、限流器、告警与冷却
- **M3**：`agent-memory` 快照备份/回滚、配置变更回滚命令、PR 评审记录导出、自动 Changelog
- **App**：PR 列表/diff/预览/评审页（后置，另立契约与 SPEC）
