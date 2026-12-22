# Acceptance v0.9（可观测打通）

> 2026-12-22 · 真机界面项未验证前写「未验证」。

| AC | 状态 | 证据 |
| --- | --- | --- |
| AC-1 请求携带 `X-Trace-Id`、响应头 traceId 进入结果 | 通过 | `HostApiTest.requestCarriesTraceIdAndParsesResponseHeader` |
| AC-2 适配层沿用/重生成 traceId、响应头回传、日志带 traceId | 通过 | `adapter.test.mjs`「v0.9 X-Trace-Id…」；适配层 31/31 |
| AC-3 本地审计 v2 迁移保留旧记录 + 埋点写 traceId | 通过（真机确认） | `LocalDb.kt`（DB_VERSION=2，`ALTER TABLE audit ADD COLUMN trace_id`）、`HostStore.audit(..., traceId)`、`AuraLinkViewModel` 各审计埋点；真机升级后审计记录/`trace` 显示正常（用户确认「全部正常」） |
| AC-4 审计页只读、类型/时间筛选、导出文本 | 通过（真机确认） | `HomeScreen.AuditScreen/AuditList`、`AuraLinkViewModel.openAudit/loadAudit`；真机筛选/导出文本可用（用户确认「全部正常」） |
| AC-5 后端 `/health` 分项解析与展示、不可达报错 | 通过（真机确认） | `HostApiTest.parseBackendHealthParsesChecksAndRejectsMalformed`；真机「我的 → 后端健康」检查成功，后端日志 `03:35:41 UTC GET /health 200 degraded traceId=0a858d82-7808-4599-9dc7-6b461986b6d2`（用户确认「全部正常」） |
| AC-6 构建与测试 | 通过 | BUILD SUCCESSFUL 40s（41 任务全部 executed）；JVM 39/39（EventFeed 7 + HostApi 24 + HealthProbe 4 + HostUrl 4）、契约 22/22、适配层 31/31、后端 21/21；APK 0.9.0-debug（10,267,295 B，sha256 `705095ce…2501`） |

## 备注

- 后端 `/health` 实际探测：本机 `BACKEND_PORT=8788` 启动后 `/health` 返回 200 + degraded（缺 GitHub 凭证）；App 端地址默认 `http://127.0.0.1:8787`，可在「我的 → 后端健康」修改并持久化。
- 真机审核（2026-12-22）：连接 Mock 宿主 `http://127.0.0.1:3999`（`--approvals`，示例审批 2 条）、后端 `http://127.0.0.1:8787`；收件箱待审批、本地审计（trace/筛选/导出文本）、后端健康分项、审批决定、任务页/事件流/对话回归均正常（用户确认「全部正常」）。手机控制白名单为空/Shizuku 未启动，故未留截图证据。
