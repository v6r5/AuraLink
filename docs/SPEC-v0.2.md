# SPEC v0.2 — 只读投影：收件箱 + 任务

> 状态：实现中 · 2026-12-21 · 依据契约 v1（`/inbox`、`/tasks`、`/tasks/{taskId}`）；对应门禁 G5（只读投影不造假）

## 1. 目标

在 v0.1 连接基础上，把 **收件箱** 与 **任务** 两页做成真实只读投影：每块数据带来源与可用性，缺能力时显示原因，不显示假数据。不做任何写操作。

## 2. 功能需求（FR）

| 编号 | 需求 |
| --- | --- |
| FR-1 | 进入「收件箱」Tab 时请求 `GET /inbox`；渲染 `categories[]`（key、availability、items）与 `items[]`；分类不可用（`availability.status=unavailable` 或 `items=null`）时显示不可用与原因码，不显示空列表。 |
| FR-2 | 进入「任务」Tab 时请求 `GET /tasks`（不带筛选）；渲染 `items[]`（id / title / status / projectId / agentId / updatedAt / version 可用字段）与 `nextCursor`；`nextCursor` 非空时提供「加载更多」追加。 |
| FR-3 | 空列表只在 `availability.status=ready` 时显示「没有任务」；partial/unavailable 时显示状态与原因。 |
| FR-4 | 点击任务 → `GET /tasks/{taskId}`；展示 overview（title、status）与 messages / subtasks / outputs 三块；每块按自身 `availability` 显示：ready 显示 items，unavailable 显示原因，缺失 availability 显示「响应缺少 availability」。 |
| FR-5 | 能力门禁：`/meta` 中 `inbox`/`tasks` 能力不为 ready 时，不发对应请求，直接显示「能力不可用 + 原因码」。 |
| FR-6 | 失败（网络/401/403/404/5xx/协议错误）在对应 Tab 显示可读错误 + 重试；不清除连接，不影响其他 Tab。 |
| FR-7 | 刷新（顶栏）重新连接并重新加载当前 Tab；切换 Tab 时按需加载（已加载则不重复请求）。 |
| FR-8 | 任务详情页提供「返回」回到任务列表；详情失败可重试。 |
| FR-9 | 全程只发 GET；不提供派活/审批/任务动作等写路径。 |

## 3. 非功能需求（NFR）

- 解析容错：TaskSummary 字段契约未逐一列明，缺失字段用空值/不显示，不崩溃；未知字段忽略（同 major 加法兼容）。
- 不伪造：任何不可用/解析失败都落到可见的 Failed/不可用文案，不用 `[]`、`0` 冒充。
- URL 编解码：taskId 作为路径段做 encode（含 `/`、空格、中文）。
- 所有新请求沿用 v0.1 的 Bearer token、`X-Contract-Version`、超时与错误映射。
- 仅用现有依赖（OkHttp + org.json + Compose），不新增第三方库。

## 4. 契约缺口（记录，不改契约主版本）

1. `TaskSummary` 未定义具体字段（契约只写 `items:[TaskSummary]`）——App 按常见字段容错读取；建议契约 minor 补充。
2. `/inbox` 分类 key 的枚举未在契约中列全（文字写五类：等你看/待定/阻塞/失败/待审批；假宿主只出现 gate/approval/blocked）——App 对未知 key 原样显示。
3. 任务详情各块内 item 结构未定义——App 按 id/name/title/status 等常见字段容错展示。

## 5. 验收项（AC）

| 编号 | Given / When / Then | 证据 |
| --- | --- | --- |
| AC-1 | 假宿主 `/inbox` partial → 显示 gate 条目；approval 分类显示不可用 + `NO_PROVIDER` | `HostApiTest` + 真机截图 |
| AC-2 | `/tasks` 返回空且 ready → 显示「没有任务」；`nextCursor` 非空时出现「加载更多」并追加 | `HostApiTest` + 真机 |
| AC-3 | `/tasks` 返回 partial → 顶栏/列表显示 partial 与原因，不当作全量 | `HostApiTest` + 真机 |
| AC-4 | `/tasks/t2` partial → overview 与 outputs 显示；messages 显示 `NO_PROVIDER` | `HostApiTest` + 真机 |
| AC-5 | 任务不存在（404）→ 可读错误，不崩溃 | `HostApiTest` + 真机 |
| AC-6 | `/meta` 中 inbox 能力 unavailable → 不发 `/inbox`，显示原因 | 单元测试（解析层）+ 真机（适配层 v0.1 联调） |
| AC-7 | 全程只发 GET | 代码审查 + MockWebServer 记录请求方法 |
| AC-8 | `compileDebugKotlin`、单测、`assembleDebug` 通过 | 本地构建/CI |

## 6. 范围外

- 派活、任务动作、审批决定、DAG、vibecoding、记忆、桌宠、事件流。
- 收件箱/任务筛选、搜索、未读计数、通知。
- 适配层业务端点（宿主侧 `/inbox`、`/tasks` 真实数据映射另行排期）。
