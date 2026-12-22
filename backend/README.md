# AuraLink Backend（PR Agent 后端）

> M0 骨架：Node ≥ 22、ESM、**零第三方依赖**（只用 `node:*`）。实现依据 `docs/SPEC-backend-M0.md` 与 `docs/adr/0006-pr-agent-backend.md`。

## 快速开始

```bash
cd /root/工作台app开发/AuraLink/backend
npm test            # node --test test/*.test.mjs（21 条）
npm start           # 默认 http://127.0.0.1:8787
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
| `GITHUB_WEBHOOK_SECRET` | M1 | — | Webhook 校验密钥（M0 未使用） |

GitHub 未配置时服务仍可启动，`/health` 的 `github` 项为 `degraded / NOT_CONFIGURED`，整体 `degraded`、HTTP 200；不发起网络请求（连通性探测在 M1）。私钥、Webhook secret 等**只能来自环境变量/密钥文件**，不得写入 `auralink-config.json`。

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

- 未知路径 404（`NOT_FOUND`）、非法方法 405（`METHOD_NOT_ALLOWED`，带 `Allow`）。
- 每个请求读取/生成 `X-Trace-Id` 并在响应头回传；日志为 JSON 行（`ts/level/event/traceId`），对敏感键、Bearer token、PEM 私钥块自动脱敏。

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
└── test/                 # node:test 测试（config/log/health/metrics/server）
```

## 范围（M0 之外）

M1 起再做：GitHub App 真实连通性探测、Webhook HMAC 验签、输入校验、Agent 边界规则、审计哈希链；M2 队列/去重/熔断/限流/告警/指标埋点；M3 记忆与配置备份/回滚、评审记录导出、自动 Changelog。详见 `docs/ROADMAP-overall.md`。

## 容器/守护（M0 建议）

M0 不附带 Dockerfile（尚无外部依赖与持久化编排需求）。单进程即可：

```bash
nohup env BACKEND_PORT=8787 node src/server.mjs >> /tmp/auralink-backend.log 2>&1 &
```

容器部署与首次初始化文档在 M0 已给出环境变量/启动流程（见上），完整编排与排障文档在后续里程碑补齐（H-43/H-44）。
