# v0.24 并行工作流接口契约（4 流按文件归属，冻结）

> 目标：按**层与文件归属**拆 4 流并行（feature 会让多流同改 handler/HostApi/VM/HS，故按层）。契约 JSON 冻结，全 adapter-first（只增）。命名以下为准，勿改名。

## 批次范围（只读详情 3 端点，均不写、不建）
- KB-003 知识库文档列表、PROJ-002 项目详情（只读）、AGENT-002 智能体详情（只读）。
- **不做**：通知设置(NOTI-003,需 PUT 写+契约)、记忆写(需 ADR) —— 记入阻塞，不实现。

## 1. 适配层（W1 只改文件）
文件仅：`adapters/auralink-host-adapter/lib/handler.js`、`index.js`、`adapters/auralink-host-adapter/test/details.test.mjs`。
复用 knowledgeProvider / 新增 projectProvider、agentProvider（pickReadonlyProvider services.*）。三路由（在 4c readonly 前，正则）:
- `GET /knowledge-bases/{id}/documents`：provider.listDocuments(id) → `{items:[{id,name,size?,status?}]}`；缺→503 NO_PROVIDER；NOT_FOUND→404。
- `GET /projects/{id}`：provider.get(id) → `{id,name?,status?,description?}`。
- `GET /agents/{id}`：provider.get(id) → `{id,name?,status?,model?,currentTaskId?}`。
归一化：丢无 id 行/对象；空判非法/404。能力键 adapter-first 增 `documents`、`projects`(已存? 若在与否保持)、`agents`(已存则复用)。仅属 adapter-first 新增键才并入 adapter-first 列表。

## 2. 数据层（W2 只改文件）
文件仅：`app/src/main/java/dev/auralink/data/HostApi.kt`、`app/src/test/java/dev/auralink/data/DetailsProjectionTest.kt`。
DTO：`KnowledgeDocument(id,name?,size?,status?)`、`ProjectDetail(id,name?,status?,description?)`、`AgentDetail(id,name?,status?,model?,currentTaskId?)`。
函数：`fetchKnowledgeDocuments(kbId): ApiResult<List<KnowledgeDocument>>`、`fetchProjectDetail(id): ApiResult<ProjectDetail>`、`fetchAgentDetail(id): ApiResult<AgentDetail>` + `internal parseKnowledgeDocuments/parseProjectDetail/parseAgentDetail` + JVM 单测。

## 3. ViewModel（W3 只改文件）
文件仅：`app/src/main/java/dev/auralink/ui/AuraLinkViewModel.kt`。
UiState：`kbDocsView: LoadState<List<KnowledgeDocument>>`、`projectDetail: LoadState<ProjectDetail?>? = None` 用 `LoadState<ProjectDetail?> = LoadState.Idle`、`agentDetail: LoadState<AgentDetail?> = LoadState.Idle`。
方法（能力门禁：documents 用 knowledge，project 用 projects，agent 用 agents）：`loadKnowledgeDocuments(kbId)`、`loadProjectDetail(id)`、`loadAgentDetail(id)`。

## 4. UI（W4 只改文件）
文件仅：`app/src/main/java/dev/auralink/ui/HomeScreen.kt`、`app/src/main/java/dev/auralink/MainActivity.kt`。
- 知识库详情 Dialog 内加「加载文档」→ 调 onOpenKnowledgeDocs(kbId) 展示 kbDocsView 列表（四态）。
- 「智能体 / 项目（只读）」卡：条目点击→ project/agent 详情 Dialog（复用 ReadOnlyRows onItemClick；若该卡用 ReadOnlyRows 则加 onItemClick 回调打开对应 detail）。
- threading：MainActivity 传 onOpenKnowledgeDocs=viewModel::loadKnowledgeDocuments、onOpenProjectDetail、onOpenAgentDetail；HomeScreen→ConnectedContent→MineTab 增参数与 state 字段。

## 5. 纪律
- 只改自己文件；不改契约 JSON；不 git commit；不跑 gradle（W1 可 node --test）。
- Kotlin 流不构建（跨层未齐会假失败），只保证命名对齐本契约。主控统一集成：适配层+JVM+build。
