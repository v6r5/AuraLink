# 页面规格落地差距表（GAP-vs-page-spec）

> 2026-12-22 · 依据：用户附件 `tdsh-page-spec.xlsx`（97 页，17 模块，全部标「待开发」）× 本仓库现有代码 × `contract-v1/host-adapter-contract.v1.json` × 适配层 `adapters/auralink-host-adapter`。
> 用途：把「完成 app 开发」拆成可执行的批次；先标清每页在**代码**与**契约**两侧的真实状态，避免凭想象排期。**以本表为基础逐批实现，不整批重写。**

## 1. 结论速览

| 维度 | 数字 |
| --- | --- |
| 规格总页数 | 97（其中 P0 约 33 / P1 约 47 / P2 约 17） |
| 已有或部分落地 | 约 21 页（多为「部分」） |
| 完全缺失 | 约 76 页 |
| 契约 v1 已定义端点 | 47 条（本仓库只消费其中约 18 条） |
| 规格所需但契约 v1 **没有**的端点 | 见 §4（约 15 组，走契约 minor） |

**一句话**：现有 App 是「3 核心 Tab（收件箱/任务/我的）+ 扩展页」的工具优先壳，覆盖任务/审批/记忆只读/宠物 P0/模型用量只读/审计；规格要的是「5 Tab（工作台/任务/对话/智能体/我的）+ 几十个业务页」。差距主要在**对话/智能体/知识库/文件/通知/设置**六域，且多数依赖契约 minor。

## 2. 分类口径

沿用 `docs/GAP-BACKLOG.md`：**C**=只动 App/适配层即做；**D**=需契约 minor；**B**=属一体式沙箱；**A**=安卓底层不可解。本表在「分类」列标 C/D/B。

## 3. 模块 → 页面现状（对照代码与契约）

图例：✅已有　🟡部分　⬜缺失　`C`/`D`/`B` 见上；「契约」列指该页主端点是否已在 contract-v1。

