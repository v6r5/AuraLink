# SPEC v0.8 — 审批队列（只读列表 + 决定）

> 状态：已实现 · 2026-12-22 · 依据 v0.7 真机冒烟结果「审批队列不可用（NO_PROVIDER）」
> 契约依据：`GET /approvals`、`GET /approvals/{id}`、`POST /approvals/{id}/decision`（均已在契约 v1.0 定义，**不改契约**）

## 1. 现状与问题

- 适配层 `lib/handler.js` 要求 `services.approvalProvider` 同时具备 `list/get/decide` 才把 `approvals` 标为 `ready`；宿主插件 `index.js` 未注入，故 `/meta` 恒为 `unavailable` + `NO_PROVIDER`。
- 契约假宿主 `contract-v1/lib/mock-host.mjs` 对 `GET /approvals` 固定返回 503；契约测试据此断言，**默认行为必须保持不变**。
- App 仅有「审批决定」写入口（`HostApi.approvalDecision`），**没有队列读取与列表页**，所以即使宿主有数据也无处展示。

## 2. 功能需求

| 编号 | 需求 |
| --- | --- |
| FR-1 | 收件箱 Tab 顶部新增「待审批」区：`approvals` 能力为 `ready` 时才请求 `GET /approvals` |
| FR-2 | 能力不可用时显示原因码（如 `NO_PROVIDER`），**不得用空列表冒充**「没有待审批」 |
| FR-3 | 列表项展示 `title`、`taskId`、`status`、`createdAt`、`version`；点选展开决定操作 |
| FR-4 | 同意/拒绝走 `POST /approvals/{id}/decision`，必带 `Idempotency-Key` 与 `expectedVersion`；拒绝必填理由（≤1000 字） |
| FR-5 | `409 VERSION_CONFLICT` → 提示刷新并重取队列；`409 ACTION_NOT_ALLOWED` → 说明已被处理并重取；`503 NO_PROVIDER` → 保持不可用态 |
| FR-6 | 网络不可达 → 复用本地 `outbox` 入队（幂等键复用），UI 明示「已入队，未生效」 |
| FR-7 | 决定成功后重取队列（不做乐观删除）；空列表仅在 `availability=ready` 时显示「没有待审批」 |

## 3. 宿主侧接线（不新增端点）

- `adapters/auralink-host-adapter/index.js`：尝试从 `ctx.get('approvalProvider')` 或 config 注入；取不到则保持现状（503 `NO_PROVIDER`），**不伪造队列**。
- `contract-v1/lib/mock-host.mjs`：新增**可选** `approvals` 参数（provider 注入时才启用），默认 `undefined` 保持 503，契约测试零改动。
- `tools/dev-mock-host.mjs`：新增 `--approvals` 开关，注入假 provider（2 条示例审批），供真机冒烟演示。

## 4. 验收

| 编号 | 断言 | 证据计划 |
| --- | --- | --- |
| AC-1 | 无 provider 时 `/approvals` 仍 503 `NO_PROVIDER`，`/meta` 标记 unavailable | 现有契约测试 21 条不变；适配层测试断言 |
| AC-2 | 注入 provider 后 `/meta` approvals=ready，`GET /approvals` 返回列表 | 新增适配层测试 + `npm test` |
| AC-3 | App 列表渲染与空态区分 | `HostApiTest` 新增 fetchApprovals 解析用例；界面人工核对 |
| AC-4 | 决定需幂等键与 expectedVersion，冲突 409、已处理 409 | 适配层测试（已有）+ 新增 mock-host 用例 |
| AC-5 | 离线入队与重放复用幂等键 | 复用 v0.6 outbox 测试；新增断言 |
| AC-6 | 全量构建与单测 | `tools/build-android-local.sh :app:testDebugUnitTest :app:assembleDebug --rerun-tasks` |

## 5. 范围外

- 审批策略（超时自动拒绝、批量审批）、通知推送、审批变更历史
- 契约 v1.1 新端点（如需宿主侧审批流，另立 minor）
