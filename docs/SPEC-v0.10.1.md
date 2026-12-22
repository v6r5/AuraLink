# SPEC v0.10.1 — 工具优先壳（双侧栏 + 路由 + 扩展注册，UI-REDESIGN Phase 1–4）

> 状态：已实现 · 2026-12-22 · 依据 `docs/UI-REDESIGN-SHELL.md` §3–§8（Phase 1–4）
> 定位：v0.11（记忆引擎 + 宠物域 P0）的壳与扩展前置；纯 App 侧改动，不改契约、不新增依赖、不新建业务页面。

## 1. 目标

把「顶栏 + 三 Tab」的旧 `HomeScreen` 收口为工具优先主壳：底部固定 3 核心（收件箱 / 任务 / 我的），左右各一条可折叠侧栏；页面切换由路由状态驱动（带返回栈），窄屏侧栏为模态抽屉且系统返回键优先关闭抽屉；提供编译期 `FeatureRegistry` 扩展点与 `/ext/{id}` 路由解析，为 v0.11 宠物域接入做准备（本版不预建任何业务页）。

## 2. 功能需求

| 编号 | 需求 |
| --- | --- |
| FR-1 | 新增 `ui/shell/Route.kt`：`CoreTab`（INBOX/TASKS/ME，固定 3 项）、`Route`（Inbox(filter) / Tasks(status) / Me / TaskDetail(taskId) / Audit / BackendHealth / Extension(moduleId, subPath) / NotFound(rawPath)）、`RouteCodec.parse/encodeSegment/decodeSegment`（path+query 往返、中文/空格编码、未知路由 404）、`NavState`（`go` 压栈且相同路由不重复压栈、栈上限 32；`goCore`/`selectTab` 清栈；`back` 弹栈或回核心根；`canGoBack`）、`routeTitle(route, registry)` |
| FR-2 | `UiState` 以 `nav: NavState` 替代 `tab` / `selectedTaskId` / `auditOpen` 字段，三者改为路由派生属性（兼容既有调用）；`AuraLinkViewModel` 新增 `openRoute` / `navigateBack`，`selectTab`、`openTask`、`closeTask`、`openAudit`、`closeAudit`、新增 `openBackendHealth` 全部改为操作 `nav`；连接成功回到当前核心页根路由并清空返回栈，断开连接重置为 `/inbox` |
| FR-3 | 新增 `ui/shell/AppShell.kt`：`Scaffold` = 顶栏（返回/侧栏开关 + 标题（单行省略）+ 主机/实例徽标副标题 + 刷新 + 状态按钮（角标/离线 `!`））+ 底栏（`NavigationBar` 固定 3 核心，角标仅来自真实 ready 数据：待审批数、运行中任务数）+ 内容槽 + FAB（位于中间内容区底部，不遮挡侧栏）；响应式：Compact <600dp（左右均模态抽屉）、Medium 600–839dp（左栏默认 72dp 图标栏、可展开 240dp 并持久化，右栏抽屉）、Expanded ≥840dp（左 240/72dp、右 280/56dp 常驻可折叠）；同一时刻只开一个抽屉；遮罩点击/系统返回键关闭抽屉；断点变化清空抽屉；抽屉内容加系统栏 insets；路由、当前主机、派活对话框变化时自动关闭抽屉；点击侧栏目标（含当前目标）后关闭抽屉；抽屉内「收起」即关闭抽屉 |
| FR-4 | 新增 `ui/ShellSidebars.kt` 左侧栏：当前主机卡（名称/地址/在线·降级·离线/本地·远程徽标）+ 其它已保存主机切换（只显示名称，不显示 token）+ 派活/刷新 + 收件箱分类筛选（全部/待审批/等你看/阻塞/失败/待定）与任务状态筛选（全部/运行中/已暂停/已完成/失败，选中写路由 query，数量仅来自已就绪数据）+ 工具入口（本地审计/后端健康）+ 扩展导航区（无模块显示「暂无扩展」）+ 展开/收起；折叠态为 72dp 图标栏 |
| FR-5 | 右侧栏（只读状态 + 快捷入口）：主机状态（连接/健康/最近检查/离线原因 + 刷新）、待办与队列（待审批状态与条数、待发队列条数/立即重放、事件流断档提示）、当前任务上下文（仅 `/tasks/{id}` 路由：任务号/状态/暂停·继续·停止，动作仍走 `WriteDialogs` 二次确认/幂等）、最近活动（`EventFeed.recent` 前 5 条，空显示「暂无活动」）、快捷运维（本地审计/后端健康/切换前端承载）、扩展区块（无模块显示「暂无扩展」）；折叠态为 56dp 状态竖条（连接点/离线/待审批/运行中/待发数） |
| FR-6 | 核心页与运维页路由化：收件箱按 `filter` 过滤（`approval` 只显示待审批区，其它分类隐藏待审批区并过滤条目/分类，无结果给「查看全部」；不可用时显示原因码而非空态）；任务按 `status` 过滤（无结果给「查看全部」；不可用时显示原因码）；`all` 与缺省等价（`/inbox?filter=all`、`/tasks?status=all` 归一化为全部）；顶栏/侧栏「刷新」按路由分派（详情重取详情、后端健康重查后端、收件箱/任务重取各自列表、审计重读本地审计、「我的」才连接刷新）；重连成功后保留当前核心页与筛选 query；「我的」保留原有卡片并把后端健康改为入口按钮；后端健康变为独立页 `/ops/backend-health`；本地审计 `/ops/audit`；未匹配路由显示壳内 404「页面不存在 + 返回收件箱」；扩展模块未注册显示 404、能力不足显示原因码、已注册占位提示（本版不实现业务页）；全局降级/离线/Keystore 警告条在连接后所有路由顶部统一显示 |
| FR-7 | 新增 `ui/shell/FeatureRegistry.kt`（编译期注册）+ `ui/ShellWorkbench.kt`（`WorkbenchSlotHost` 接入 4 个槽位、`ToolRowHost` 接入「我的」工具区；无注册模块时不占位）：`FeatureModule` / `FeatureEntry`（SidebarNav / WorkbenchCard / ToolRow）/ `SidebarSlot` / `WorkbenchSlot`（含 maxCards）/ `ToolSlot` / `FeatureRoute` / `Availability` / `RouteResolution`；校验 id 格式与唯一性；`availability` 能力门禁（缺能力 `CAPABILITY_UNAVAILABLE`、非 ready `CAPABILITY_NOT_READY:<key>:<status>`、只读需写 `WRITE_SCOPE_REQUIRED`）；`sidebarEntries`/`workbenchCards` 排序与卡片上限；`resolve`（Core/Extension/Unavailable/NotFound）；`coreTabFor` 用模块 `parentCore` 覆盖底栏归属；生产注册表当前为 `FeatureRegistry.EMPTY` |
| FR-8 | 新增 `ui/shell/TaskFilters.kt`：任务状态展示分组（运行中=live/running/active/in_progress/queued；已暂停=paused/suspended；已完成=completed/done/stopped/cancelled/canceled/persisted；失败=failed/error；未知筛选按精确匹配），侧栏计数与任务列表共用同一判断 |
| FR-9 | `UiPrefs` 新增 `sidebars()` / `setLeftCollapsed` / `setRightCollapsed` / `setMediumLeftExpanded`（键 `sidebar_left_collapsed` / `sidebar_right_collapsed` / `sidebar_medium_left_expanded`），仅界面偏好；断开连接不清除界面偏好 |
| FR-10 | 版本 `versionCode 12 / versionName 0.10.1`；更新 CHANGELOG、STATUS、README、ROADMAP、SPEC/acceptance v0.10.1 |