| 模块 | 页面（编号） | 现状 | 契约 | 分类 | 说明 |
| --- | --- | --- | --- | --- | --- |
| 启动连接 | START-001 启动页 | 🟡 | `/meta` `/health` | C | 有连接态与不可达视图，非独立启动页 |
| 启动连接 | START-002 连接配置 | ✅ | 同上 | C | `ConnectScreen`：URL 校验 + `/meta`+`/health` 双探 + 多主机/多线路 + token Keystore |
| 启动连接 | START-003 登录认证 | 🟡 | 无 `/auth` | D | 现用设备 token，无登录/角色/项目；需契约 minor |
| 启动连接 | START-004 首次向导 | ⬜ | 无 | D+C | 需 `/settings/defaults` 等 |
| 工作台 | HOME-001 工作台首页 | 🟡 | `/inbox` `/tasks` | C | 现为 3 Tab 直接进收件箱，无聚合指标首页 |
| 工作台 | HOME-002 筛选页 | 🟡 | `/tasks?filter` | C | `TaskFilters` 已用于任务页 |
| 工作台 | HOME-003 全局搜索 | ⬜ | 无 `/search` | D | 需契约 minor |
| 工作台 | HOME-004 快捷面板 | 🟡 | `/meta` | C | FAB 派活 + 侧栏快捷，非统一面板 |
| 任务 | TASK-001 列表 | ✅ | `/tasks` | C | 分段/筛选/搜索已做 |
| 任务 | TASK-002 新建 | ✅ | `/dispatch` | C | v0.3 + v0.12 目标书七问 |
| 任务 | TASK-003 详情 | 🟡 | `/tasks/{id}` | C | 有 overview/messages/subtasks/outputs；缺版本/依赖/审计视图 |
| 任务 | TASK-004 执行轨迹 | 🟡 | `/events` | C | 任务页事件增量；非独立轨迹页 |
| 任务 | TASK-005 产物 | 🟡 | `/tasks/{id}`(outputs) | C | 仅只读 outputs，无预览/下载 |
| 任务 | TASK-006 版本历史 | ⬜ | 无 | D | 需契约 minor |
| 任务 | TASK-007 依赖编排 | ⬜ | `/tasks/{id}/dag`(有) | C | 契约有 dag，适配层/App 未接 |
| 任务 | TASK-008 模板 | ⬜ | 无 | D | 需契约 minor |
| 对话 | CHAT-001 列表 | ⬜ | 无 `/chats` | D | 适配层仅有 `/tasks/{id}/messages`，非 chat 域 |
| 对话 | CHAT-002 详情 | ⬜ | 无 | D | 同上 |
| 对话 | CHAT-003 搜索 | ⬜ | 无 | D | — |
| 对话 | CHAT-004 设置 | ⬜ | 无 | D | — |
| 对话 | CHAT-005 定位 | ⬜ | 无 | D | — |
| 对话 | CHAT-006 引用选择器 | ⬜ | 无 | D | — |
| 对话 | CHAT-007 导出 | ⬜ | 无 | D | — |
| 智能体 | AGENT-001 列表 | ⬜ | `/agents`(有) | C | 契约有，适配层/App 未接；**优先** |
| 智能体 | AGENT-002 详情 | ⬜ | `/agents/{id}`(无) | D | — |
| 智能体 | AGENT-003 配置 | ⬜ | 无 | D | — |
| 智能体 | AGENT-004 模板 | ⬜ | 无 | D | — |
| 智能体 | AGENT-005 轨迹 | ⬜ | 无 | D | — |
| 智能体 | AGENT-006 统计 | ⬜ | 无 | D | — |
| 智能体 | AGENT-007 自定义创建 | ⬜ | 无 | D | — |
| 插件 | PLUGIN-001..007 | ⬜ | 无 `/plugins` | D | 需宿主插件管理端点 |
| 记忆 | MEM-001 总览 | 🟡 | `/memory` | C | 只读 `/ext/memory` |
| 记忆 | MEM-002 列表 | 🟡 | `/memory` | C | 只读 |
| 记忆 | MEM-003 详情 | 🟡 | `/memory` | C | 只读 |
| 记忆 | MEM-004 编辑 | ⬜ | 无写端点 | D | 写入另立 ADR（O 类待拍板） |
| 记忆 | MEM-005 检索测试 | ⬜ | 无 | D | — |
| 记忆 | MEM-006 导入 | ⬜ | 无 | D | — |
| 记忆 | MEM-007 生命周期 | ⬜ | 无 | D | — |
| 记忆 | MEM-008 审计 | ⬜ | 无 | D | — |
| 知识库 | KB-001..007 | ⬜ | 无 `/knowledge-bases` | D | 整域需契约 minor |
| 文件 | FILE-001 列表 | ⬜ | `/files/list`(有) | C | 契约有，未接 |
| 文件 | FILE-002 预览 | ⬜ | `/files/content`(有) | C | 契约有，未接 |
| 文件 | FILE-003 版本 | ⬜ | 无 | D | — |
| 文件 | FILE-004 分享 | ⬜ | 无 | D | — |
| 文件 | FILE-005 存储管理 | ⬜ | 无 | D | — |
| 审批 | APPR-001 待审批 | ✅ | `/approvals` | C | 收件箱顶部待审批区 |
| 审批 | APPR-002 详情 | 🟡 | `/approvals/{id}` | C | 展开同意/拒绝，无完整风险详情 |
| 审批 | APPR-003 策略 | ⬜ | 无 | D | — |
| 审批 | APPR-004 历史 | 🟡 | `/approvals` | C | 列表过滤能力有限 |
| 通知 | NOTI-001..003 | ⬜ | 无 `/notifications` | D | 整域需契约 minor |
| 桌宠 | PET-001 主页 | 🟡 | `/persona` `/emotion` | C | v0.11 宠物域 P0（Canvas + 6 情绪） |
| 桌宠 | PET-002 形象皮肤 | 🟡 | 无 `/pet/*` | D | 本机外观偏好，资源端点缺 |
| 桌宠 | PET-003 动作台词 | ⬜ | 无 | D | — |
| 桌宠 | PET-004 设置 | 🟡 | 无 | C+D | 页面内设置部分，悬浮窗需 D/系统权限 |
| 桌宠 | PET-005 悬浮窗权限 | ⬜ | 无 | B | 系统悬浮窗（P1） |
| 桌宠 | PET-006 资源管理 | ⬜ | 无 | D | — |
| 项目 | PROJ-001 列表 | ⬜ | `/projects`(有) | C | 契约有，未接 |
| 项目 | PROJ-002 详情 | ⬜ | 无 summary | D | — |
| 项目 | PROJ-003 成员权限 | ⬜ | 无 | D | — |
| 项目 | PROJ-004 设置 | ⬜ | 无 | D | — |
| 安全 | SEC-001 安全总览 | ⬜ | 无 | D | — |
| 安全 | SEC-002 操作审计 | 🟡 | 本地 audit | C | v0.9 本地审计只读页 |
| 安全 | SEC-003 登录设备 | ⬜ | 无 | D | — |
| 安全 | SEC-004 权限管理 | 🟡 | 本地 | C | 权限/隐私说明文案 |
| 安全 | SEC-005 密钥凭据 | 🟡 | 无 | C+D | token 已 Keystore，无 UI 管理 |
| 安全 | SEC-006 风险告警 | ⬜ | 无 | D | — |
| App审计 | AUDIT-001 健康总览 | 🟡 | 后端 `/health` | C | 「我的」后端健康分项 |
| App审计 | AUDIT-002 崩溃 ANR | ⬜ | 无 | C | 本地采集可做 |
| App审计 | AUDIT-003 网络诊断 | ⬜ | 无 | C | 本地可做 |
| App审计 | AUDIT-004 本地存储 | ⬜ | 本地 | C | 可做 |
| App审计 | AUDIT-005 同步队列 | 🟡 | 本地 outbox | C | outbox 重放有，无独立管理页 |
| App审计 | AUDIT-006 日志诊断包 | ⬜ | 无 | C | 可做（脱敏导出） |
| App审计 | AUDIT-007 版本更新 | ⬜ | 无 | C+D | 本地版本 + 契约 `/meta` |
| 数据备份 | DATA-001..005 | ⬜ | `/maintenance/backups`(只读有) | C+D | 触发/恢复需契约 minor |
| 设置 | SET-001 连接设置 | ✅ | 本地 | C | 复用 ConnectScreen |
| 设置 | SET-002 外观 | 🟡 | 本地 | C | 主题/密度部分 |
| 设置 | SET-003 语言地区 | ⬜ | 本地 | C | 可做 |
| 设置 | SET-004 模型默认参数 | 🟡 | `/model-selection` | C | 只读投影，无默认参数写 |
| 设置 | SET-005 网络代理 | ⬜ | 无 | C+D | — |
| 设置 | SET-006 隐私 | 🟡 | 本地 | C | 权限/隐私说明 |
| 设置 | SET-007 通知设置 | ⬜ | 无 | D | — |
| 设置 | SET-008 关于 | ⬜ | `/meta` | C | 可做 |

