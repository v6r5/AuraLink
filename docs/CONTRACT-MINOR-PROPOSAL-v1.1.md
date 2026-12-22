# 契约 minor 提案 v1.1（D 类域接入前置）

> 2026-12-22 · 由 `docs/GAP-vs-page-spec.md` 导出。用途：把「97 页规格里依赖**契约 v1 没有的端点**」的域，收拢成一份**纯加法**的契约 minor 提案。
> 边界：契约 JSON 是冻结真源，**不手改**；本提案仅列出需新增的端点/字段，待用户批准后再走版本流程（minor=只增不改，1.x 兼容）。

## 1. 原则

- 只做**加法**：新增端点/字段，不改既有语义；App 1.x ↔ 契约 major 1 不变。
- 每端点沿用既有 envelope（`data`/`availability`）与错误码表（`CAPABILITY_UNAVAILABLE`/`VALIDATION_FAILED`/`CONFLICT` 等）。
- 写端点必须带 `Idempotency-Key` + `expectedVersion`，与 v0.3 写路径一致。
- 能力缺失一律 503 + `details.reason`，App 置灰不伪造。

## 2. 需新增端点（按域，附对应页面）

| 域 | 端点（方法 路径） | 页面 | 备注 |
| --- | --- | --- | --- |
| 对话 | `GET /chats`、`GET /chats/{id}/messages`、`POST /chats/{id}/messages`、`POST /chats/{id}/stream`、`GET/PUT /chats/{id}/settings`、`GET /chats/search`、`POST /chats/{id}/export`、`GET /references/search` | CHAT-001..007 | 最大缺口；先只读 `GET /chats`+messages，再写/流式/导出 |
| 通知 | `GET /notifications`、`POST /notifications/read-all`、`GET /notifications/{id}`、`GET/PUT /notification-settings` | NOTI-001..003、SET-007 | — |
| 知识库 | `GET /knowledge-bases`、`/knowledge-bases/{id}`、`/documents`、`/documents/{id}/content`、`/uploads`、`/documents/{id}/reindex`、`/search-test` | KB-001..007 | 体量大，单列里程碑 |
| 记忆写 | `PUT /memories/{id}`、`POST /memories/{id}/merge`、`POST /memories/search-test`、`POST /memories/import`、`GET/PUT /memory-policies` | MEM-004..007 | 写入安全另立 ADR |
| 文件根 | **`/meta` 增 `files.roots[]`（宿主声明允许根）** | FILE-001..002 | 当前 `GET /files/list` 需 root 但无来源，此一处即可解锁 v0.13 最后一项 |
| 文件扩展 | `GET /files/{id}/versions`、`POST /files/{id}/rollback`、`POST /files/{id}/share`、`DELETE /shares/{id}`、`GET /storage/summary`、`POST /storage/cleanup` | FILE-003..005 | — |
| 智能体详情 | `GET /agents/{id}`、`GET /agents/{id}/permissions`、`/stats`、`/runs`、`PUT /agents/{id}/config`、`/agent-templates`、`POST /agents` | AGENT-002..007 | 列表 `/agents` 已有 |
| 项目 | `GET /projects/{id}/summary`、`/members`、`/settings` | PROJ-002..004 | 列表 `/projects` 已有 |
| 审批策略 | `GET/PUT /approval-policies` | APPR-003 | — |
| 桌宠 | `GET /pet/state`、`/characters`、`/resources`、`/animations`、`GET/PUT /pet/settings`、`WS /pet/events` | PET-001..006 | 现仅有 `/persona`、`/emotion` 只读 |
| 安全 | `GET /security/summary`、`/security/alerts`、`/audit/events`、`/permissions`、`/credentials`、`/auth/sessions` | SEC-001..006、SEC-003 | — |
| 诊断 | `GET /diagnostics/health`、`POST /diagnostics/network`、`POST /diagnostics/crashes`、`POST /diagnostics/export`、`GET /app/version`、`/sync/queue`、`POST /sync/retry`、`POST /sync/discard` | AUDIT-001..007 | 部分可纯本地做（当前已做简化版） |
| 备份迁移 | `POST /backups`、`GET /backups`、`POST /backups/{id}/restore`、`POST /exports`、`POST /imports`、`POST /migrations/*` | DATA-001..005 | 现仅 `GET /maintenance/backups` 只读 |
| 设置 | `GET/PUT /settings/defaults`、`/network-settings`、`/privacy-settings`、`/settings/region` | SET-003..007 | — |

## 3. 最小解锁顺序（推荐）

1. **`/meta.files.roots`**：一处字段，立即解锁 FILE-001/002（v0.13 收尾）。
2. **`/chats` 只读**：解锁对话列表+详情只读（CHAT-001/002 只读态）。
3. **`/notifications` 只读**：解锁通知中心。
4. 其余按域独立里程碑。

## 4. 需用户拍板（材料性公共接口，不可逆性低但属 API 面）

- 是否批准上述**加法式**契约 minor v1.1；批准后先落第 1、2 条再逐步展开。
- 对话域是否允许 `POST /chats/{id}/stream`（SSE/WS 流式）——涉及实时通道选型（对齐 ADR 0004）。

> 未批准前，App 侧对应入口按能力缺失置灰，不伪造；本提案不代表已改契约。

## 5. 决策记录

- **2026-12-23**：用户批准契约 minor v1.1（纯加法）。IA 定为**保留 3 Tab + 扩展**，不重写导航。
- **已落地（适配层先行、待契约 JSON 收编）**：`GET /chats` 只读（对话列表）。App「收件箱」顶「对话（只读）」区。
- **待落地**：`/meta.files.roots`（解锁 FILE-001/002）、`/chats/{id}/messages`（CHAT-002 详情）、契约 JSON 正式收编 v1.1。

