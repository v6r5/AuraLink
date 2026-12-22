# AuraLink · 宿主适配层 API 设计（host-adapter/v1）

> 事实来源：`contract-v1/host-adapter-contract.v1.json`（v1.0，frozen 2026-12-21）与 `adapters/auralink-host-adapter/lib/handler.js`。适配层实现 v0.3：47 个契约端点已接线 6 个，其余按契约降级，不返回假数据。

## 1. 契约总则

| 项 | 约定 |
| --- | --- |
| 路径前缀 | 全部端点位于 `/host-adapter/v1`；前缀外路径返回 404 `NOT_FOUND` |
| 鉴权 | `Authorization: Bearer <token>`；token 作用域 `read`/`write`，用 read 令牌调写端点 → 403 `FORBIDDEN` |
| 版本协商 | 请求带 `X-Contract-Version: <major>.<minor>`（须匹配 `^\d+\.\d+$`），响应头回写同名头；缺头/格式错 → 400 `VALIDATION_FAILED`，主版本 ≠ 1 → 400 `VERSION_UNSUPPORTED`，同 major 任意 minor 可通信；实现顺序为先鉴权再协商版本 |
| 成功外壳 | `{hostId, schemaVersion, generatedAt, availability, data}`，`schemaVersion` 形如 `1.0` |
| availability | `{status, reasons, source, checkedAt}`；`status=ready\|partial\|unavailable` |
| 错误外壳 | `{hostId, schemaVersion, generatedAt, error{code, message, retryable, details?}}`，错误响应不带 `data` |
| 可用性语义 | `ready`→`data` 非 null；`partial`→`data` 非 null 且 `reasons` ≥ 1；`unavailable`→`data=null` 且 `reasons` ≥ 1 |

### 错误码

| code | HTTP | retryable | 含义 |
| --- | --- | --- | --- |
| `UNAUTHENTICATED` | 401 | 否 | 缺少或无效的设备 token |
| `FORBIDDEN` | 403 | 否 | token 作用域不足，或访问越出允许根 |
| `NOT_FOUND` | 404 | 否 | 资源、端点或操作回执不存在 |
| `VALIDATION_FAILED` | 400 | 否 | 缺字段、格式错误或版本头缺失（`details.reason` 细分） |
| `UNSUPPORTED_FIELD` | 400 | 否 | 请求含宿主未受理的字段（如协作模式/预算/审批） |
| `VERSION_UNSUPPORTED` | 400 | 否 | `X-Contract-Version` 主版本与 `/v1` 不匹配 |
| `CONFLICT` | 409 | 否 | 版本冲突、状态不允许或幂等键复用（`details.reason` 细分） |
| `CAPABILITY_UNAVAILABLE` | 503 | 否 | 能力在 `/meta` 中为 unavailable（`details.reason` 取能力原因码） |
| `UPSTREAM_UNAVAILABLE` | 502 | 是 | 宿主或下游服务暂时不可达 |
| `RATE_LIMITED` | 429 | 是 | 超过限流，可带 `Retry-After` |
| `INTERNAL` | 500 | 是 | 适配层内部错误，不得返回半截成功数据 |

`details.reason` 有两类取法：细分原因码（`VERSION_CONFLICT`、`IDEMPOTENCY_KEY_REUSED`、`INVALID_CURSOR` 等）与能力原因码（`NO_PROVIDER`/`NOT_INSTALLED`/`AUTH_REQUIRED`/`UPSTREAM_ERROR`/`UNSUPPORTED`/`BLOCKED`）。

## 2. 写语义

| 规则 | 行为 |
| --- | --- |
| 强制幂等 | 所有 `writable=true` 的 POST/PUT 必须带 `Idempotency-Key`；`POST /tasks/{id}/dag/validate` 是只读预检，豁免 |
| 缺键 | 400 `VALIDATION_FAILED` + `details.reason=IDEMPOTENCY_KEY_REQUIRED` |
| 重放 | 同键 + 同端点 + 同体（24h 内）→ 返回首次响应，并带响应头 `Idempotency-Replayed: true` |
| 复用 | 同键 + 异体或异端点 → 409 `CONFLICT` + `details.reason=IDEMPOTENCY_KEY_REUSED` |
| 期望版本 | 改变已存在对象的写操作必须带 `expectedVersion`；缺 → 400 `VALIDATION_FAILED` + `EXPECTED_VERSION_REQUIRED` |
| 版本冲突 | `expectedVersion` 不一致 → 409 `CONFLICT` + `details.reason=VERSION_CONFLICT`（实现另回 `details.currentVersion`） |

