# Acceptance v0.7（事件流增量刷新 / 审批提供方接线）

> 2026-12-22 · 真机项未验证前写「未验证」。

| AC | 状态 | 证据 |
| --- | --- | --- |
| AC-1 首调建基线、后续增量、游标前进 | 通过 | `adapter.test.mjs`「GET /events：首调建基线，之后按快照差分给增量」 |
| AC-2 去重、最新在前、上限 100 | 通过 | `EventFeedTest`：`incrementalPageMergesNewestFirstAndDropsRepeats`、`recentListIsCappedAtMax` |
| AC-3 `gap` 作废游标、保留已显示事件、全量重取 | 代码实现；真机未验证 | `EventFeedTest.gapVoidsCursorButKeepsVisibleEvents` + `AuraLinkViewModel.pullEvents`（审计 `events_gap` → `loadTasks`） |
| AC-4 失败不回退游标 | 通过 | `EventFeedTest.failureKeepsCursorSoNothingIsRefetched` |
| AC-5 非法 `cursor` / `limit` → 400 带原因码 | 通过 | 适配层「GET /events」用例（`INVALID_CURSOR` / `INVALID_LIMIT`） |
| AC-6 能力门禁不伪造活动 | 通过 | `/meta` 断言 `events` 仅在 `sessionQuery` 时 `ready`；`pullEvents()` 先判连接/离线/能力 |
| AC-7 审批未注入 → 503 `NO_PROVIDER` | 通过 | 适配层「审批：队列/详情可读，缺提供方时 503 NO_PROVIDER」 |
| AC-8 审批决定校验与重放 | 通过 | 适配层「审批决定：作用域/幂等键/必填校验/版本冲突/成功后重放」 |
| AC-9 契约文件未改动 | 通过 | 复用契约既有 `GET /events` 与 `/approvals*`，`contract-v1` 无 diff |
| AC-10 构建与产物 | 通过 | `--rerun-tasks` BUILD SUCCESSFUL 36s（41 任务全部 executed）；JVM 36/36、契约 21/21、适配层 29/29；APK 0.7.0-debug（10,218,143 B，sha256 `154a23eb…b77d`） |
