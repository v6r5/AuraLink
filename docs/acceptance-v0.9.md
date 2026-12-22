# Acceptance v0.9（可观测打通）

> 2026-12-22 · 真机界面项未验证前写「未验证」。

| AC | 状态 | 证据 |
| --- | --- | --- |
| AC-1 请求携带 `X-Trace-Id`、响应头 traceId 进入结果 | 通过 | `HostApiTest.requestCarriesTraceIdAndParsesResponseHeader` |
| AC-2 适配层沿用/重生成 traceId、响应头回传、日志带 traceId | 通过 | `adapter.test.mjs`「v0.9 X-Trace-Id…」；适配层 31/31 |
| AC-3 本地审计 v2 迁移保留旧记录 + 埋点写 traceId | 代码实现；真机迁移未验证 | `LocalDb.kt`（DB_VERSION=2，`ALTER TABLE audit ADD COLUMN trace_id`）、`HostStore.audit(..., traceId)`、`AuraLinkViewModel` 各审计埋点 |
| AC-4 审计页只读、类型/时间筛选、导出文本 | 代码实现；界面真机未验证 | `HomeScreen.AuditScreen/AuditList`、`AuraLinkViewModel.openAudit/loadAudit` |
| AC-5 后端 `/health` 分项解析与展示、不可达报错 | 解析通过；界面真机未验证 | `HostApiTest.parseBackendHealthParsesChecksAndRejectsMalformed`；`HomeScreen` MineTab「后端健康」区块 |
| AC-6 构建与测试 | 通过 | BUILD SUCCESSFUL 40s（41 任务全部 executed）；JVM 39/39（EventFeed 7 + HostApi 24 + HealthProbe 4 + HostUrl 4）、契约 22/22、适配层 31/31、后端 21/21；APK 0.9.0-debug（10,267,295 B，sha256 `705095ce…2501`） |

## 备注

- 后端 `/health` 实际探测：本机 `BACKEND_PORT=8788` 启动后 `/health` 返回 200 + degraded（缺 GitHub 凭证）；App 端地址默认 `http://127.0.0.1:8787`，可在「我的 → 后端健康」修改并持久化。
- 真机未验证项：审计页迁移（旧库 v1→v2）、筛选/导出交互、后端健康检查实际连通（依赖手机侧网络拓扑与 Shizuku/白名单）。
