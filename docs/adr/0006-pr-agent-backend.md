# ADR 0006 — 新建独立 PR Agent 后端（Node/ESM，GitHub App，仓库内记忆与配置）

> 2026-12-22 · 状态：已决定（用户「按推荐」拍板）· 影响：新增 `backend/` 部署单元、仓库内 `agent-memory/` 与 `auralink-config.json`

## 背景

生产化加固清单（`docs/HARDENING-GAP-ROADMAP.md`）面向 Lark 架构中的 **PR Agent 后端 + App 审核端**（GitHub App/Webhook、PR 生成/评审闭环、agent-memory、auralink-config.json、任务队列/熔断/指标告警）。当前 AuraLink 只有 Android 控制台 + DSH 宿主适配层，后端整体不存在。清单第 5 节列出 6 项待拍板，用户确认「按推荐」：

1. 后端形态：独立 Node 服务；
2. GitHub 接入：GitHub App；
3. 记忆与配置：仓库内 `agent-memory/`、`auralink-config.json`；
4. 多用户：先单人 + 追加式审计（预留 `actor`），RBAC 后置；
5. PR 审核页：放进控制台 App，但后置；
6. 插件运行时/灰度：暂不排期。

## 决定

1. **后端形态**：新建 `backend/` 目录，独立 Node ≥ 22 ESM 服务，**零第三方依赖起步**（`node:http`、`node:crypto`、`node:fs`），单进程运行，可用容器/nohup 守护。不塞进 `adapters/auralink-host-adapter`，避免把受信任 DSH 插件膨胀成业务后端。
2. **GitHub 接入**：使用 GitHub App（App ID + 私钥 + installation ID 签发短期 installation token）；Webhook 走 App secret HMAC SHA-256 校验。个人 PAT 仅保留给 `tools/push-to-github.mjs` 与本地 mock，不进后端主链路。
3. **记忆与配置**：
   - `agent-memory/index.jsonl` 为追加式记忆日志，`agent-memory/archives/` 放归档快照；
   - `auralink-config.json` 为业务开关/阈值配置，**禁止包含任何密钥**（仅可引用环境变量名）；每次变更写 `config-history/<timestamp>.json` 快照（校验 + 可回滚）；
   - 首版随仓库 Git 版本化；数据量大或多人并发时再评估独立数据目录/数据库（须另立 ADR）。
4. **权限与审计**：首版单用户，不做 RBAC；审计日志为追加式 JSONL，记录 `actor`、动作、对象、时间，并带前一条哈希形成哈希链；预留多角色扩展字段。
5. **App 侧范围**：PR 审核页（列表/diff/预览/评审）后续加入控制台 App，属独立里程碑（v0.11+），需先补 PR 域契约（minor 或新项目域，另立 ADR/SPEC）；本轮控制台不做假 PR 页面。
6. **可观测性**：统一 JSON 行日志，每条带 `traceId`（入口接收或生成 `X-Trace-Id` 并透传）；暴露 `/health`（分项：agent、github、memory、config）与 `/metrics`（JSON 指标）；指标/告警/队列/熔断在后续里程碑逐步补齐。

## 架构草图

```
┌──────────── backend/ (Node ≥22 ESM, zero-dep) ────────────┐
│  http server ── traceId 中间件 ── JSON 日志(stdout)        │
│    ├─ GET /health     agent / github / memory / config    │
│    ├─ GET /metrics    JSON 计数器                          │
│    ├─ POST /github/webhook  HMAC 校验（M1+）               │
│    └─ 内部：config loader · audit(哈希链) · memory store   │
│                · queue · GitHub App client · circuit breaker│
└───────────────────────┬───────────────────────────────────┘
          │ env: GITHUB_APP_ID / GITHUB_APP_PRIVATE_KEY(_FILE)
          │      GITHUB_INSTALLATION_ID / GITHUB_WEBHOOK_SECRET
          ▼
     GitHub App (PR / Webhook) · 仓库内 agent-memory/ · auralink-config.json
```

## 依据

- 清单 1/3/4/6 要求结构化日志、`/health`、队列/熔断/限流、密钥隔离与边界规则，独立服务比宿主插件更合适。
- 现有适配层零依赖、`node --test` 可离线跑的工程习惯可复用。
- 首版单人现实，避免为 RBAC 阻塞 PR 闭环；审计结构预留 `actor` 降低后续迁移成本。
- 仓库内记忆/配置天然有 Git 历史与回滚，符合 Lark 设计文档。

## 后果

- 新增部署与运维对象（`backend/` 进程、环境变量、私钥管理）；需更新 `DEPLOYMENT-GUIDE.md` / `INSTALL.md` 并补后端文档（H-43–H-45）。
- 仓库内 `agent-memory/` 写频繁时会产生大量提交；M3 需补独立快照备份策略。
- 控制台 PR 审核页延后；清单第七节（离线 PR 缓存/黑名单）随之延后。
- CI 增加后端测试任务；GitHub App 私钥只能来自环境/密钥文件，仓库与日志中不得出现。

## 失效条件

- 后端需要多人协作/高并发写入 → 重新评估数据层与 RBAC（新 ADR）。
- 控制台与 PR 审核合并为一个 App → 需补契约与 UI 规格（新 ADR/SPEC）。
- 用户改选 PAT 或把后端并入适配层 → 修订本 ADR。