## 4. 契约缺口（需契约 minor 的最小清单）

> 规格 §接口建议里多数端点 contract-v1 **没有**。以下按域归组，是「诚实实现」的前置；未列的按页面表「契约」列。

| 域 | 缺的端点/字段 | 关联页面 |
| --- | --- | --- |
| 认证 | `POST /auth/login`、`GET /auth/me`、`POST /auth/device-pair`、`/auth/sessions` | START-003、SEC-003 |
| 对话 | `/chats`、`/chats/{id}/messages`(GET/POST/stream)、`/chats/{id}/settings`、`/chats/search`、`/chats/{id}/export`、`/references/search` | CHAT-001..007 |
| 智能体 | `/agents/{id}`、`/agents/{id}/config`、`/agents/{id}/stats`、`/agents/{id}/runs`、`/agent-templates` | AGENT-002..007 |
| 知识库 | `/knowledge-bases*`、`/documents*`、`/uploads*` | KB-001..007 |
| 通知 | `/notifications*`、`/notification-settings` | NOTI-001..003、SET-007 |
| 记忆写 | `PUT /memories/{id}`、`/memories/search-test`、`/memories/import`、`/memory-policies` | MEM-004..007 |
| 文件 | `/files/{id}/versions`、`/files/{id}/share`、`/shares`、`/storage/*` | FILE-003..005 |
| 审批策略 | `/approval-policies` | APPR-003 |
| 桌宠 | `/pet/*`（characters/resources/animations/settings/events） | PET-001..006 |
| 项目 | `/projects/{id}/summary`、`/projects/{id}/members`、`/projects/{id}/settings` | PROJ-002..004 |
| 安全 | `/security/*`、`/audit/events`、`/permissions`、`/credentials` | SEC-001..006 |
| 诊断 | `/diagnostics/health`、`/diagnostics/network`、`/diagnostics/crashes`、`/diagnostics/export`、`/app/version` | AUDIT-001..007 |
| 同步 | `/sync/queue`、`/sync/retry`、`/sync/discard` | AUDIT-005 |
| 备份迁移 | `POST /backups`、`/backups/{id}/restore`、`/exports`、`/imports`、`/migrations/*` | DATA-001..005 |
| 设置 | `/settings/defaults`、`/network-settings`、`/privacy-settings`、`/settings/region` | SET-003..007 |