幂等指纹 = 规范化 JSON（键序无关）的 sha256；实现侧回执只存进程内存（上限 500 条），重启即失效，24h 窗口是「尽力而为」，契约未要求持久回执表。

## 3. 能力探测

`GET /meta` 是能力唯一真相源：`data.capabilities` 逐项给 `{status, writable, source, reasons, checkedAt}`，`vibecoding` 另有 `subcapabilities`。

| `/meta` 返回 | App 侧处理 |
| --- | --- |
| `status=ready` | 正常渲染，按 `writable` 决定是否显示写入口 |
| `status=partial` | 渲染并标出原因；块级可用性看 `data` 内块对象 |
| `status=unavailable` | 入口置灰/隐藏并显示 `reasons`，不得回退到假数据 |

实现现状：适配层只输出 `ready`/`unavailable`；`tasks`（需 `sessionQuery`）、`events`（同源派生）就绪；`dispatch` 与 `tasks` 写侧依赖 `sessionController`；`approvals` 需注入 `approvalProvider`，否则 `unavailable` + `NO_PROVIDER`。

## 4. 端点分组（契约 47 个 + v1.1 提案 1 个）

组名只在组内首行标出，后续行留空；五组依次为 system 3、inbox-tasks 13、models-readonly 10、content-files 11、vibecoding 10（其 `workflow.blocks` 子能力恒不可用且无端点承载）。

