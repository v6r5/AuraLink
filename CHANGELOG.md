# Changelog

格式参考 Keep a Changelog；版本号用 SemVer。

## [Unreleased]

### 增量17（知遥 M1.7–M1.9：关系数据层、今日同行、任务星图，2026-12-24）

- **M1.7 关系数据层**（`b7b7dfc`）：`zhiyao.db` v1→v2，新增关系状态（8 维）与关系事件表；单事件单维度位移封顶 0.05，状态钳制 0..1；`onUpgrade` 只增量建表，不重建、不清空既有对话与记忆。
- **M1.8 今日同行**（`a8ca3a7`）：知遥「今日」页签聚合问候、关系版本、候选记忆、今日任务、待审批与最近关系事件；宿主不可用时原样透传原因码。
- **M1.9 任务星图**（`dd1d96b`）：知遥「星图」页签投影宿主任务列表，按项目分簇（含未归属），支持状态/项目/标题筛选；契约缺失的优先级、截止时间、依赖关系、审批状态、执行结果显式列为缺口，不用空值冒充。
- **验证（2026-12-24，本地）**：`:app:testDebugUnitTest --rerun-tasks --no-build-cache` 274 项，failures 0、errors 0（46 个测试类）；`:app:assembleDebug` BUILD SUCCESSFUL，APK 11,021,570 B。
- 合并：M1.9 以 fast-forward 合入 `main`（\`a8ca3a7..f84ad43\`）；合并后全量门禁复查：契约 24/24、适配层 118/118、后端 66/66、Android 274/274，`:app:assembleDebug` BUILD SUCCESSFUL。
- 未完成：真机验收（Z-02）、真实模型调用（Z-01）、M1.10–M1.13 模块。
### 增量16（知遥 M1 最小闭环合入 main，2026-12-23）

- **模块**：`FeatureModule(id=zhiyao, parentCore=ME)` 注册扩展路由 `/ext/zhiyao`，入口在左栏与「我的」工作台卡片。`3f39f73` `7048bd8` `7907b38`
- **数据**：独立 `zhiyao.db`（`ZhiyaoStore`）+ 仓库/抽取/对话服务；`ZhiyaoModels`、`ZhiyaoExtractor`、`ZhiyaoRepository`、`ZhiyaoConversationService`、`ZhiyaoCompanion`。
- **界面**：`ZhiyaoScreen`——本地对话、记忆候选确认/拒绝/编辑/软删、关键词与状态筛选、2D 识海节点图。
- **验证（2026-12-23，本地）**：`:app:testDebugUnitTest` data 253 / ui 253 / register 254 项，failures 0、errors 0；`:app:assembleDebug` BUILD SUCCESSFUL；APK 11,557,188 B。合入后 `main` 与 `7907b38` tree 哈希一致，构建 UP-TO-DATE。
- **并入方式**：从 `origin/main`（`dde79b8`）重建 clean 分支逐层 cherry-pick，fast-forward 合入；未走 PR（凭据无 PR 写权限）。变更面 12 文件（3 改 9 增），未触契约、依赖与版本号。
- 未完成：真机安装验证；真实模型调用与流式输出（本地模式，界面已标注）；M1.7–M1.13 模块。缺口见 `docs/zhiyao/GAP-BACKLOG.md`。

### 增量15（契约 v1.3：PR 审核端点，minor-additive，2026-12-23）
- **契约**：`host-adapter-contract.v1.json` 1.2→1.3；端点 64→69；能力键 29→30（+`pull-requests`）；`additiveNotesV13`。
- **新增 5 端点**：`GET /pull-requests`、`GET /pull-requests/{prId}`、`GET /pull-requests/{prId}/diff`、`GET /pull-requests/{prId}/comments`、`POST /pull-requests/{prId}/comments`（写，需 `Idempotency-Key`+`expectedVersion`）。**无 merge/close/approve**。
- **假宿主**：`mock-host.mjs` 增 `pullRequests` provider 与 5 条路由；`dev-mock-host.mjs` 增 `--pr` 演示数据。
- 验证（2026-12-23）：契约 `node --test` **24/24**；冒烟 4010（`--pr`）list/diff 200、评论 POST 200 `{"commentId":"c-2","version":2}`、未知 prId 404；4011（无 provider）→ 503 `CAPABILITY_UNAVAILABLE` `details.reason=NO_PROVIDER`。
- 未完成：适配层未声明 `pull-requests` 能力；PR 审核页 UI 未做；宿主是否具备 git/PR 数据源未核实。

### 增量14（档位安装计划：原生零附加包，2026-12-23）
- **纯逻辑**：`ParkTierPlan` + `ParkTiers.plan(choice, bundledPacks)`——`USE_NOW` 恒返回空安装清单（用户裁定「原生什么都不装」）；`FULL` 无清单返回 `NO_MANIFEST` 并标不可用，有清单则全装；+ 单测（原生恒空、无清单不可用、有清单全装）。`f71c7f9`
- **UI**：详情页与 `ParkScreen` 确认区各显示一行档位计划（原生「不安装任何附加包（仅壳+环境）」；完整版缺清单显示「暂不可用：未配置发布清单」）。`6b1e9fe` `144aaca`
- 验证（2026-12-23T04:2xZ）：`:app:testDebugUnitTest` BUILD SUCCESSFUL（25s/32s/23s 三次）、JVM 248/248
- 未完成：`bundledPacks` 暂传空清单（项目无内置包清单）→ 完整版恒显不可用；安装分支未接（无清单不伪造）

### 增量13（末段选择改二选一：原生 / 完整版，2026-12-23）
- `ParkRootChoice` 删除 `BASIC`（基础版），保留 `USE_NOW`（标签「原生（立即使用）」）与 `FULL`（完整版）；`byKey("basic")` 现按未知键回退默认 `USE_NOW`。
- `HomeScreen`/`ParkScreen` 文案改「二选一互斥」，VM 注释同步；单选项由 `ParkRootChoice.entries` 驱动，删除枚举即无死 UI。
- 验证（2026-12-23T04:0xZ）：`:app:assembleDebug` BUILD SUCCESSFUL in 20s、JVM 246/246；适配层 115/115、契约 39/39、后端 66/66。
- 未完成：仍只存选择值，未驱动差异化安装（各档包含的包/插件清单未定义）。

### 增量12（多智能体路由：判定 + 确认框提示 + clarify 候选，2026-12-23）
- **规格**：`docs/SPEC-multi-agent-routing-v0.1.md`——废止外部方案文档 §4/§4.1/§5.2/§6/§9.1/§13（任务总线、消息总线、记忆三层、Dart 目录），改为控制台侧路由与审核策略，绑定契约 v1 的 `/inbox` `/tasks` `/dispatch` `/approvals` `/memory` `/files/*`。
- **判定纯逻辑**：`RequestRouter.route(RouteInput)` → `RouteDecision`（端点/能力/作用域/是否需审批/规则 id/原因/候选），规则 R1–R8，无 Android 依赖。
- **FR-2**：`RouteDecision.summary()` 给「端点 · 作用域 · 确认要求」；`DispatchUi.routeNotice` 在目标改动/切模式/结构化字段三处重算，派活确认框显示；写操作确认框显示真实端点行。
- **FR-5**：`ClarifyOption(intent,label,routeType)` + `clarifyCandidates()` + `clarifyHint()`；派活表单显示候选，`CLARIFY` 时「下一步」置灰，`requestDispatchConfirm` 同口径拦截。单一表示，未保留并行的字符串列表。
- **单测**：`RequestRouterTest` 23 例（规则 R1–R8、summary、候选、clarifyHint、能力门禁、记忆优先）。
- 验证（2026-12-23T03:59Z）：`:app:testDebugUnitTest` BUILD SUCCESSFUL in 46s；JVM **246/246**、41 类 fail 0（`TEST-dev.auralink.data.RequestRouterTest.xml` tests=23 failures=0 errors=0）。
- **FR-3/FR-6 复用既有实现**（不改码）：回执标题「已受理」+ 只回显宿主 `status`；`LocalDb` 仅 `hosts`/`host_lines`/`audit`/`outbox`/`meta`，无任务状态表。
- APK：`:app:assembleDebug` BUILD SUCCESSFUL in 26s，`app/build/outputs/apk/debug/app-debug.apk` 11556096 字节（2026-12-23T03:52Z）。
- 未完成：候选为只读文本提示、未做可点击选择；真机未安装验证；G-1 PR 端点、G-2 专业模板、G-3 approvalId 映射仍缺。

## [Unreleased]

### 增量11（dsh-api 命名空间清单全链 + 实调指引，2026-12-23）
- **数据层**：`listDshApiNamespaces()`、`DshApiNamespace(namespace, methods)`、`parseDshApiNamespaces()`（跳空 ns、缺数组→空表）+ 2 单测。`e63bc59`
- **VM+UI**：`dshNamespaces` 四态 + `loadDshApiNamespaces()`；调试卡「列出命名空间」按钮与列表（空表显式说明，不伪造）；回调贯穿 HomeScreen/ConnectedContent/MineTab/MainActivity。`b6d50e5`
- **实调指引**：`docs/GUIDE-dsh-api-verify.md`（宿主装 adapter → health → namespaces → 调试卡实调 + 503/404/502 排查）。`c14f10c`
- 验证（2026-12-23T10:45+08）：`:app:testDebugUnitTest` BUILD SUCCESSFUL、JVM 223/223；适配层 115、契约 39、后端 66（上轮实测）
- 未完成：dsh-api 真实业务调用未取证（本实例 `/api/*` 全 404，仅 WS `/api/remote.mux` 流式通道 101；需宿主装插件走 `ctx.remote`）

## [Unreleased]

### 增量10（v1.5 SAF 附件：纯逻辑 + 读取器 + UI 接线，2026-12-23）
- **纯逻辑**：`SafLimits`（8 MiB 上限、`safeName` 去路径分隔/控制字符、空名回退）+ 2 单测。`53dbc26`
- **读取器**：`SafAttachment.read` 取 `DISPLAY_NAME`/`SIZE`，流式 SHA-256，超限拒绝，不落盘。`66af031`
- **UI**：反馈卡禁用占位 → 真「附件上传」，`OpenDocument` 启动器 → 读取 → `uploadAttachment`；回调贯穿 HomeScreen/ConnectedContent/MineTab/MainActivity。`53d11e5`
- 验证：`:app:testDebugUnitTest` BUILD SUCCESSFUL、JVM 221/221（2026-12-23T10:12+08）
- 未完成：适配层只收附件元数据（名称/大小/哈希），字节流通道未定义 → 内容上传未接通；真机未验收；dsh-api 真实调用未取证

## [Unreleased]

### 增量9（dsh-api 纵切收口：adapter 内建转发/清单 + 数据层 + VM + 调试卡，2026-12-23）
- **adapter 内建转发**：插件内取 `ctx.remote[ns][method](args)`，无需 token；方法缺失 `gateway/not-found`。`27b3d1c`
- **adapter 命名空间清单**：`GET /dsh-api/namespaces` 反射 `ctx.remote` 键与函数名；缺 provider/反射 → 503；3 测。`16dd6d0`
- **数据层**：`callDshApi`/`parseDshApiResult` + 单测。`e39c5a4`
- **VM**：`dshApiResult` 四态 + `callDshApi(ns, method, argsJson)`（空参/非法 JSON/503 原因均显式失败）。`50a6d26`
- **UI**：「DSH API（调试）」卡（ns/method/args + 调用 + 四态；无 provider 如实显示原因，不装可用）。`f5e67a1`
- 验证：适配层 115/115、契约 39/39、后端 66/66、JVM 219/219、`:app:assembleDebug` BUILD SUCCESSFUL（2026-12-23T09:45+08 前各轮实测）
- 未完成：真实调用取证（需宿主加载插件或用户给 token）；三选一差异化安装（待包清单）；解包后启动规则；APPR-FB 提案；SAF；真机端到端

## [Unreleased]

### 增量8（v1.3 环境落位 + dsh-api 契约冻结与转发骨架，2026-12-23）
- **v1.3 环境解包落位**：新增 `EnvironmentUnpack`（拒绝空名/绝对/盘符/反斜杠/`..`，2 GiB 上限，失败整体清理）+ 5 单测；VM `startParkEnvironment` 下载后解包到 `cacheDir/park/env`，**解包成功才算 envReady**。`a81fb65` `086847a`
- **dsh-api 契约冻结**：`docs/SPEC-dsh-api-v1.md`（Typert Gateway 协议：`POST /api/<ns>/<method>`、`{args}`、`/api` 统一信任检查 + `remoteAccess.decide`、错误码 `gateway/*`、`session/*`；dsh 版本 0.3.0-rc.4；实测无 token 全 401、lib 内仅 `/api/remote.mux` 字面量）。`b95e1ce`
- **dsh-api 转发骨架**：适配层非契约路由 `POST /dsh-api/call`（缺 provider 503 NO_PROVIDER；lookup-unavailable→503、session/not-found→404、其余 502）+ 4 测；数据层 `callDshApi`/`parseDshApiResult` + 单测。`693d640` `e39c5a4`
- 验证（2026-12-23T09:21+08）：适配层 112/112、契约 39/39、后端 66/66、JVM 219/219、`:app:assembleDebug` 上轮 OK
- 未完成：dsh-api 真实调用未取证（需 token，属凭据不读）；namespace/method 清单静态不可得；dsh-api VM/UI 未接；三选一未驱动差异化安装

## [Unreleased]

### 增量7（记忆合并 UI 收口 · 契约 v1.2 七端点全链闭合，2026-12-23）
- **v1.2 记忆合并 UI**：`MemoryRouteView` 条目复选 +「合并选中」（≥2 生效，先选者为保留目标）；VM `mergeMemory(targetId, version, absorbIds)`（门禁 memory-write、幂等键、成功后重读）；`onMergeMemories` 贯穿 HomeScreen→ConnectedContent→ExtensionRouteView→MemoryRouteView，MainActivity 接入。`e0a02c6`
- **v1.2 记忆策略写 UI**：`saveMemoryPolicies(key=value 逐行)` + `memoryPolicySaveMessage`；记忆页策略编辑框 + 保存按钮。`a9b8534`
- 至此契约 v1.2 七端点（notification-settings GET/PUT、memories PUT/import/merge、memory-policies GET/PUT）适配层·数据层·VM·UI 全链闭合。
- 验证（2026-12-23T08:45+08）：适配层 108/108、契约 39/39、后端 66/66、JVM 212/212（36 XML 汇总）、`:app:assembleDebug` BUILD SUCCESSFUL
- 未做：v1.3 环境包仅下载校验未解包落位；无内置清单时整链置灰；真机端到端未验；APPR-FB 审批、SAF 选择器阻塞

## [Unreleased]

### 增量6（记忆写全链补齐 + 记忆编辑/导入/策略 UI，2026-12-23）
- **v1.2 记忆编辑 UI**：`MemoryRouteView` 条目「编辑」→ OutlinedTextField 预填 + 保存/取消；`onUpdateMemory` 自 HomeScreen→ConnectedContent→ExtensionRouteView→MemoryRouteView 透传。`9e9ae62`
- **v1.2 记忆合并/策略适配层**：`POST /memories/{id}/merge`、`GET|PUT /memory-policies`（幂等键 + expectedVersion + 409/404/502）+ 5 测。`7febd3c`
- **v1.2 记忆合并/导入/策略数据层**：`MemoryMergeResult`/`MemoryImportResult`/`MemoryPolicySetting`/`MemoryPolicies` + `mergeMemory`/`importMemories`/`fetchMemoryPolicies`/`saveMemoryPolicies` + 解析单测 3 例。`101295d`
- **v1.2 记忆导入/策略 UI**：VM `memoryImportMessage`/`memoryPoliciesView` + `importMemories`/`loadMemoryPolicies`；记忆页「记忆导入 / 策略」区块（按行导入 + 策略四态）。`b3db436`
- 验证（2026-12-22T23:33Z）：适配层 108/108、契约 39/39、后端 66/66、JVM 212/212、`:app:assembleDebug` BUILD SUCCESSFUL
- 未做：merge 与策略“写”无 UI 消费者；环境包未解包落位；真机端到端未验

## [Unreleased]

### 增量5（契约 v1.2 通知设置/记忆写 + v1.3 壳→环境→三选一，2026-12-23）
- **契约 v1.2**：只增 7 端点（`/notification-settings` GET/PUT、`/memories/{id}` PUT、`/memories/{id}/merge`、`/memories/import`、`/memory-policies` GET/PUT）+ 2 能力键（`notification-settings`、`memory-write`）；端点 57→64、能力 27→29；测试断言同步；补 degradation。`cfa09c8`
- **v1.2 通知设置全链**：adapter provider/handler（幂等键、expectedVersion、409）+ HostApi DTO/fetch/save/PUT 助手 + VM 状态机 + 「通知设置」卡。`2e3764d`
- **v1.2 记忆写（部分）**：adapter `PUT /memories/{id}` + 能力键、HostApi `MemoryWriteResult`/`updateMemory`、`MemoryItem.version`、VM `updateMemory`；**UI 入口待办**；merge/import/policies 未实现。`9c586cf`
- **v1.3 壳→环境→三选一**：`ParkRelease.environment` 可选阶段（别名回退、缺省 null 不伪造）、`ParkBootstrapStage.of`、`ParkRootChoice`（默认立即使用）+ 单测；`ParkInstaller.downloadEnvironment`（白名单/空间预检/可选 sha256）；壳装完自动下载环境，缺 environment 显式降级；`ParkInline` 流程分段 + 三选一互斥单选。`1825c66` `c0d0d6c`
- 验证（2026-12-22T23:06Z）：适配层 99/99、契约 39/39、后端 66/66、JVM 209/209、`:app:assembleDebug` BUILD SUCCESSFUL
- 未做：记忆写 UI 入口、merge/import/policies 实现；环境包仅下载校验未解包落位；真机端到端未验

### 增量4（文件域只读闭环 + 五版主题，2026-12-23）
- **v0.25 文件域 FILE-001/002 只读闭环**（契约已有 `/files/list|content|raw`，未改契约）：
  - 适配层 `GET /files/content`（root 白名单、无 read→503 NO_PROVIDER、404、归一化含 size）。`9034ece`
  - `FileContent` DTO（content/truncated/encoding/size）+ `fetchFileContent` + 解析 + JVM 测。`a9452f4`
  - VM `filesView`/`fileContent` + `loadFiles`/`loadFileContent`（门禁 files）。`6160434`
  - 「我的·文件（只读）」卡：`meta.files.roots` 选根、无根置灰、列目录→内容 Dialog 四态、truncated 提示。`5bb9e99`
- **v0.26 五版主题**（黑/白 + 高对比/品牌/纸质）：`Tokens.kt` 三套新语义色（键同构）+ `Theme.kt` `WbThemeStyle` 5 风格 + `UiPrefs.ThemeMode` 5 值 + 外观卡自动 6 按钮 + 状态栏/导航栏明暗适配；`tools/theme-contrast.mjs` 断言 5 版正文≥4.5/标题≥3 全 PASS；主题层外硬编码色 0。`4db4775`
- 验证（2026-12-22T22:07Z）：契约 24/24、适配层 86/86、后端 66/66、JVM 201/201、assembleDebug OK
- 阻塞（未做）：NOTI-003 通知设置（需 PUT + 契约，提案待批）、记忆写（ADR-0010 待批）、APPR-FB（需审批域 resource=feedback）、SAF 文件选择

### 增量3（插件/备份/安全只读 + 五档预设 + 契约 v1.1 并入 + 并行详情，2026-12-23）
- **契约 v1.1 正式并入**：`host-adapter-contract.v1.json` 1.0→1.1，只增 +10 端点(57) +5 能力键(27)；契约测试随版更新（version/端点/能力键/creation 名单/版本头断言）。`3429c63`
- **v0.20 插件列表只读 PLUGIN-001**：`/plugins`（adapter-first）+ HostApi + VM + 卡。`111c7b1`
- **v0.21 备份列表只读 DATA-001**：`/maintenance/backups`（adapter-first）+ 卡。`aa3b83e`
- **v0.22 安全总览只读 SEC-001**：`/security/summary`（adapter-first）+ 卡。`583dcd5`
- **v0.23 功能/插件五档预设**：NATIVE/INITIAL/PRESET/ALL_ON/CUSTOM（`data/FeaturePreset.kt` + UiPrefs 持久化 + VM + 「我的·功能预设」卡 + 各卡可见性包裹；能力缺失仍置灰）。`f8587df`
- **v0.24 并行 4 流（按层）只读详情**：`/knowledge-bases/{id}/documents`、`/projects/{id}`、`/agents/{id}`；HostApi 三 DTO + VM + UI 详情 Dialog。`ce9e1b9` `f7e6cc0` `2bda0ae` `fab8e01`；接口契约 `7e69712`
- 验证（2026-12-22T21:4xZ）：契约 24/24、适配层 79/79、后端 66/66、JVM 198/198、assembleDebug OK
- 阻塞（未做）：NOTI-003 通知设置（需 PUT 写+契约）、记忆写（需 ADR）

### 增量2（知识库只读 / 通知详情 / 契约 v1.1 草约，2026-12-23）
- **KB-001 知识库列表只读**：适配层 `/knowledge-bases`（knowledgeProvider+归一化+能力 adapter-first）；HostApi `KnowledgeBase`+fetch/parse；VM `knowledgeView`+`loadKnowledge`；「我的·知识库（只读）」卡 + 统计行。`faa1058` `1db6640`
- **KB-002 知识库详情只读**：`GET /knowledge-bases/{id}`（NOT_FOUND→404）；`KnowledgeBaseDetail`+fetch/parse；VM `kbDetail`+`loadKnowledgeDetail`；知识库卡点条目→详情 Dialog。`ed171a0`
- **NOTI-002 通知详情**：点条目 Dialog（标题/正文/时间）；通知卡未读计数。`fcaa2e6` `13de699`
- **契约 v1.1 草约**：`contract-v1/host-adapter-contract.v1.1-draft.json`（只增 +10 端点 +5 能力键）+ 校验测试 4/4；**原冻结 1.0 未改**（基线仍 24/24），待拍板替换。`087e3b8`
- 验证（2026-12-23）：契约 24/24（草约 4/4）、适配层 69/69、后端 66/66、JVM 185/185、`assembleDebug` OK

### 增量（反馈细化 / 通知 / 引导 / 盘点，2026-12-22~23）
- 反馈域续：FB-003 详情 UI（Dialog）；FB-004/005/006 上报入口（Bug/异常/需求建议 预填类型）；FB-008 类型筛选；FB-009 评论补充（POST /feedback/tickets/{id}/comments，adapter-first 全链）；FB-012 客户端统计
- 通知域 NOTI-001 只读（/notifications 全链）+ NOTI-002 详情（点条目 Dialog）
- 文档：`docs/SPEC-feedback-domain.md`、`docs/SPEC-feedback-v017-interfaces.md`、`docs/SPEC-feature-presets.md`、`docs/PROPOSAL-app-presets-all-on.md`、`docs/GUIDE-SYSTEM.md`、`docs/HOST-CAPABILITY-CHECKLIST.md`；`auralink-config.all-on.json`、`tools/memory-compare.sh`
- 验证（2026-12-22T20:53Z）：契约 24/24、适配层 66/66、后端 66/66、JVM 182/182、`assembleDebug` OK
- 阻塞：APPR-FB 审批（需审批域 resource=feedback）；SAF 文件选择器

### v0.17 反馈/工单域（规格 v4 新增，逐切片落地）
- 规格：`docs/SPEC-feedback-domain.md`（19 页 + 用户 15 步 + 管理 14 步 + 6 审批规则）
- **FB-001 反馈列表只读**：适配层 `/feedback/tickets`（feedbackProvider 注入+归一化+能力 adapter-first）；App「我的·反馈」卡（四态）
- **FB-002 新建反馈**：适配层 `POST /feedback/tickets`（write 作用域 + Idempotency-Key + 字段白名单 + 幂等重放 + 201）；App 表单 UI（类型/标题/描述 + 提交 + 回执，VM 幂等键）
- **FB-003 反馈详情只读数据层**：适配层 `GET /feedback/tickets/{id}`（NOT_FOUND→404）；HostApi fetchFeedbackDetail + 解析（详情 UI 待补）
- 测试：适配层 47→**61/61**、JVM 167→**176/176**；契约 24/24、后端 66/66；`assembleDebug` OK
- **未做（待后续）**：FB-003 详情 UI、FB-007 附件上传（脱敏预览/审批，P0 最敏感）、APPR-FB-* 审批页、诊断包导出；均 adapter-first、待契约 JSON 正式收编

### v0.15 对话只读（适配层先行，待契约 v1.1 收编）
- 适配层：`GET /chats` 注入 `chatsProvider` + `normalizeChats`（丢弃无 id，全空 502）；capabilityTable 支持 adapter-first 能力（chats 恒发出，缺 provider→unavailable+NO_PROVIDER）
- App：`ChatInfo` DTO + `fetchChats` + `parseChats`；「收件箱」顶「对话（只读）」区（四态 + 能力门禁 + 重试）
- 测试：适配层 47→**50/50**、JVM 167→**169/169**；`assembleDebug` OK
- 决策：用户 2026-12-23 批准契约 minor v1.1（纯加法）+ IA 保 3 Tab（见 `docs/CONTRACT-MINOR-PROPOSAL-v1.1.md` §5）

### v0.13 只读扩域（C 类，部分完成）
- 适配层 readonlyRoutes 扩展：`/agents`、`/projects`、`/maintenance`（provider 注入 + normalize，无 id/空对象判非法 502，能力表联动）
- App：`AgentInfo`/`ProjectInfo`/`MaintenanceInfo` DTO + `fetchAgents/fetchProjects/fetchMaintenance` + 纯解析；「我的」增「智能体 / 项目（只读）」「服务状态（只读）」卡片（四态 + 能力门禁 maintenance/agents/projects）
- 测试：适配层 41→**47/47**、JVM 161→**167/167**；`assembleDebug` BUILD SUCCESSFUL
- **未做（阻塞）**：`FILE-001/002`（`/files/list` 需 root=宿主声明允许根，契约 v1 未暴露根来源，待契约 minor）
- 说明：UI 已接线（非仅数据层）；像素级未验（无真机/模拟器），以编译+解析单测为完成口径

### v0.11.3 外部应用入口（引导安装）
- 新增 `ParkApps`（纯逻辑，无 `android.*`）：目标包名、下载白名单（仅 `https://github.com/.../releases/download/...`）、清单解析（缺字段即抛，不造假）、ABI 择优、SHA-256 校验（长度非 64 一律不匹配）、存储预检（≥2×体积）、四态文案
- 新增 `ParkInstaller`（Android 侧）：`PackageManager` 真实四态探测 / 下载边写边算摘要 / 失败删文件 / FileProvider 交系统安装器 / 系统卸载 intent / 未知来源授权 intent / 读取外置清单（缺失 → `MANIFEST_MISSING`）
- `AuraLinkViewModel`：`refreshParkState/installPark/openPark/uninstallPark`，单飞、进度回调、失败细分错误码；不乐观标记已安装，回执后交真实探测
- UI：`ParkScreen` 独立页 + 「我的」`ParkInline` 卡片（四态一致）；下载/安装/卸载状态可见，卸载二次确认
- 清单 `assets/park-release.json` **不内置**：无真实发布信息时显示「未配置清单」，主按钮置灰
- Manifest：`REQUEST_INSTALL_PACKAGES` + FileProvider（仅暴露 `cache/park/`）
- 测试：`ParkAppsTest` 8 条（JVM 153 → **161/161**）；ADR 0009、`SPEC-v0.11.3.md`、`acceptance-v0.11.3.md`

### v0.11.2 模型 / 线路 / 用量只读投影
- 适配层接线契约既有 4 端点：`GET /providers`（仅名称/状态/类型/说明，**不含密钥**）、`GET /models`、`GET /usage`、`GET`+`PUT `/model-selection`（`scope` 必填；PUT 需 `Idempotency-Key` + `expectedVersion`，幂等重放、`VERSION_CONFLICT`→409、`SCOPE_NOT_DECLARED`/`LEVEL_NOT_ALLOWED`→400、`GLOBAL_SCOPE_FORBIDDEN`→403）
- 新增 provider 注入：`providersProvider`/`modelsProvider`/`usageProvider`（需 `get()`）与 `modelSelectionProvider`（需 `get()`+`put()`）；注入才 ready，否则 `NO_PROVIDER` 降级
- 归一化只留契约字段：无 `name` 的线路、无 `id` 的模型丢弃；`usage` 全空判非法（不当成「用了 0」）
- App：`HostApi` 增 `fetchProviders/fetchModels/fetchModelSelection/fetchUsage` + 4 个纯函数 parser；「我的」增「模型与用量」只读卡片（Tab 懒加载、能力门禁、任一端点失败整体失败）
- 测试：适配层 +6 条（现 **41/41**）、JVM +5 条（现 **153/153**）；契约 24/24、清单 15/15、后端 66/66
- 文档：新增 `docs/SPEC-v0.11.2.md`、`docs/acceptance-v0.11.2.md`

### v0.12 派活「目标书」（目标七问）
- 新增 `DispatchBrief`（`data/DispatchBrief.kt`，纯逻辑）：七字段 `BriefFields` + 单一定义的字段规格 `SPECS`（标签/提示/必填/单字段上限）、`compose`（固定段落顺序、只拼非空段、列表项去项目符号）、`issues`（必填与 2000 字上限，阻塞提交）、`suggestions`（不阻塞弱提示）、`title`（目的首行 ≤48，退化到完成态）、`withField`（按字段上限截断）
- 派活支持两种方式：`DispatchMode.PLAIN`（v0.3 直接写目标）/ `STRUCTURED`（结构化目标书）；切换不丢已填内容，切到结构化时用 `compose` 重算 `goal`
- `HostApi.dispatch(goal, idempotencyKey, title?)`：`title` 非空才写入请求体；适配层 `DISPATCH_FIELDS` 已受理（受理时用于重命名会话）
- `DispatchDialogs`：顶部模式切换 chip、按 `SPECS` 泛化渲染七项输入（必填标红）、`n / 2000` 实时计数、issues 红字 / suggestions 灰字、二次确认按模式切换文案
- 新增 `DispatchBriefTest` 12 条（JVM 136 → **148**；v0.11.3 的 `ParkAppsTest` 12 条尚未并入本树，合入后为 160）
- 文档：补 `docs/SPEC-v0.12.md`（本版先有代码后补规格，属补救欠账）；`README` / `STATUS` 同步
- 修复：`DispatchBriefTest` 的「超限」用例只填四项（1300 余字）根本超不过 2000，改为七项填满（2100 字）

### v0.11.1 多线路候选（一主机多地址 + 探测择优）

**数据层（P1）**
- 新增 `HostLines`（`data/HostLines.kt`）：地址归一化（复用 `HostUrl`）、线路类型推断（loopback/lan/tunnel/direct）、探测排序（priority → 最近成功 → 最久未试）、60 秒失败冷却、`invalid` 不探测、状态码映射
- 新增 `host_lines` 表与 `hosts.active_line_id`（DB v2 → v3）：一条主机可存多条候选地址，`UNIQUE(host_id,url)` 去重；迁移按 `base_url` 回填首选线路，历史远程明文 http 标 `invalid` 保留
- `HostStore` 增 `lines/activeLine/saveLine/removeLine/activateLine/recordProbe/ensurePrimaryLine`；`load()` 返回当前线路地址；`save()` 新主机自动补首选线路
- 修复 `upsertHost` 的 REPLACE 会清空 `active_line_id` 的隐患（现在显式带回）
- 修复多线路下的主机重复：`HostStore.save(url, token, hostId, hostName, savedHostId)` 已知主机**按 id** 更新；只有首次连接才按 `base_url` 做自然键
- `saveLine()` 编辑已有线路时保留 `last_status/last_ok_at/last_try_at`（REPLACE 不再清探测历史）

**探测接入（P2）**
- 新增 `HostProbe`（`data/HostProbe.kt`，纯逻辑）：`hostMismatch`（已记录 `serverHostId` 时 `/meta.hostId` 必须一致）、`classify`（404/405/410 → `not_adapter`，401/403 → `unauthorized`，网络失败 → `unreachable`，其它保留错误码）、`attemptsSummary`（逐条列已试线路与原因）、`switchedNotice`（换线非静默提示）
- `AuraLinkViewModel.connect()` 改为多候选：按线路顺序两阶段探测（`/meta` 判适配层与身份 → `/health` 判可用），成功写 `last_ok_at` 并切当前线路；失败写 `last_status/last_reason` 后试下一条
- 全部失败：`Connection.Unreachable` 带 `attempts`，连接页错误与断连卡片逐条显示原因，不用「未知错误」掩盖
- 换线重试复用既有 `Idempotency-Key` 策略（失败保留键，重连不改键）

**UI（P3）**
- `/connect` 增「已保存线路」区：连接/重试/编辑/删除/添加（地址、标签、优先级 0–999），线路状态（可用/不可达/非适配层/鉴权失败/身份不符/地址违规）直接可见
- 左栏主机卡显示当前线路标签；「我的」增线路表与「管理线路」入口
- 连上后若前面有失败线路，顶部显示「已切换线路：…」提示条（可点掉，非静默）
- 写操作确认框显示「目标主机 + 当前线路」（FR-8）
- 内置 WebView 以 `HostUrl.origin()`（scheme+host+有效端口）为 `key`：换线路换源即重建，不沿用旧源 cookie（FR-9）

**安全收口（随本版）**
- release 开启 R8（`isMinifyEnabled/isShrinkResources`）并补 OkHttp 平台 `-dontwarn` 与枚举兜底 keep 规则；缺签名 Secrets 时不再回退 debug 签名（debug keystore 口令公开，可被同 applicationId 覆盖安装）
- 内置 WebView 增站内导航白名单：只允许与当前 DSH 地址同源（scheme+host+有效端口）的 http/https，其余（`intent://`/`file://`/第三方 host）一律丢弃

**测试与文档**
- 新增 `HostProbeTest` 7 条、`HostUrlTest.origin` 1 条（JVM 128 → **136**）；`HostLinesTest` 11 条
- 新增 `docs/SPEC-v0.11.1.md`、`docs/acceptance-v0.11.1.md`、`docs/adr/0007-host-line-candidates.md`；`docs/DATA-MODEL.md` 补 `host_lines` 与 v2→v3 迁移；`docs/STATUS.md` / `README.md` 同步
- `tools/build-android-local.sh` / `tools/sync-shared.sh`：清理改为显式遍历（去掉 `find -exec rm -rf`，目标路径由变量拼出时更可控、便于审计）

### Backend M0
- 新建 `backend/`（Node ≥ 22 / ESM / 零第三方依赖）：HTTP 入口、traceId JSON 日志（敏感键/私钥块/Bearer 自动脱敏）、严格配置校验与敏感键拒绝（`CONFIG_SECRET_FIELD`）、配置历史快照与原子保存、`/health` 四检查项、`/metrics` 计数器注册表
- 仓库根新增 `auralink-config.json`（v1，不含密钥），初始化 `agent-memory/index.jsonl` 与 `config-history/`
- 测试 21 条（config/log/health/metrics/server）；CI 新增 `backend` job；`backend/README.md` 记录启动、环境变量、端点与安全约束
- 文档：新增 `docs/acceptance-backend-M0.md`，`docs/SPEC-backend-M0.md` 标记已实现

### Backend M1（可观测与安全底座）
- 新增 `src/audit.mjs` 追加式审计哈希链（seq/prevHash/hash，篡改可检出，损坏拒绝追加）与 `audit:verify` CLI
- 新增 `src/github.mjs`：GitHub App JWT（RS256）→ installation token（缓存/刷新/超时/错误分类）；`/health` github 项改为真实连通性检查（失败 degraded + 原因码）
- 新增 `POST /github/webhook`：HMAC-SHA256 验签、1MB 限制、输入校验、事件归一化、写审计链、返回 traceId；未配置密钥 503、坏签名 401、恶意 payload 400
- 新增 `src/validate.mjs`（路径穿越/非法引用/原型污染/超深超长/NUL）与 `src/rules.mjs`（受保护路径+白名单、既有测试保护、仅格式化开关、大改动保护）
- 后端测试 21 → **39**（audit 3、validate 4、rules 5、github 3、server 新增 3）；`docs/SPEC-backend-M1.md`、`docs/acceptance-backend-M1.md`

### Backend M2（稳定性与评审编排）
- 新增持久化任务队列（优先级 user_request > review > agent_auto、背压 QUEUE_FULL、重启恢复、失败重试/延迟释放、需求指纹去重）
- 新增熔断器（连续失败打开/冷却/半开单探测）与滑动窗口限流，接入 GitHub 客户端（`CIRCUIT_OPEN` / `RATE_LIMITED`）与提案生成
- 新增告警引擎（PR 连续失败、Webhook 错误窗口、巡检错误窗口、GitHub token 将过期/已过期；冷却去重；sink 可注入）
- 新增 PR 提案编排（注入 generator：生成→边界规则→建 PR→审计/指标/告警；熔断/限流延迟重试）与评审/CI 事件闭环（changes_requested 计数+审计+review 跟进队列，approved/merged/CI 失败）
- 新增 agent-memory 最小 JSONL 读写与读写指标；`/metrics` 业务计数埋点；`/github/webhook` 错误触发告警、合法事件调用评审处理并返回 `handled`
- 后端测试 39 → **66**（queue 6、breaker 3、ratelimit 2、alerts 3、memory 1、pipeline 7、github +3、server +2）；`docs/SPEC-backend-M2.md`、`docs/acceptance-backend-M2.md`

### Docs
- `docs/UI-REDESIGN-SHELL.md` 追加 §20「开发与运行」、§21「安全与权限」、§22「界面语言」、§23「远程 / 多主机」（不改写既有章节）：开发环境/启动构建/模型源接口接线（标示契约 minor 或后端独立接口）、版本与灰度、排障与 profile 备份回滚、观测与审计入口；凭据掩码、权限分级、写操作与清空上下文确认、幂等+expectedVersion、traceId 审计入哈希链、三类用量口径与降级原因码
- 新增 `docs/UI-REDESIGN-SHELL.md`：工具优先前端设计（底部三核心 + 左右侧栏 + 路由表 + 扩展机制）；补充宠物域（小屋/世界/记忆/生活/表达/设置 + 渠道接入 + 多模态看图/看视频/生图/说话），并在 `docs/ROADMAP-overall.md` 增补 v0.11b–v0.11d 排期
- README 版本状态对齐 v0.6.1：前端承载由「三模式」更正为「双模式（原生 / DSH 原生 Web）」，移除已下线的独立 SPA 描述，补齐 v0.4–v0.6 能力清单
- `docs/STATUS.md` 补 2026-12-22 复验证据（构建 20s；JVM 27/27、契约 21/21、适配层 26/26；镜像 122 文件哈希一致）与 GitHub 远端修正记录（`v6r5/AuraLink`）
- `docs/STATUS.md` 统一测试计数（JVM 27/27、契约 21/21、适配层 26/26，去掉残留的 23/23、24/24），并按本机实测校准 APK 体积/哈希（10,218,143 B、`d495d4b6…7227`），补 `--rerun-tasks` 全量重建证据（BUILD SUCCESSFUL 40s、41 任务全部 executed）
- `docs/ARCHITECTURE.md` 归档对齐 v0.7：功能范围表补 v0.4–v0.7（多主机/审计、双前端/探活、对话/入队、事件游标/审批接线），文件树补 `EventFeed.kt`、`HealthProbe.kt`、`UiPrefs.kt`、`WebScreen.kt`，质量表校准为 JVM 36/36 与适配层 29/29，D7 注明 ADR 0005 / A24 已部分撤销，演进路线改写为已交付项

### Tooling
- `tools/build-android-local.sh` 支持 `--src <共享存储目录>`：先同步到 `/root/.dsh-build` 再构建，产物按 `aapt2` 版本号命名回拷 `--out`（默认 `/sdcard/dsh/dist`）并写 `.sha256`；修复 versionName 自带 `-debug` 导致的 `-debug-debug` 重名
- 新增 `tools/sync-shared.sh push|pull|diff`：容器工程 ↔ `/sdcard/dsh/AuraLink` 备份与恢复（pull 时旧目录改名 `.bak-<时间戳>`），diff 为逐文件哈希
- 文档：`INSTALL.md` 增加「从共享存储构建」、`RUNBOOK-SELFCHECK.md` 增加「工程恢复」步骤
- `tools/sync-shared.sh diff` 修正误报：比较时排除 `.git`，与 `push` 的排除集合对齐（此前因镜像不含 `.git` 而恒报差异）

## [0.11.0] - 2026-12-22

### Added
- **记忆只读投影（全局记忆引擎）**：`GET /memory` 投影页 `/ext/memory`——摘要 + 条目列表 + 按 `kind` 筛选（真实计数）+ 只读导出文本（`buildMemoryExport`，不含 token，可复制到剪贴板）；`items=null`（宿主未提供）与空列表严格区分；App 不建第二套记忆库、不写入
- **宠物域 P0（小屋 / 表达 / 设置）**：`FeatureModule(id=pet, parentCore=ME)` 接入 `/ext/pet/{house,expression,settings}`；左栏三个子入口 + 右栏「宠物状态」+ 「我的」工作台卡「宠物小屋」；`pageTitles` 与 `defaultSubPath=house`（v0.10.1 壳的路由标题/默认页）
  - 小屋：Compose Canvas 2D 几何化身（颜色取自真实情绪）+ 名称（宿主人格优先、缺失回退本机名称）+ 6 情绪徽标（颜色 + 文字冗余）+ 互动按钮置灰（契约 v1 无写端点）
  - 表达：只读化身/情绪 + 输入框与图片/视频/生图/说话全部置灰并显示 `UNSUPPORTED`（不假发送）
  - 设置：本机名称保存（仅 `PetPrefs`，不写宿主）、皮肤单选（默认可选；大肥鱼两套 `PENDING_DECISION` 置灰并显示署名/许可/来源）、依赖与诊断
- **宠物本机外观偏好** `PetPrefs`（`pet_prefs` SharedPreferences：名称 + 皮肤 id）与 `PetSkinCatalog`（默认几何 / deepseek-standard / deepseek-chibi；`SKIN_ASSET_PENDING_DECISION` 原因码）
- **「我的」页与右栏摘要**：宠物小屋卡片（化身/名称/情绪/特征/进入小屋）与记忆摘要卡片；右栏「宠物状态」「记忆状态」区块（进入「我的」时懒加载三种只读投影）
- **适配层三端点接线**：`memoryProvider` / `personaProvider` / `emotionProvider`（`ctx.get` 或 config 注入）→ `GET /memory`、`GET /persona`、`GET /emotion` 返回归一化只读投影；未注入仍 `503 CAPABILITY_UNAVAILABLE + NO_PROVIDER`，provider 抛错/非法 → `502 UPSTREAM_UNAVAILABLE`；meta 能力表随注入情况 ready/unavailable
- 假宿主 `startMockHost({ memory, persona, emotion })` 同规则；`tools/dev-mock-host.mjs` 新增 `--memory` / `--pet`（演示记忆 3 条、小蓝人格 + calm 情绪）
- 单测：`ReadOnlyProjectionTest` 6、`ReadOnlyEndpointTest` 3、`PetDomainTest` 10（JVM 98 → **117**）；适配层 31 → **35**、契约 22 → **24**

### Changed
- `UiState` 新增 `memory`/`persona`/`emotion` 只读投影与 `pet`（本机外观偏好）；`loadMemory/loadPersona/loadEmotion` 先做能力门禁（能力非 ready 不发请求、直接显示原因）；重连成功重置为 `Idle`，切主机后旧响应丢弃（比对 hostUrl）
- 刷新按路由分派扩展到扩展页：`/ext/pet/*` 重取 persona+emotion，`/ext/memory` 重取 memory
- `FeatureRegistry`：`FeatureEntry.SidebarNav.subPath`、`FeatureRoute.defaultSubPath`、`FeatureModule.pageTitles`（扩展子路由标题与默认页；未登记回退模块标题）
- `MainActivity` 接入内置 `AppFeatures.registry` 与宠物/记忆回调；生产注册表由空表变为 pet + memory 两模块（底栏仍 3 项）
- versionCode 13 / versionName 0.11.0

### Docs
- 新增 `docs/SPEC-v0.11.md`、`docs/acceptance-v0.11.md`；README / STATUS / ROADMAP 同步

### Notes
- 真机界面（化身渲染、置灰原因码、筛选与导出、明暗主题）未验证，需安装 0.11.0 APK 后确认
- 宠物世界/记忆时间线/生活/皮肤素材（v0.11b）、多模态与模型余额（v0.11c）、渠道（v0.11d）未包含
- 真实 DSH 宿主尚无 persona/emotion/memory provider 注入；仅假宿主与单测路径可用

## [0.10.1] - 2026-12-22

### Added
- **工具优先壳（UI-REDESIGN-SHELL Phase 1–4）**：`ui/shell/AppShell.kt` 顶栏（返回/侧栏开关 + 标题 + 主机徽标 + 刷新 + 状态角标/离线标记）+ 固定 3 核心底栏（收件箱/任务/我的，角标仅真实 ready 数据）+ 响应式布局（<600dp 双模态抽屉、600–839dp 左栏常驻 + 右抽屉、≥840dp 双侧栏常驻；单抽屉；遮罩/返回键优先关抽屉；折叠为 72/56dp 图标栏）
- 左侧栏（当前主机卡 + 其它主机切换 + 派活/刷新 + 收件箱/任务筛选写路由 query + 本地审计/后端健康 + 扩展导航区「暂无扩展」）与右侧栏（主机状态 + 待办与队列 + 当前任务上下文快捷动作 + 最近活动前 5 条 + 快捷运维 + 扩展区块）
- 路由模型 `ui/shell/Route.kt`：`Route`（Inbox/Tasks/Me/TaskDetail/Audit/BackendHealth/Extension/NotFound）、`RouteCodec` path/query 编解码、`NavState` 返回栈（压栈/回退/清栈/上限 32）、`routeTitle`
- 扩展注册表 `ui/shell/FeatureRegistry.kt`：`FeatureModule` / `FeatureEntry`（SidebarNav/WorkbenchCard/ToolRow）/ 槽位与卡片上限 / 能力门禁（`CAPABILITY_UNAVAILABLE`、`CAPABILITY_NOT_READY:<key>:<status>`、`WRITE_SCOPE_REQUIRED`）/ 路由解析（Core/Extension/Unavailable/NotFound）/ `parentCore` 底栏归属；生产注册表为空，不预建业务页
- 任务状态筛选 `ui/shell/TaskFilters.kt`（全部/运行中/已暂停/已完成/失败；live/persisted 映射；未知筛选精确匹配），侧栏计数与列表共用
- 后端健康独立页 `/ops/backend-health`（「我的」保留入口按钮）；壳内 404 与扩展未注册/不可用原因码视图；`UiPrefs` 持久化左右侧栏折叠偏好
- 单测：`RouteTest` 29、`FeatureRegistryTest` 17、`TaskFiltersTest` 8（JVM 44 → **98**）

### Changed
- `UiState` 以 `nav: NavState` 替代 `tab` / `selectedTaskId` / `auditOpen` 字段（三者改为路由派生属性）；ViewModel 新增 `openRoute` / `navigateBack` / `openBackendHealth` / `toggleLeftSidebar` / `toggleRightSidebar`；连接成功回到当前核心根路由并清栈
- `HomeScreen` 移除旧 `Scaffold/TopAppBar/TabRow`，改为 `AppShell` + 按路由渲染；收件箱/任务支持筛选（无结果给「查看全部」；`all` 归一化为全部；不可用时显示原因码而非空态）；全局降级/离线/Keystore 警告条在连接后所有路由顶部统一显示
- 审查修复：刷新按路由分派且重连保留当前核心页/筛选；带 query 的核心根不算子页（不拦截返回，窄屏仍有 ☰）；模态抽屉选中即关闭、抽屉内「收起」即关闭；断点切换清空抽屉；抽屉内容加系统栏 insets；FAB 移入中间内容区不遮右栏；中屏左栏默认 72dp 图标栏；筛选计数/底栏角标仅在 availability ready 时给真实值；侧栏筛选不可用时置灰并显示原因码；断开连接保留界面偏好
- versionCode 12 / versionName 0.10.1

### Docs
- 新增 `docs/SPEC-v0.10.1.md`、`docs/acceptance-v0.10.1.md`；README / STATUS / ROADMAP 同步

### Notes
- 真机界面（窄/中/宽屏、抽屉、返回键、折叠持久化、明暗主题）未验证，需安装 0.10.1 APK 后确认
- 不引入 Navigation-Compose 或其它新依赖；不改契约、不新增权限

## [0.10.0] - 2026-12-22

### Added
- **设备 token 迁 Android Keystore（G-24 / H-18 App 侧）**：新增 `TokenCipher`（AES-256-GCM、随机 IV、`enc:v1:` 前缀）与 `TokenVault`（AndroidKeyStore，别名 `auralink_token_vault_v1`）；`HostStore` 保存密文、读取解密，旧版 SQLite/SharedPreferences 明文 token 首次读取自动迁移并清除旧明文
- **Keystore 降级**：不可用/加解密失败时磁盘不写明文、token 仅留内存并置位 `tokenStorageDegraded`，首页警告条提示重启后需重输
- **权限与隐私说明**：连接页新增说明与版本号；「我的 → 权限与隐私」列出仅 INTERNET 权限、token 加密保存、allowBackup=false、不申请存储/通讯录/位置/悬浮窗
- **依赖安全扫描（H-22）**：新增 `.github/dependabot.yml`（github-actions / backend npm / adapter npm / gradle）
- `TokenCipherTest` 5 条（JVM 44）

### Changed
- versionCode 11 / versionName 0.10.0
- `LocalDb.updateHostToken` 仅更新 token 列

### Docs
- 新增 `docs/SPEC-v0.10.md`、`docs/acceptance-v0.10.md`；README/STATUS/ROADMAP 同步

### Notes
- 真机 Keystore 迁移与降级提示未验证（需覆盖安装 0.10 后真机确认）

## [0.9.0] - 2026-12-22

### Added
- **traceId 全链路（v0.9）**：`HostApi` 每次请求携带 `X-Trace-Id` 并解析响应头回传值到 `ApiResult.Success/Failure.traceId`；适配层沿用合法 traceId/重生成并通过响应头回传，支持可选 `logger` 记录 `adapter.request`；连接/事件断档/outbox/探活等本地审计写入 traceId
- **本地审计查看页（只读）**：我的 → 本地审计；类型与时间窗筛选（全部/1h/24h/7d）、空态/无匹配区分、导出文本预览+复制剪贴板
- **后端 `/health` 分项展示**：我的 → 后端健康（PR Agent）；后端地址可编辑并持久化（默认 `http://127.0.0.1:8787`），调用后端 `/health` 展示总状态/版本/四项检查（agent/config/memory/github），失败明确报错
- 本地审计 SQLite 升至 v2：`audit` 表新增 `trace_id` 列，v1→v2 用 `ALTER TABLE` 保留历史记录；`AuditEntry` 新增 `traceId`
- `HostApiTest` 新增 2 条（traceId 请求/响应、`parseBackendHealth`）；适配层新增 1 条（共 31）

### Changed
- versionCode 10 / versionName 0.9.0
- JVM 单测 37→39、适配层测试 30→31

### Docs
- 新增 `docs/SPEC-v0.9.md`、`docs/acceptance-v0.9.md`；README/STATUS/ROADMAP-overall 同步

### Notes
- 真机审核通过（Mock 宿主 3999 + 后端 8787）：待审批、本地审计 trace/筛选/导出、后端健康分项、审批决定、任务/事件流/对话回归均正常（用户确认「全部正常」；无截图，Shizuku/白名单不可用）

## [0.8.0] - 2026-12-22

### Added
- **审批队列（v0.8）**：收件箱 Tab 顶部新增「待审批」区；点选条目展开同意/拒绝操作，拒绝理由必填（≤1000 字），决定前二次确认
- `HostApi.fetchApprovals()` / `ApprovalPage` / `ApprovalItem`，解析 `GET /approvals` 队列；新增 `HostApiTest` 1 条（共 22 条）
- 审批决定失败处理：`409 VERSION_CONFLICT` / `ACTION_NOT_ALLOWED` 说明原因并重取队列；`503 CAPABILITY_UNAVAILABLE` 保持不可用态；网络不可达时入本地 `outbox`（复用同一幂等键重放）
- 适配层插件 `index.js`：支持从 `ctx.get('approvalProvider')` 或 `config.approvalProvider` 注入审批提供方；取不到保持 `unavailable + NO_PROVIDER`
- `tools/dev-mock-host.mjs --approvals`：注入 2 条示例审批（`ap-demo-1` / `ap-demo-2`）供真机冒烟；默认仍 503
- 契约测试新增 mock-host 审批注入用例 1 条（共 22 条）；适配层测试新增插件接线用例 1 条（共 30 条）

### Changed
- versionCode 9 / versionName 0.8.0
- 审批队列无 provider 时显示原因码 `NO_PROVIDER`，不用空列表冒充「没有待审批」

### Docs
- 新增 `docs/acceptance-v0.8.md`，`docs/SPEC-v0.8.md` 标记已实现；`STATUS.md` / `README.md` 校准到 v0.8.0 与测试计数（JVM 37、契约 22、适配层 30）

### Notes
- 真实宿主审批数据源仍需宿主侧注入 provider；`--approvals` 仅演示用
- 真机界面核对与离线入队重放的真机注入验证未完成（`phone_sh` 不可用）

## [0.7.0] - 2026-12-22

### Added
- **事件流增量刷新（G-46）**：任务 Tab 通过 `GET /events` 游标拉增量（首调只建基线、按 id 去重、最多 100 条；`gap` 断档提示 + 全量重取；失败保留游标）；前端状态机 `EventFeed` 纯函数化，新增 7 条单测
- **适配层 `GET /events`**：会话快照差分产出 `task.created` / `task.updated` / `task.removed`；`ev:<seq>` 游标、`limit` 默认 50 / 上限 100、内存 500 条、断档返回 `gap`；`events` 能力与 `tasks` 同源 ready（只读）
- **适配层审批提供方注入**：`GET /approvals`、`GET /approvals/{id}`、`POST /approvals/{id}/decision` 走注入的 `approvalProvider`；未注入时 503 `NO_PROVIDER`
- `HostApi.fetchEvents()` / `HostEvent` / `EventPage`，新增 2 条单测

### Changed
- versionCode 8 / versionName 0.7.0（`-debug` 后缀由构建脚本追加）
- `approvals` 能力在未注入提供方时原因码由 `UNSUPPORTED` 改为 `NO_PROVIDER`（更准确，不误导为契约不支持）
- 适配层测试 26 → 29；JVM 单测 27 → 36

### Docs
- 新增 `docs/SPEC-v0.7.md`、`docs/acceptance-v0.7.md`；`docs/STATUS.md` 记录 v0.7.0 全量重建证据（BUILD SUCCESSFUL 36s；APK `154a23eb…b77d`）；`README`、`GAP-BACKLOG`、`UI-SCHEME` 同步

### Notes
- 仍不做 WebSocket / SSE 推送与后台轮询（ADR 0004）；真机事件流验收未完成（`phone_sh` 不可用）

## [0.6.1] - 2026-12-22

### Changed
- **前端模式收窄为两种**（用户要求）：「原生界面（默认）」+「DSH 原生 Web」；**移除独立 SPA 模式**与其地址输入
- 旧版本存过 `front_mode="spa"` 的偏好自动回落为原生界面（无迁移脚本、无脏状态）
- `UiPrefs` 去掉 `spaUrl` 读写；`MainActivity` 分支简化为二选一；文案同步（「宿主 Web」→「DSH 原生 Web」）
- 文档同步：[UI-SCHEME](docs/UI-SCHEME.md)、[ADR 0005](docs/adr/0005-webview-frontend-modes.md)、[OPEN-QUESTIONS](docs/OPEN-QUESTIONS.md) Q1

### Notes
- 自定义前端改走宿主侧（见 `CUSTOM-FRONTEND.md`），App 不再承载第三方 SPA

## [0.6.0] - 2026-12-22

### Added
- **自研对话面板**（原生）：任务详情「对话（自研面板）」可对当前任务追加消息，带幂等键、失败保留同键重试
- **契约 minor 扩展** `POST /tasks/{taskId}/messages`（适配层已实现：write 作用域 + 幂等 + 字段白名单 + text 1–4000 + 会话存在性 + `sessionController.prompt`），新增 2 条适配层测试（共 26/26）
- `HostApi.sendMessage()` / `postRaw()`（后者供待发队列重放）
- **断网入队**：派活/任务动作/审批/对话在网络失败时写入本地 `outbox`，UI 明示「已加入待发队列（未生效）」
- 文档：[UI-SCHEME](docs/UI-SCHEME.md)（原生壳 + 网页双模式 + 自研对话面板）、SPEC/acceptance v0.6

### Notes
- 待发队列**自动重放尚未接**（只入队）；`flushOutbox` 留待下一轮
- 对话面板暂无流式输出（需 `/events` 或 SSE，G-46）

## [0.5.0] - 2026-12-22

### Added
- **前端承载三模式**（用户拍板 Q1-B，ADR 0005，部分取代 D7）：「原生界面（默认）/ 宿主原生 Web / 独立 SPA」，入口在「我的 → 界面承载」
- `WebScreen`：系统 WebView 全屏承载，顶部「返回原生 / 重新加载」，主文档失败显示错误页；不注册 JS 接口、不注入 token、`allowFileAccess=false`、地址复用 `HostUrl` 规则
- `UiPrefs`：只存 UI 偏好（front_mode / spa_url）
- **前台健康探测**（G-21）：`HealthProbe`（指数退避 60s→5min，连续 3 次失败判离线）+ 成功恢复时识别；离线时顶部横幅提示，探活只在页面可见时跑（不做后台轮询）
- **实例徽标**：本机回环显示「本机」，其余「远程」（G-23）
- 4 条新单测（退避/封顶、离线阈值与恢复、reset、回环判定与徽标），JVM 单测共 27 条

### Changed
- 版本号 0.4.0 → 0.5.0（versionCode 4 → 5）
- D7 标记「已部分撤销」；决定表追加 A24；OPEN-QUESTIONS Q1 标记已拍板

## [0.4.0] - 2026-12-22

### Added
- **多主机**：SQLite `hosts` 表（分组/网络标签/最近状态），「我的」Tab 列出已保存主机并可一键切换（`switchHost`），当前主机有「当前」标记
- **本地审计**：连接成功/失败写入 `audit` 表（不含 token、提示词截断），供后续审计面板使用
- **断网写队列基础**：`outbox` 表（幂等键唯一 + 指数退避 + 只有 pending 会重试）
- **旧数据迁移**：v0.1–v0.3 的 SharedPreferences 连接信息首次启动自动迁入 `hosts`
- 文档四件套：[ARCHITECTURE](docs/ARCHITECTURE.md)（需求/架构/选型/文件结构）、[DATA-MODEL](docs/DATA-MODEL.md)（SQLite Schema）、[API-DESIGN](docs/API-DESIGN.md)（47 端点/鉴权/幂等/错误码）、[INSTALL](docs/INSTALL.md)（构建与安装）
- [OPEN-QUESTIONS](docs/OPEN-QUESTIONS.md)（待拍板 15 项，每条带默认值）、[REPO-SETUP](docs/REPO-SETUP.md)（仓库命名/分支/发布/合规）

### Changed
- 版本号 0.3.0 → 0.4.0（versionCode 3 → 4）
- `.gitignore` 补 `rootfs/`、`local.env`、`token.txt`、`*.apk`、`*.aab` 兜底

### Notes
- 主机切换不做多连接并行（A23）；token 仍明文入库，Keystore 迁移未做（G-24）

## [0.3.0] - 2026-12-21

### Added
- 写路径（App）：派活 FAB + 表单 + 二次确认；任务动作（暂停/继续/停止，停止不可逆提示）；审批同意/拒绝（拒绝必填理由）
- `HostApi`：`dispatch()` / `taskAction()` / `approvalDecision()`，统一 `post()` 携带 `Idempotency-Key`；`DispatchResult` / `TaskActionResult` / `ApprovalResult`
- 一次性幂等键：失败复用同键重试、成功后换新键；能力非 ready 时按钮置灰且不发请求；写成功后重新拉取受影响数据（不做乐观更新）
- 5 条写路径单测（409 幂等冲突、VERSION_CONFLICT、expectedVersion、拒绝理由），JVM 单测共 23 条

### Adapter
- `POST /dispatch`：校验幂等键 → `sessionController.create()` → `prompt(mode='queue')` → 201 `{taskId}`
- `POST /tasks/{id}/actions`：只实现 `stop`（`sessionController.cancel()`），`pause`/`resume` 如实 503 `UNSUPPORTED`
- 幂等回执进程内 24h 窗口：同键同体重放附 `Idempotency-Replayed: true`，同键异体 409 `IDEMPOTENCY_KEY_REUSED`
- `/meta` 按依赖动态声明 `dispatch` ready+writable 与 `tasks` writable；适配层测试 24/24

### Docs
- `docs/tasks-v0.3.md`、`docs/acceptance-v0.3.md`、`docs/SPEC-adapter-v0.3.md`
- `docs/adr/0004-events-channel-cursor-over-websocket.md`：事件走游标 `GET /events`，v0.3 不引入 WebSocket
- `docs/DEPLOYMENT-GUIDE.md`：手机端部署与运维指南（安装/权限、沙箱部署、远程配对、保活、安全、日常运维、两套形态边界）
- `docs/UPGRADE-GUIDE.md`：三条升级线（App / 三层运行环境 / 远程插件）+ 备份与回滚
- `docs/MAINTENANCE-CHECKLIST.md`：月度维护清单与验收标准
- `docs/GAP-BACKLOG.md` + `docs/gaps/01–04`：缺口总表（G-01…G-49，C/D/B/A 分类，跨册 P0、路线图、契约 minor 清单、不可解清单）
- `docs/RUNBOOK-SELFCHECK.md` + `tools/auralink-selfcheck*.sh`：自检与兜底链（只读自检、可疑 patch 只改名不删除）
- `docs/CUSTOM-FRONTEND.md`：自定义宿主前端三条路线 + 独立 SPA 维护分工（DSH 侧/前端侧分开管）
- `docs/PRODUCT-PAGES.md`：六页页面清单归属（原生可做/需宿主/D7 WebView 分叉），含「我的」Tab 原生补强方案
- 决定表追加 A18–A20、开放项 O6–O8

### Notes
- 审批与收件箱在宿主侧仍无数据源，UI 只显示原因码（不伪造队列）
- 事件实时推送不在本版：按 A19 用游标拉取 + 刷新入口
## [0.2.0] - 2026-12-21

### Added
- 只读投影：收件箱 Tab（分类 + 条目 + 不可用原因）、任务 Tab（列表 + 空态语义 + `nextCursor` 加载更多）
- 任务详情：overview + messages / subtasks / outputs，按块展示 availability 与原因码
- `/meta` 能力门禁：能力非 ready 时不发请求，直接显示原因
- `HostApi` 新增 `fetchInbox()` / `fetchTasks(cursor)` / `fetchTask(id)` 与容错解析；`LoadState` 区分 Idle/Loading/Ready/Failed
- 5 条新单测（收件箱分类、任务分页、详情块、taskId 编码、503 能力不可用）；JVM 单测共 18 条
- 文档：`docs/SPEC-v0.2.md`、`docs/plan-v0.2.md`

### Adapter
- 适配层 `/tasks`、`/tasks/{id}`：基于 DSH `sessionQuery` 把会话映射为任务；`/meta` 动态标记 tasks ready（只读）；`/inbox` 仍 503 UNSUPPORTED；新增 6 条测试（共 16 条通过）
### Notes
- 仍只读、只发 GET；写路径不在本版
- 适配层 v0.1 尚未实现 `/inbox`、`/tasks`（返回 503 UNSUPPORTED），需宿主侧后续补齐

### Added
- 宿主适配层 `adapters/auralink-host-adapter/`（DSH 插件，`/meta` + `/health` + 鉴权 + 版本协商；未实现端点 503）
- 本地联调假宿主固定端口脚本 `tools/dev-mock-host.mjs`
- 本地验证：`compileDebugKotlin` 通过、JVM 单测 13/13、适配层单测 10/10
- 本地 APK 构建打通：`tools/build-android-local.sh`（qemu-x86_64 运行 Google x86_64 aapt2），`assembleDebug` 产出 `dev.auralink.debug` APK
- 本地 `assembleRelease` 通过（lintVital + 打包），产出 debug 证书签名的内测 release APK（6.92 MB），副本在 `/sdcard/dsh/dist/`

### Fixed
- `HostMeta` / `HostHealth` 补上 `availability`，修复 HomeScreen 编译错误

## [0.1.0] - 2026-12-21

### Added
- 原生 Compose 壳：连接页 + 三 Tab 工作台壳（收件箱 / 任务 / 我的）
- 宿主连接：`/host-adapter/v1` 的 `GET /meta`、`GET /health`
- 连接信息本地持久化、启动自动重连、失败可重试 / 更换主机
- 能力表与降级原因展示；不可用能力明确标注
- 契约 v1 测试与假宿主纳入 CI；单元测试覆盖 URL 校验与响应解析
- GitHub Actions：CI（契约测试 + 单测 + debug APK）、Release（tag 触发，签名可选）
