# v0.17 反馈域 · 并行工作流接口契约（冻结，供 4 工作流对齐）

> 目的：让 4 条按“文件归属”拆分的工作流**不必改同一文件**即可并行。契约 JSON 冻结，全部 adapter-first（只增不改）。命名以下为准，禁止自行改名。
> 仓库：`/root/工作台app开发/AuraLink`（cwd 为其父目录时用 `AuraLink/...` 前缀）。

## 0. 范围与阻塞

- 本批 4 项：① FB-003 详情 UI ② FB-007 附件上传（数据+VM；文件选择 UI 后置）③ 诊断包导出 ④ APPR-FB 审批。
- **④ APPR-FB 审批 = 阻塞**：需审批域新增 `resource=feedback` 类型（属审批域契约，超出本批文件边界），本批不实现，仅标注。

## 1. 适配层（W1 拥有文件）

文件仅：`adapters/auralink-host-adapter/lib/handler.js`、`index.js`、`adapters/auralink-host-adapter/test/feedback-extra.test.mjs`。

新增端点（均 adapter-first，缺 provider→503 `CAPABILITY_UNAVAILABLE`+`reason:NO_PROVIDER`；写端点需 write 作用域 + `Idempotency-Key`，幂等重放）：
- `POST /feedback/attachments`：body `{ticketId, fileName, size, sha256}`；必填 ticketId/fileName、size>0、sha256 长度 64；provider `feedbackProvider.attach(input)`→`{attachmentId}`；返回 201 `{attachmentId}`。
- `POST /diagnostics/export`：body `{scope}`；scope 必填（如 `feedback`）；provider `diagnosticsProvider.export({scope})`→`{exportId}`；返回 201 `{exportId}`。
- GET `/feedback/tickets/{id}` 已存在，勿重做。

## 2. 数据层（W2 拥有文件）

文件仅：`app/src/main/java/dev/auralink/data/HostApi.kt`、`app/src/test/java/dev/auralink/data/FeedbackExtraTest.kt`。

追加 DTO / 函数（名字固定）：
- `data class AttachmentResult(val attachmentId: String)`
- `data class DiagnosticsExportResult(val exportId: String, val status: String? = null)`
- `fun uploadFeedbackAttachment(ticketId: String, fileName: String, size: Long, sha256: String, idempotencyKey: String): ApiResult<AttachmentResult>` → POST `/feedback/attachments`，解析 `attachmentId`。
- `fun exportDiagnostics(scope: String, idempotencyKey: String): ApiResult<DiagnosticsExportResult>` → POST `/diagnostics/export`，解析 `exportId`/`status`。
- 复用既有 `post(...)` 私有助手（参考 `submitFeedback`）。纯解析若可抽函数则加 `internal fun parseAttachmentResult/parseDiagnosticsExport` 并测。

## 3. ViewModel（W3 拥有文件）

文件仅：`app/src/main/java/dev/auralink/ui/AuraLinkViewModel.kt`。

- `UiState` 追加：`val feedbackDetail: LoadState<FeedbackDetail?> = LoadState.Idle`、`val feedbackAttachMessage: String? = null`、`val diagnosticsExportMessage: String? = null`。
- `import dev.auralink.data.FeedbackDetail`（已存在该 DTO）。
- 方法：
  - `fun loadFeedbackDetail(id: String)`：能力门禁 `feedback`；`fetchFeedbackDetail(id)`；写 `feedbackDetail`。
  - `fun uploadAttachment(ticketId: String, fileName: String, size: Long, sha256: String)`：能力门禁；VM 内生成幂等键；`uploadFeedbackAttachment(...)`；成功 `feedbackAttachMessage="已上传：<id>"`，失败写错误。
  - `fun exportDiagnostics(scope: String)`：同上，`exportDiagnostics(...)`；成功 `diagnosticsExportMessage="已导出：<id>"`。
- 复用 `newIdempotencyKey(kind)`、`capabilityFailure`。

## 4. Compose UI（W4 拥有文件）

文件仅：`app/src/main/java/dev/auralink/ui/HomeScreen.kt`、`app/src/main/java/dev/auralink/MainActivity.kt`。

- 依赖 W2/W3 名字（见上）。MineTab「反馈」卡内：
  - 点击反馈条目 → 调 `onOpenFeedbackDetail(id)`；展示 `feedbackDetail`（Dialog：标题/类型/状态/严重度/描述，四态）。
  - 「导出诊断」按钮 → `onExportDiagnostics("feedback")`；显示 `diagnosticsExportMessage`。
  - 附件上传：本批仅展示按钮占位并 disabled（说明“文件选择后续”），不接 SAF。
- 线程：MainActivity 传 `onOpenFeedbackDetail=viewModel::loadFeedbackDetail`、`onExportDiagnostics=viewModel::exportDiagnostics`；HomeScreen→ConnectedContent→MineTab 新增对应参数与 `feedbackDetail`/`feedbackAttachMessage`/`diagnosticsExportMessage`。

## 5. 纪律

- **只改自己文件**；不要动别的工作流文件；不要改契约 JSON；不要 git commit（主控统一集成提交）。
- Kotlin 工作流：不要跑 gradle（跨层依赖未齐会假失败）；只保证语法/命名对齐契约。W1 可跑 `node --test adapters/auralink-host-adapter/test/*.test.mjs`。
- 主控最后统一：adapter 测试 + JVM 单测 + assembleDebug 集成验证；冲突无法合并者标注不合并。