| 组 | method path | capability | authScope | writable | 幂等 | 期望版本 | App 已接 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| system | `GET /meta` | — | read | 否 | — | — | 是 |
|  | `GET /health` | — | read | 否 | — | — | 是 |
|  | `GET /operations/{operationId}` | — | read | 否 | — | — | 否 |
| inbox-tasks | `GET /inbox` | inbox | read | 否 | — | — | 否 |
|  | `GET /tasks` | tasks | read | 否 | — | — | 是 |
|  | `GET /tasks/{taskId}` | tasks | read | 否 | — | — | 是 |
|  | `POST /tasks/{taskId}/actions` | tasks | write | 是 | 必 | 必 | 是 |
|  | `POST /tasks/{taskId}/messages` | tasks（v1.1 提案） | write | 是 | 必 | — | 是 |
|  | `GET /agents` | agents | read | 否 | — | — | 否 |
|  | `GET /projects` | projects | read | 否 | — | — | 否 |
|  | `POST /dispatch` | dispatch | write | 是 | 必 | — | 是 |
|  | `GET /tasks/{taskId}/dag` | dag | read | 否 | — | — | 否 |
|  | `POST /tasks/{taskId}/dag/validate` | dag | read | 否 | — | — | 否 |
|  | `PUT /tasks/{taskId}/dag` | dag | write | 是 | 必 | 必 | 否 |
|  | `GET /approvals` | approvals | read | 否 | — | — | 否 |
|  | `GET /approvals/{approvalId}` | approvals | read | 否 | — | — | 否 |
|  | `POST /approvals/{approvalId}/decision` | approvals | write | 是 | 必 | 必 | 是 |
| models-readonly | `GET /providers` | providers | read | 否 | — | — | 否 |
|  | `GET /models` | models | read | 否 | — | — | 否 |
|  | `GET /model-selection` | model-selection | read | 否 | — | — | 否 |
|  | `PUT /model-selection` | model-selection | write | 是 | 必 | 必 | 否 |
|  | `GET /memory` | memory | read | 否 | — | — | 否 |
|  | `GET /usage` | usage | read | 否 | — | — | 否 |
|  | `GET /persona` | persona | read | 否 | — | — | 否 |
|  | `GET /emotion` | emotion | read | 否 | — | — | 否 |
|  | `GET /web/status` | web-search | read | 否 | — | — | 否 |
|  | `GET /learning/proposals` | learning | read | 否 | — | — | 否 |
| content-files | `GET /writing/templates` | writing | read | 否 | — | — | 否 |
|  | `GET /writing/artifacts` | writing | read | 否 | — | — | 否 |
|  | `GET /writing/artifacts/{artifactId}` | writing | read | 否 | — | — | 否 |
|  | `GET /library/items` | library | read | 否 | — | — | 否 |
|  | `GET /library/items/{itemId}` | library | read | 否 | — | — | 否 |
|  | `GET /files/list` | files | read | 否 | — | — | 否 |
|  | `GET /files/content` | files | read | 否 | — | — | 否 |
|  | `GET /files/raw` | files | read | 否 | — | — | 否 |
|  | `GET /maintenance` | maintenance | read | 否 | — | — | 否 |
|  | `GET /maintenance/backups` | maintenance | read | 否 | — | — | 否 |
|  | `GET /events` | events | read | 否 | — | — | 是 |
| vibecoding | `GET /vibecoding/workflow/templates` | vibecoding / workflow.templates | read | 否 | — | — | 否 |
|  | `POST /vibecoding/workflow/projects` | vibecoding / workflow.projects | write | 是 | 必 | — | 否 |
|  | `GET /vibecoding/workflow/projects` | vibecoding / workflow.projects | read | 否 | — | — | 否 |
|  | `GET /vibecoding/workflow/projects/{projectId}` | vibecoding / workflow.projects | read | 否 | — | — | 否 |
|  | `POST /vibecoding/workflow/projects/{projectId}/actions` | vibecoding / workflow.projects | write | 是 | 必 | 必 | 否 |
|  | `POST /vibecoding/workflow/projects/{projectId}/steps/{stepId}/actions` | vibecoding / workflow.dispatch | write | 是 | 必 | 必 | 否 |
|  | `POST /vibecoding/workflow/projects/{projectId}/steps/{stepId}/gate` | vibecoding / workflow.gates | write | 是 | 必 | 必 | 否 |
|  | `GET /vibecoding/workflow/projects/{projectId}/artifacts` | vibecoding / workflow.artifacts | read | 否 | — | — | 否 |
|  | `GET /vibecoding/workflow/artifacts/{artifactId}` | vibecoding / workflow.artifacts | read | 否 | — | — | 否 |
|  | `GET /vibecoding/workflow/events` | vibecoding / workflow.events | read | 否 | — | — | 否 |

## 5. 事件通道

`GET /events?cursor=&limit=` → `data{events:[{id, type, at, payload}], nextCursor, gap}`。`gap=true` 表示游标断档，App 必须全量重取，不得当作「无事件」。v1 **不做 WebSocket、不做后台周期轮询**（ADR 0004）：只在页面可见时前台拉一次增量并保留显式刷新入口。实现现状（v0.7）：适配层由会话快照差分产出事件，`sessionQuery` 可用即声明 `events` ready；无 `sessionQuery` 时 503 `CAPABILITY_UNAVAILABLE` + `UNSUPPORTED`。App 侧只在连接建立与前台探活成功时拉取，`gap` 时全量重取。

## 6. 适配层映射（据 `handler.js` 实况）