## 3. 非功能需求

- **不伪造数据**：筛选无结果与「不可用（原因码）」严格区分；底栏/侧栏角标只在 `LoadState.Ready` 且能力 ready 时显示真实计数；本轮无数据的区域显示「加载中/读取失败/暂无」而不是假 0。
- **安全**：不新增权限与依赖；侧栏只显示主机名称/地址与实例徽标，不展示 token；审计导出逻辑不变；不写日志。
- **视觉**：沿用 Material3 语义色（`Theme.kt` 映射自 `WbColor`），不硬编码色值；可点击侧栏行/底栏项 ≥44dp；顶栏标题单行省略；正文不横向滚动。
- **离线/只读/降级**：沿用既有横幅、状态点与 outbox/确认流程；侧栏任务动作仍走 `onRequestTaskAction` 二次确认。
- **兼容**：`HomeScreen` 既有回调签名保留并追加可选参数（默认空实现）；`MainActivity` 接入新回调；不引入 Navigation-Compose。

## 4. 实现要点

- `UiState.nav: NavState`（默认 `/inbox`）；`tab` / `selectedTaskId` / `auditOpen` 为派生属性，ViewModel 内既有 `snapshot.tab`/`snapshot.selectedTaskId` 读取保持等价。
- `HomeScreen` 移除旧 `Scaffold/TopAppBar/TabRow`，改为 `AppShell` + 按 `state.route` 渲染内容；`ConnectedContent` 保留全局警告条并分发路由。
- `MainActivity` 传入 `onNavigateBack` / `onOpenRoute` / `onOpenBackendHealth` / `onToggleLeftSidebar` / `onToggleRightSidebar`。
- 共享 `SectionCard` / `InfoRow` / `NoticeBanner` / `statusColor` / `formatTime` / `TERMINAL_TASK_STATUSES` 调整为 `internal` 供 `ShellSidebars.kt` 复用。
- `UiPrefs` 侧栏偏好由 ViewModel 初始化读取，切换时写回。

## 5. 验收

| 编号 | 断言 | 证据 |
| --- | --- | --- |
| AC-1 | 路由解析/编码/返回栈/标题（含 `all` 归一化与筛选根不拦截返回） | `RouteTest` 29 条 |
| AC-2 | 扩展注册表校验、排序、卡片上限、能力门禁、路由解析、`parentCore` | `FeatureRegistryTest` 17 条 |
| AC-3 | 任务状态筛选分组 | `TaskFiltersTest` 8 条 |
| AC-4 | 既有功能测试不回归并构建通过 | 见 `acceptance-v0.10.1.md`（JVM 98/98、契约 22/22、适配层 31/31、后端 66/66、`assembleDebug`） |
| AC-5 | 窄/中/宽屏布局、抽屉、返回键、侧栏折叠、筛选与 404 | 代码实现 + 本地构建；**真机界面未验证**（需安装 APK 后确认） |
| AC-6 | 版本文档同步 | CHANGELOG / STATUS / README / ROADMAP / SPEC / acceptance |

## 6. 范围外 / 未验证

- 不实现任何扩展业务页（记忆引擎/宠物/vibecoding 等留到各自 SPEC，Phase 5）。
- 不引入 Navigation-Compose / 新依赖；路由为本地状态，不做深链（Android Intent）解析。
- 不做侧栏抽屉边缘滑动手势（避免与系统返回手势冲突）。
- 真机界面验收（横竖屏/不同宽度/明暗主题/抽屉返回键）需安装 0.10.1 APK 后确认；本机仅能验证编译、JVM 单测与 Node 测试。
- 只读 token 作用域未在 App 侧显式识别（继续沿用宿主能力表与 403 处理）；`WRITE_SCOPE_REQUIRED` 为扩展注册表门禁预留。
