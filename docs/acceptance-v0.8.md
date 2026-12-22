# Acceptance v0.8（审批队列：只读列表 + 决定）

> 2026-12-22 · 真机项未验证前写「未验证」。

| AC | 状态 | 证据 |
| --- | --- | --- |
| AC-1 无 provider 时 `/approvals` 仍 503 `NO_PROVIDER`、`/meta` unavailable | 通过 | 契约测试 22 条（原 21 条不变 + 新增「默认无审批 provider 保持 503，注入后才启用」）；适配层「审批：队列/详情可读，缺提供方时 503 NO_PROVIDER」；`index.js` 接线测试的 bare 分支 |
| AC-2 注入 provider 后 `/meta` approvals=ready、`GET /approvals` 返回列表 | 通过 | 适配层 30/30（含 `v0.8 插件 apply：从宿主 ctx 取到 approvalProvider 时接线`）；mock-host 注入 provider 用例 |
| AC-3 App 列表渲染与空态区分 | 代码实现；真机构建通过，界面未真机核对 | `HostApi.fetchApprovals()` / `parseApprovals` + `HostApiTest.fetchApprovalsParsesQueueItems`；`HomeScreen.ApprovalsCard`：Failed 显示原因码，Ready 且空才显示「没有待审批」 |
| AC-4 决定需幂等键与 expectedVersion，冲突 409、已处理 409 | 通过 | 适配层「审批决定…」；mock-host 注入 provider 用例（缺幂等键 400、`VERSION_CONFLICT` 409、成功与重放） |
| AC-5 离线入队与重放复用幂等键 | 代码实现；网络失败路径未真机注入验证 | `AuraLinkViewModel.confirmWrite` Approval 分支：`NETWORK` → `store.enqueueWrite(path=/approvals/{id}/decision, key, body)`，`flushOutbox()` 用同一键 `postRaw` 重放；v0.6 outbox 单测复用 |
| AC-6 全量构建与单测 | 通过 | `tools/build-android-local.sh :app:testDebugUnitTest :app:assembleDebug --rerun-tasks` → BUILD SUCCESSFUL 43s（41 任务全部 executed）；JVM 37/37、契约 22/22、适配层 30/30；APK 0.8.0-debug（10,234,527 B，sha256 `9a583c87…7793`） |

## 范围外（同 SPEC）

- 审批策略（超时自动拒绝、批量审批）、通知推送、审批变更历史
- 契约 v1.1 新端点（未改契约 JSON）