| App 概念 | 宿主对象 | 实现细节 |
| --- | --- | --- |
| Task | DSH Session | `id` = `sessionId`；`status` = `live`/`persisted`（由 `record.live` 决定） |
| `GET /tasks` 分页 | — | 游标格式 `offset:N`；`limit` 默认 50、上限 100；非法游标 → 400 `VALIDATION_FAILED` + `INVALID_CURSOR` |
| `GET /tasks` 过滤 | — | `status` 过滤 `live/persisted`；`projectId` 匹配 `header.cwd`；`agentId` 未支持 → 400 `VALIDATION_FAILED` |
| `GET /tasks/{id}` messages | `sessionQuery.readSurface` | 取最近 50 条 `user/message`、`assistant/message`，映射为 `{id, title(截断 200 字), subtitle}` |
| 详情其余块 | — | `overview` ready；`subtasks`、`outputs` 标 unavailable + `UNSUPPORTED`、`items=null`；整体 `availability=partial` |
| `POST /dispatch` | `sessionController.create()` + `prompt(mode='queue')` | 字段仅 `goal`（必填 ≤2000）、`cwd`、`agentPreset`、`title`；其它字段 → 400 `UNSUPPORTED_FIELD`；成功 201 `{taskId}` |
| `POST /tasks/{id}/actions` | `sessionController.cancel()` | 只实现 `stop`；`pause`/`resume` → 503 `CAPABILITY_UNAVAILABLE` + `UNSUPPORTED`；成功 200 `{taskId, action:'stop', status:'stopped', taskVersion}` |
| `POST /tasks/{id}/messages` | `sessionController.prompt()` | 字段仅 `text`(1–4000)、`mode`(queue/steer)；同键同体不重复投递 |
| `GET /events` | `sessionQuery.listSessions` 快照差分 | 新增 `task.created`、状态变化 `task.updated`（带 `previousStatus`）、消失 `task.removed`；`ev:<seq>` 游标、limit 50/100、内存 500 条、断档 `gap` |
| `GET/POST /approvals*` | `approvalProvider`（`list`/`get`/`decide`） | 未注入 → 503 `NO_PROVIDER`；决定需 write + 幂等键 + `expectedVersion`，版本冲突 409 |
| `taskVersion` | `sessionController.state().cursor` | DSH 事件序号；`expectedVersion=0` 视为「无版本期望」，跳过冲突校验 |

建会话成功但 `prompt` 抛错 → 502 `UPSTREAM_UNAVAILABLE`，`details.taskId` 回填且**不写幂等回执**。`TaskSummary` 字段集合契约未逐项定义，实现当前只产出 `id/title/status/projectId/updatedAt`。

## 7. 未实现端点

除 §4 标「App 已接」的 6 个外，其余 41 个一律 503 `CAPABILITY_UNAVAILABLE` + `details.reason=UNSUPPORTED`，并在 `/meta` 中标记 `unavailable`。**不得返回假数据**：不用空列表冒充「没有数据」、不用 0 冒充真实值、不在 App 侧本地代执行写操作。

## 8. 扩展建议（需契约 minor）

| 建议 | 为什么现在做不到 |
| --- | --- |
| `POST /pairing/code`、`POST /pairing/redeem` | 契约只定义了设备 token 与作用域，未定义配对码的签发/兑换语义，App 只能手工粘贴 token |
| `POST /maintenance/backups`（触发/恢复） | 契约把 `maintenance` 定为只读，`/maintenance/backups` 只有列表，缺触发、恢复与二次确认的状态机 |
| `POST /maintenance/preflight`（更新预检） | 契约无更新预检端点，App 升级前无法在宿主侧校验适配层与内核版本兼容性 |
| token `expiresAt`/`lastActiveAt`、`GET /audit` | 契约未定义 token 有效期、最后活跃时间与审计流，泄漏的 token 无法回收也无法追责 |

## 9. 接口示例

```bash
BASE=http://127.0.0.1:<port>/host-adapter/v1   # 端口与挂载点由宿主决定，契约未定义
TOKEN=<设备 token>
```

```bash
# 能力探测 GET /meta → 200，data.capabilities
curl -sS "$BASE/meta" \
  -H "Authorization: Bearer $TOKEN" \
  -H "X-Contract-Version: 1.0"
```

```bash
# 派活 POST /dispatch → 201，data{taskId}
curl -sS -X POST "$BASE/dispatch" \
  -H "Authorization: Bearer $TOKEN" \
  -H "X-Contract-Version: 1.0" \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: 7f3c1c9e-0001" \
  -d '{"goal":"把 docs/API-DESIGN.md 校对一遍","cwd":"/sdcard/dsh","title":"API 校对"}'
```

```bash
# 停止任务 POST /tasks/{taskId}/actions → 200，data{taskId, action, status, taskVersion}
curl -sS -X POST "$BASE/tasks/$TASK_ID/actions" \
  -H "Authorization: Bearer $TOKEN" \
  -H "X-Contract-Version: 1.0" \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: 7f3c1c9e-0002" \
  -d '{"action":"stop","expectedVersion":12}'   # pause/resume → 503 UNSUPPORTED
```
