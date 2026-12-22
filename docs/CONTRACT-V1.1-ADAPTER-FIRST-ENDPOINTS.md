# 契约 v1.1 收编附件：Adapter-First 端点清单（待批并入）

> 状态：**待批并入**。以下端点已在 `adapters/auralink-host-adapter` **先行实现并通过测试**，但尚未写入冻结的 `contract-v1/host-adapter-contract.v1.json`（未改 1.0，未升版本）。用户批准后按「只增不改」并入 v1.1。核实时间 2026-12-23，行号指 `adapters/auralink-host-adapter/lib/handler.js`。

## 1. 只读投影（readonlyRoutes 表，path:行）
| 方法 | 路径 | 返回 | 定义行 | App 消费 |
| --- | --- | --- | --- | --- |
| GET | `/chats` | `{items:[Chat]}` | :1601 | 收件箱「对话（只读）」 |
| GET | `/feedback/tickets` | `{items:[Ticket]}` | :1608 | 我的「反馈」列表 |
| GET | `/notifications` | `{items:[Notification]}` | :1615 | 我的「通知（只读）」 |
| GET | `/knowledge-bases` | `{items:[KnowledgeBase]}` | :1622 | 我的「知识库（只读）」 |

## 2. 详情 / 写端点（bespoke 路由）
| 方法 | 路径 | 返回 | 定义 | App 消费 |
| --- | --- | --- | --- | --- |
| GET | `/feedback/tickets/{id}` | `{id,title,type,status,severity,description,updatedAt}` | :1999 | 反馈详情 Dialog |
| POST | `/feedback/tickets` | `{id,status?}`（201，幂等） | :1928 | 新建反馈 |
| POST | `/feedback/tickets/{id}/comments` | `{commentId}`（201，幂等） | :1933 | 详情「补充评论」 |
| POST | `/feedback/attachments` | `{attachmentId}`（201，幂等） | :1937 | 附件上传（UI 占位） |
| POST | `/diagnostics/export` | `{exportId,status?}`（201，幂等） | :1940 | 「导出诊断」 |
| GET | `/knowledge-bases/{id}` | `{id,name,description,documents,chunks,updatedAt}` | :2007 | 知识库详情 Dialog |

## 3. 字段新增（`/meta`）
| 字段 | 说明 | 定义 |
| --- | --- | --- |
| `meta.files.roots: string[]` | 宿主声明允许的文件根（无则空数组，不伪造） | handler `/meta` 响应 |

## 4. 能力键新增（adapter-first，缺 provider → 503 `CAPABILITY_UNAVAILABLE` + `reason:NO_PROVIDER`）
- `chats` / `feedback` / `notifications` / `knowledge`（这些键不在冻结 capabilities 表，adapter-first 恒在 `/meta.capabilities` 发出，缺 provider=unavailable）。

## 5. 并入 v1.1 的方式（只增不改）
- 在 `endpoints[]` 追加上表 10 条；`capabilities` 追加 4 键；`/meta` success 说明追加 `files.roots`。
- 契约测试补：新端点 envelope/错误态校验（基线与写语义沿用现表）。
- `version 1.0 → 1.1`、`status` 由 frozen 进 `frozen(1.1)`；`versionLock.allowedAdapterChanges` 已含 `minor-additive`。
- 不动既有 47 条端点与既有字段语义。

## 6. 待批
- 是否批准按上表并入契约 v1.1？（是 → 我改 contract JSON + 补契约测试 + 升版本；否 → 维持 adapter-first 现状）