## 5. 分批建议（C 类先行，D 类先补契约）

先做**只依赖契约 v1 已有端点**的 C 类 P0 页，避免被契约 minor 卡住：

- **v0.13（C 类·只读扩域）**：AGENT-001 列表（`/agents`）、FILE-001/002 文件列表+预览（`/files/list`、`/files/content`）、PROJ-001 项目列表（`/projects`）、只读监控面板（`/maintenance`）。均为只读、可降级、纯 App+适配层。
- **v0.14（C 类·工作台/审计/设置）**：HOME-001 聚合工作台首页、AUDIT-001/002/004/006 本地诊断、SET-002/003/008、TASK-006 版本（若契约补）。
- **v0.15（D 类·契约 minor：对话）**：先提契约 minor（`/chats*`），再落 CHAT-001/002/006。对话是最大缺口，单独里程碑。
- **v0.16（D 类·知识库/通知/记忆写）**：各域先契约 minor 再实现。
- **P1/P2 后置**：插件、安全策略、备份迁移、悬浮窗（B 类）。

## 6. 决策点（需用户拍板，否则按可逆默认推进）

1. **导航 IA**：规格要「5 Tab（工作台/任务/对话/智能体/我的）」，现壳是「3 Tab + 扩展」。默认：**保留 3 Tab 壳，把新域挂为扩展页/「我的」二级页**，不推倒重来；若用户要 5 Tab 再单独重构壳。
2. **首批范围**：默认按 §5 的 **v0.13（C 类只读扩域）** 开工。
3. **记忆写入 / 对话域**：涉及契约 minor 与写入安全，落前单独 ADR。

> 本文件只做现状与批次规划，不代表任何新决定；未实现项不填占位值、不伪造端点。

## 7. 落地进度（滚动更新，2026-12-22）

- ✅ **v0.11.3** 外部应用入口（Park 引导安装）+ SPEC/验收/ADR 0009
- ✅ **v0.13（3/4）** `/agents`、`/projects`、`/maintenance` 只读（数据层+UI 卡片+测试，能力门禁）
- ⛔ **v0.13 files** `FILE-001/002`：`/files/list` 需宿主声明允许根，契约 v1 未暴露 → 阻塞（待契约 minor，见 CONTRACT-MINOR-PROPOSAL-v1.1）
- ✅ **v0.14 部分**：HOME-001 简化（工作台总览）、SET-008（关于）、AUDIT-001/004/005/006（自检/本地存储/离线队列/复制诊断）
- ▶ **v0.14 余下**：SET-002 外观、SET-003 语言（纯本地偏好，低优先）
- ⏸ **v0.15/v0.16（D 类）**：对话/通知/知识库/记忆写/项目详情等，全部待 **契约 minor v1.1 批准** 后才能诚实实现（公共 API 面，需用户拍板）
- 验证：契约 24 / 适配 47 / 后端 66 / JVM 167 / assembleDebug OK（2026-12-22 第 10 轮）

