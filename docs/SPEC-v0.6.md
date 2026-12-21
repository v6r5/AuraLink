# SPEC v0.6 — 自研对话面板（契约 minor 扩展）

> 状态：已实现 · 2026-12-22 · 依赖扩展端点 `POST /tasks/{taskId}/messages`（契约 v1.1 提案）

## 1. 目标

在原生壳里提供自己的对话入口：对**已存在**的任务（DSH 会话）追加一条消息，不必切到宿主 Web 页面。

## 2. 功能需求

| 编号 | 需求 |
| --- | --- |
| FR-1 | 任务详情底部提供「对话（自研面板）」：输入框（多行）+ 发送按钮，空文本不可发 |
| FR-2 | 发送 → `POST /tasks/{id}/messages`，带 `Idempotency-Key`；成功后重新拉取任务详情并显示「已发送」 |
| FR-3 | 失败显示 `displayMessage()`（含原因码）；失败保留同一个幂等键，便于重试 |
| FR-4 | 网络不可达 → 写入本地 `outbox` 并显示「已加入待发队列（未生效）」，**不显示成功** |
| FR-5 | 能力门禁：`tasks` 非 ready 或宿主 503 时如实报错，不伪造 |
| FR-6 | 切换任务/关闭详情时清空对话输入与回执 |

## 3. 适配层实现

- 路由 `POST /tasks/{id}/messages`，校验 write 作用域、幂等键、字段白名单（`text`/`mode`）、`text` 1–4000 字、任务存在性；
- 调 `sessionController.prompt({mode: 'queue'|'steer', content:[{type:'text'}]})`；
- 回执 `{taskId, accepted:true}`，幂等重放附 `Idempotency-Replayed: true`；
- 宿主无 `sessionController` → 503 `CAPABILITY_UNAVAILABLE` + `UNSUPPORTED`。

## 4. 验收

| 编号 | 断言 | 证据 |
| --- | --- | --- |
| AC-1 | 发送成功回执并可刷新 | 代码审查 + 真机待验 |
| AC-2 | 幂等重放不重复投递 | `adapter.test.mjs`「同键同体重放不重复投递」 |
| AC-3 | 缺 text / 缺键 / read token / 未知任务 分别 400/400/403/404 | `adapter.test.mjs` 第二条 |
| AC-4 | 网络失败入队且 UI 标「未生效」 | 代码审查（`AuraLinkViewModel.sendChat`） |
| AC-5 | 编译/单测/APK | JVM 27/27、契约 21/21、适配层 26/26；APK 0.6.0 |

## 5. 范围外

- 流式输出（需 `/events` 或 SSE，G-46）；
- 富文本/附件；
- 会话内多轮编辑、撤回。
