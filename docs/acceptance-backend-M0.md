# Acceptance · PR Agent 后端 M0

> 2026-12-22 · 对照 `docs/SPEC-backend-M0.md` AC-1–AC-8 · 证据均为本机可复现命令输出

| 编号 | 断言 | 状态 | 证据 |
| --- | --- | --- | --- |
| AC-1 | 合法配置加载成功；未知字段/非法类型/非法 version 被拒并给出原因码 | 通过 | `backend/test/config.test.mjs`：合法配置、`CONFIG_UNKNOWN_FIELD`、`CONFIG_UNSUPPORTED_VERSION`、`CONFIG_INVALID` 用例 |
| AC-2 | 配置任意层级含敏感键 → 拒绝 `CONFIG_SECRET_FIELD` | 通过 | `config.test.mjs`：顶层 `webhookSecret/token/apiKey/private_key`、嵌套 `github.token`、数组 `protectedPaths[1].secret`、深层 `extra.nested[0].privateKey` |
| AC-3 | `save()` 先写快照再替换；非法配置不产生快照、不改原文件；快照失败不替换 | 通过 | `config.test.mjs`：快照名 `2026-12-22T03-00-00-000Z-<hash8>.json`、内容=新配置、非法保存前后文件列表与正文不变、historyDir 被文件占用时不改正式配置 |
| AC-4 | 日志行可 JSON.parse 且含 `ts/level/event/traceId`；合法 `X-Trace-Id` 沿用、非法重生成 | 通过 | `log.test.mjs`（JSON 行、级别过滤、脱敏、traceId 校验）；`server.test.mjs`（`trace-abcdef12` 沿用回传、`bad` 被重新生成） |
| AC-5 | `/health` 四检查项齐备；缺 GitHub 凭证 → degraded + `NOT_CONFIGURED` + 200；memory 不可用 → fail + 503 | 通过 | `health.test.mjs`（4 项、无凭证、合法/非法 PEM、缺目录、文件冒充目录、非法配置）；`server.test.mjs`（500/200/503 实测） |
| AC-6 | `/metrics` 返回全部约定键且初始为 0；`inc` 后可见 | 通过 | `metrics.test.mjs`（8 个计数器 + uptime_seconds、inc/setGauge、非法参数）；`server.test.mjs`（GET /metrics 初值 0，`inc` 后计数可见） |
| AC-7 | 未知路径 404、非法方法 405；响应头含 `X-Trace-Id` | 通过 | `server.test.mjs`：404 `NOT_FOUND`、405 `METHOD_NOT_ALLOWED` + `Allow: GET`、响应头 `x-trace-id` |
| AC-8 | `node --test backend/test/*.test.mjs` 全绿；`node --check` 通过；CI 含该步骤 | 通过 | 实测 `tests 21 / pass 21 / fail 0`；全部 `src/*.mjs` 与 `test/*.mjs` 语法检查通过；`.github/workflows/ci.yml` 新增 `backend` job |

## 冒烟记录（2026-12-22）

```text
BACKEND_PORT=8788 node src/server.mjs
GET /health (X-Trace-Id: smoke-trace-1234)
→ HTTP 200, x-trace-id: smoke-trace-1234, status=degraded,
  checks.agent=ok, checks.config=ok, checks.memory=ok,
  checks.github={status:degraded, reason:NOT_CONFIGURED}
GET /metrics → 8 个计数器均为 0，gauges.uptime_seconds=0
GET /nope → 404
SIGTERM → 日志 server.stopping，正常退出
```

- 日志输出为 JSON 行，含 `server.started` / `health.checked` / `http.request` / `server.stopping`，均带 `traceId`。
- 本机默认配置位于仓库根 `auralink-config.json`，数据目录 `agent-memory/`、`config-history/` 已初始化。

## 未验证/范围外

- GitHub 真实连通性（M1）；Webhook、队列、熔断、审计哈希链（M1/M2）；容器编排（后续文档）；
- 真机/宿主联调不在 M0 范围。
