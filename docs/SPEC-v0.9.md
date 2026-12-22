# SPEC v0.9 — 可观测打通（traceId 全链路 + 本地审计查看 + /health 分项）

> 状态：已实现 · 2026-12-22 · 对应 `docs/ROADMAP-overall.md` v0.9

## 1. 目标

把 App、宿主适配层与 PR Agent 后端用同一个 `X-Trace-Id` 串起来；补一个只读的本地审计查看页；在「我的」里展示后端 `/health` 的四项检查（agent/config/memory/github），不可达时明确降级，不伪造状态。

## 2. 功能需求

| 编号 | 需求 |
| --- | --- |
| FR-1 | `HostApi` 每次请求自动生成并携带 `X-Trace-Id`（8–64 位合法字符）；响应头回传优先，成功/失败结果都带 `traceId` |
| FR-2 | 适配层读取合法 `X-Trace-Id` 沿用，非法/缺失生成 UUID；所有响应头回传 `x-trace-id`；可选 `logger` 记录 `adapter.request`（含 traceId/method/path，不记录 token） |
| FR-3 | 本地审计 SQLite 升至 v2：`audit` 表新增 `trace_id` 列；v1→v2 用 `ALTER TABLE` 保留已有审计记录；`HostStore.audit` 支持 `traceId` |
| FR-4 | 连接、连接失败、事件断档、outbox 重放成功/被拒、健康恢复/离线等审计埋点写入对应 traceId（缺失写空串） |
| FR-5 | 「我的」新增「本地审计」入口：只读列表（时间倒序、最多 200 条），支持按类型与时间窗（全部/1 小时/24 小时/7 天）筛选；空数据与无匹配文案区分；导出文本预览并可复制到剪贴板；不产生任何写请求 |
| FR-6 | 「我的」新增「后端健康（PR Agent）」：后端地址可编辑并持久化到 UiPrefs（默认 `http://127.0.0.1:8787`）；调用后端 `GET /health` 展示总状态、版本与各检查项（status/detail/reason）；地址非法/不可达/响应异常明确报错，不显示假 ok |
| FR-7 | 后端 health 地址复用 `HostUrl.check` 的 TLS/回环校验；后端 `/health` 不携带设备 token |

## 3. 实现要点

- `HostApi.traceId`：`ApiResult.Success` / `Failure` 新增可选 `traceId`；`X-Trace-Id` 请求头由 `UUID.randomUUID()` 生成；`parseEnvelope` 透传。
- `BackendHealthClient.fetch` + `parseBackendHealth`：解析 `{status, version, checks}`；缺 `checks` 或非法状态判协议错误。
- `LocalDb`：`DB_VERSION=2`；`AuditEntry` 新增 `traceId`。
- UI：`AuditScreen`（只读 + 筛选 + 导出）与 MineTab 内「后端健康」区块；`MainActivity` 接线。

## 4. 验收

| 编号 | 断言 | 证据 |
| --- | --- | --- |
| AC-1 | 请求带合法 `X-Trace-Id`，响应头回传值进入 `Success.traceId` | `HostApiTest.requestCarriesTraceIdAndParsesResponseHeader` |
| AC-2 | 适配层合法沿用、非法/缺失重生成、响应头回传、日志含 traceId | 适配层测试「v0.9 X-Trace-Id…」（31/31） |
| AC-3 | 审计 v2 保留旧记录、埋点带 traceId | `LocalDb.onUpgrade` 代码审查 + 构建；真机未验证迁移 |
| AC-4 | 审计页只读、筛选/空态/导出 | 代码审阅 + 构建；界面真机未验证 |
| AC-5 | 后端 `/health` 分项解析与展示、不可达报错 | `HostApiTest.parseBackendHealthParsesChecksAndRejectsMalformed`；界面真机未验证 |
| AC-6 | 构建与全部测试 | `tools/build-android-local.sh :app:testDebugUnitTest :app:assembleDebug --rerun-tasks` → BUILD SUCCESSFUL 40s；JVM 39/39、契约 22/22、适配层 31/31、后端 21/21 |

## 5. 范围外

- 后端业务事件日志补齐、真实 GitHub 连通性、Webhook（M1）
- 审计导出到文件/SAF、跨设备审计同步
- 真机界面核对（Shizuku/白名单不可用时记「未验证」）
