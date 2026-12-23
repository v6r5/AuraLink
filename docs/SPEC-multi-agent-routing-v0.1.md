# SPEC multi-agent-routing v0.1 — 控制台侧路由与审核策略

> 状态：判定层、FR-2、FR-5（数据层 + 派活表单 + VM 入口）已实现（`RequestRouter.kt`；`RequestRouterTest` 23 例，JVM 246/246 绿）；FR-3/FR-6 经代码核对已满足，无需改动；真机未验 · 2026-12-23 · 依据 `docs/MASTER-PLAN.md`、`contract-v1/host-adapter-contract.v1.json`（v1.0 frozen 2026-12-21）、ADR 0001/0002/0004
> 定位：本规格补的是「用户请求 → 用哪个契约端点 / 哪个能力 / 要不要人工确认」这一层判定。**不新建 agent 运行时、任务总线、记忆分层。**

## 0. 与外部方案文档的关系（废止声明）

依据《AuraLink 多智能体协同方案 v0.1》（附件，814 行）评审结论，以下章节**不采纳**，本规格取代其职责：

| 原文 | 处置 | 原因 |
| --- | --- | --- |
| §4 统一任务模型 / §4.1 任务状态机 | 废止 | 宿主已有 `GET /tasks`、`GET /tasks/{taskId}` 的 `overview/messages/subtasks/outputs`；本地再建状态机即双真源 |
| §5.2 消息总线 | 废止 | 任务/审批/事件已由 `/dispatch`、`/approvals`、ADR 0004 事件通道承载 |
| §6 记忆三层 `project/agents/general` | 废止 | 现网记忆由 `/memory`、`/memory-policies`、`/memories/{id}/merge` 管；另立分层破坏隔离 |
| §9.1 任务总览 | 废止 | 已由 `/inbox` 五类 + `/tasks` 状态分段实现 |
| §13 目录结构（`app/lib/**.dart`） | 废止 | 实际栈为 Kotlin/Compose + Node 适配层，无 Dart |
| §7.1 权限 L0–L4 表 | 保留意图，改映射 | 权威表示改为契约 `authScope`（read/write）+ `writable` + 审批，见 §4 |
| §3.3 快速通道、§8.2 反馈链路、§7.3 熔断清单 | 保留 | 并入 §3、§7、§8 |

## 1. 目标

给定一条用户请求与当前页面上下文，产出一个**可离线单测的判定结果**：走哪个端点、需要哪个 capability、什么作用域、是否强制人工确认、为何这样判。判定不确定时不猜：置灰并给出原因。

## 2. 非目标

- 不在 App 内跑模型、不编排 Agent、不建第二套任务/消息/记忆存储；
- 不做自动合并、自动发布、自动删除；
- 不做多模型成本路由（契约 `model-selection` 已有选择入口，不在本层重造）。

## 3. 判定规则（纯逻辑，可脱机测试）

输入：`{ text, attachments, page, projectId, capabilities }`。输出 `RouteDecision`：

```json
{
  "type": "chat|text|query_memory|query_file|simple_file|code_advice|code_change|professional|high_risk|clarify",
  "endpoint": "GET /memory|GET /files/list|POST /dispatch|...",
  "capability": "tasks|dispatch|approvals|inbox|memory|files|writing",
  "authScope": "read|write",
  "requiresApproval": true,
  "confirmKind": "none|path_confirm|approval_decision",
  "reason": "规则 ID + 命中关键词"
}
```

规则按序求值，先命中先返回：

| 序 | 条件 | 结果 |
| --- | --- | --- |
| R1 | 命中高风险结构化位（删除/覆盖/合并/发布/凭证/改启动脚本）或目标端点 `writable=true` | `high_risk`，`requiresApproval=true`，`confirmKind=approval_decision` |
| R2 | 需读多文件/代码上下文 | `code_advice`，`GET /tasks/{id}` + `GET /files/*`，`authScope=read` |
| R3 | 需在授权目录写 | `simple_file`，`confirmKind=path_confirm`，`authScope=write` |
| R4 | 问历史/偏好/知识 | `query_memory`，`GET /memory`，`authScope=read`，回答必须带来源 |
| R5 | 问文件位置 | `query_file`，`GET /files/list`，`authScope=read` |
| R6 | 意图为执行/派活 | `code_change` 或 `professional`，`POST /dispatch`，`authScope=write` |
| R7 | 无工具需求、非敏感 | `chat` 或 `text`，本机对话，无端点 |
| R8 | 多个意图冲突或信息不足 | `clarify`，不出端点 |

约束：关键词只作**提示**，不作唯一门禁。R1 的结构化位来自端点元数据（`writable`、`authScope`、`capability`）与请求参数白名单，不来自自然语言匹配。

## 4. 权限分级 → 契约映射（单一真源）

| 级 | 含义 | 契约依据 | 确认 |
| --- | --- | --- | --- |
| L0 | 只读回答 | 无端点调用 | 无 |
| L1 | 只读检索 | `authScope=read`：`/inbox` `/tasks` `/memory` `/files/list` `/files/content` | 无；显示来源 |
| L2 | 受限写入 | `authScope=write` + 本地路径确认 | 显示目标路径与撤销方式 |
| L3 | 派活/分支类 | `POST /dispatch`（`writable=true`，必带 `Idempotency-Key`） | 回执后进 `/inbox`「待审批」 |
| L4 | 高风险 | 任何 `writable=true` 的变更端点：`/tasks/{id}/actions`、`/approvals/{id}/decision` | 强制 `/approvals` 决策 + 二次确认 |

