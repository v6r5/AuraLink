# Acceptance v0.3（写路径）

> 每项必须附可复现证据；未完成写「未验证」。

| AC | 状态 | 证据 |
| --- | --- | --- |
| AC-1 派活带 `Idempotency-Key` 与 goal | 单测通过；真机待验 | `HostApiTest.dispatchSendsIdempotencyKeyAndParsesReceipt` |
| AC-2 409 `IDEMPOTENCY_KEY_REUSED` 可见错误 + 原因码 | 单测通过；真机待验 | `HostApiTest.dispatchIdempotencyConflictIsMapped`；适配层 `POST /dispatch：同键异体 → 409` |
| AC-3 任务动作带 `expectedVersion` 与幂等键，成功显示 taskVersion | 单测通过；真机待验 | `HostApiTest.taskActionSendsExpectedVersionAndIdempotencyKey`；适配层 `stop 取消回合并回 taskVersion` |
| AC-4 `VERSION_CONFLICT` → 提示刷新 | 单测通过；真机待验 | `HostApiTest.taskActionVersionConflictIsMapped`；适配层 `版本不一致 → 409 VERSION_CONFLICT`（含 `currentVersion`） |
| AC-5 审批拒绝必须填理由；请求带 reason/expectedVersion/幂等键 | 单测通过；真机待验（宿主无审批源） | `HostApiTest.approvalDecisionCarriesReasonExpectedVersionAndKey` |
| AC-6 能力不可用 → 按钮置灰显示原因，不发请求 | 代码实现；真机待验 | `AuraLinkViewModel` 能力门禁；适配层 `/meta` 仅在有 `sessionController` 时把 `dispatch` 标 ready/writable |
| AC-7 编译、单测、APK 通过 | 通过 | 见下方本地验证证据 |
| AC-8 适配层写端点可端到端 | 适配层单测通过；真实宿主待验（需装插件） | `adapters/auralink-host-adapter/test/adapter.test.mjs` 24/24 |

## 本地验证证据（2026-12-21）

- JVM 单测：**23/23**（HostUrlTest 4 + HostApiTest 19），`--rerun-tasks` 全量重跑，41 个任务 executed，BUILD SUCCESSFUL 53s
- Node 测试：契约 **21/21** + 适配层 **24/24** = 45/45
- APK：`/sdcard/dsh/dist/aura-link-0.3.0-debug.apk`
  - 10,152,623 字节
  - sha256 `820e2b6b445eac765a55dcaed0c2d67bfa3ba4fec404c9de50ef3229ef7c851e`
  - versionCode 3 / versionName `0.3.0`（debug 后缀 `-debug`）
- 真机安装仍未完成（Shizuku 未启动、白名单为空）→ AC-1…AC-6 的「真机」列保持未验证

## 与 SPEC 的偏差（须记入下次评审）

1. **事件通道**：SPEC 未包含 WebSocket；方案文档中的「WebSocket 实时推送」按 ADR 0004 改为游标 `GET /events`，本版未实现该端点，UI 只提供刷新入口。
2. **`expectedVersion` 来源**：App 当前发 0（详情未暴露版本），适配层把 0 视为「无版本期望」；真实版本校验要等契约/TaskDetail 增补 `version`。
3. **审批**：宿主侧无审批数据源，App 的同意/拒绝只在契约与单测层验证，真机分支为「能力不可用」。