L0–L4 只是界面措辞，**不引入新字段**。判级函数输入契约端点元数据，输出级号；反向不成立（不得由级号推导能力可用）。

## 5. 任务状态与审批

- 状态只来自宿主：`GET /tasks` 的 `TaskSummary.status` 与 ADR 0004 事件通道。本地不缓存权威状态，不建第二状态机。
- 允许的本地动作只有契约已定义的三个：`POST /tasks/{taskId}/actions`，`action=pause|resume|stop`，必带 `expectedVersion` 与 `Idempotency-Key`。
- 审批走 `POST /approvals/{approvalId}/decision`，`body{decision, reason, expectedVersion}`；没有「撤销审批」端点，驳回即终态。
- 审批与任务的关联通过 `/inbox` 的「待审批」分类呈现，不在本地推导。

## 6. 能力门禁与置灰

- 每个端点的 `capability` 不可用（unavailable / 宿主 503 `CAPABILITY_UNAVAILABLE`）→ 对应入口置灰，标注原因码，不打开发请求。
- `availability != ready` 时不得把空列表渲染成「没有任务」；显示不可用态。
- 第一阶段未接入的 `professional` 子类型：保留类型值，入口置灰并注明「未接入」，不做假入口。

## 7. 记忆注入边界

- 日常问答只注入：当前问题、最近少量对话、`/memory` 中高置信条目、用户主动粘贴的内容。
- 不自动注入：项目代码、其他任务产出、凭证/日志、未确认候选知识。
- 跨项目检索必须带 `projectId`，并复用 `/memory-policies` 的策略，不在客户端自造隔离规则。

## 8. 反馈学习

用户对回答的「有用/没用/错误」→ 走 `POST /learning/proposals` 生成候选知识，**不直接写记忆**；高风险类别候选必须经审批才生效。

## 9. 功能需求

| 编号 | 需求 |
| --- | --- |
| FR-1 | 路由判定为纯函数，输入输出见 §3，无 Android 依赖，可 JVM 单测 |
| FR-2 | 判定结果不直接执行；执行前展示端点、作用域与确认要求 |
| FR-3 | L3/L4 请求在拿到 `taskId`/`approvalId` 前不显示「已完成」（已核：派活回执标题「已受理」、正文为 `taskId`/`operationId` 或「已受理」；动作/审批回执只回显宿主 `status`） |
| FR-4 | capability 不可用 → 置灰 + 原因码，禁止发请求 |
| FR-5 | `clarify` 结果必须给用户可选项，不静默猜测 |
| FR-6 | 本地无第二套任务状态缓存；界面状态由 `/tasks` + `/inbox` 拉取（已核：`LocalDb` 仅 `hosts`/`host_lines`/`audit`/`outbox`/`meta` 五表，无任务表） |

## 10. 验收

| 编号 | 断言 | 证据 |
| --- | --- | --- |
| AC-1 | 规则表 R1–R8 每条至少一条用例；`chat` 输入不产生任何端点调用 | `RouteDecisionTest`（JVM 单测） |
| AC-2 | 高风险用例 `requiresApproval=true` 且 `confirmKind=approval_decision` | 同上，逐条断言 |
| AC-3 | 判定函数不含网络/Android 依赖 | 编译期依赖检查 + 测试可脱机运行 |
| AC-4 | capability 不可用时 UI 置灰并显示原因码，且无出站请求 | 假宿主 503 用例 + 请求计数为 0 |
| AC-5 | 写操作均带 `Idempotency-Key` 与 `expectedVersion`，重放不重复投递 | 适配层测试（沿用现有幂等用例） |
| AC-6 | 契约无需变更即可支持 L0–L4（纯客户端判定） | `node --test contract-v1/tests/contract.test.mjs` 21/21 不变 |

## 11. 范围外

- PR 创建与 diff 审核：契约 v1 **无** PR 端点，见 §12 缺口；
- 并行子任务编排、多模型切换、向量检索；
- 自动合并、自动发布。

## 12. 缺口（需外部输入，不计入交付）

| 编号 | 缺口 | 需要什么 |
| --- | --- | --- |
| G-1 | 原文 §8.1/§11.3 的 PR 链路在契约中无对应端点 | **已闭合（契约侧）**：v1.3 minor-additive 落 5 个 PR 端点 + `pull-requests` 能力键，契约测试 24/24（见 `docs/PROPOSAL-contract-v1.3-pr-review.md` §5）。剩余：适配层能力声明与 PR 页 UI 未做 |
| G-2 | 专业 Agent（小说/绘图/视频/软件）在宿主侧是否存在可派发模板 | 需查宿主 `dispatch` 能力声明实测，未验证 |
| G-3 | 「待审批」与具体 approvalId 的映射字段 | 需读 `/inbox` 真实响应样本，当前只有五类描述 |

> 说明：G-1 前的 PR 相关功能一律不做，不写假入口。
