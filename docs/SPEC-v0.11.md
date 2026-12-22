# SPEC v0.11 — 记忆只读投影 + 宠物域 P0

> 状态：已实现 · 2026-12-22 · 依据 `docs/ROADMAP-overall.md` v0.11、`docs/UI-REDESIGN-SHELL.md` §10 / §10.6 / §11
> 范围：只消费**契约 v1 已有的三个只读端点** `/memory`、`/persona`、`/emotion`；不新增契约端点、不新增第三方依赖、不改底栏。

## 1. 目标

把「记忆」与「宠物」作为 `FeatureRegistry` 扩展模块接入 v0.10.1 的壳：

1. 记忆：全局记忆**只读投影**页（摘要 + 条目 + 类型筛选 + 导出文本），不建第二套记忆库、不写入。
2. 宠物域 P0：宠物小屋、表达、宠物设置三页；2D 化身 + 6 情绪投影；名称/外观为本机偏好。
3. 「我的」页宠物小屋卡片 + 记忆摘要卡片；右栏「宠物状态」「记忆状态」摘要区块。
4. 宿主侧（适配层 + 假宿主）把三个端点从「503 UNSUPPORTED 占位」变成**可注入 provider 的真实接线**，未注入时仍是 `NO_PROVIDER`（不伪造）。

写能力（互动/表达发送/设置保存到宿主/记忆写入）契约 v1 没有端点：一律置灰 + 原因码 `UNSUPPORTED`，不提供假发送、假情绪、假成长。

## 2. 功能需求

### 2.1 宿主侧（适配层 + 假宿主）

| 编号 | 需求 |
| --- | --- |
| FR-1 | 适配层 `createAdapterHandler` 的 `services` 新增可选 `memoryProvider` / `personaProvider` / `emotionProvider`（各自要求有 `get()`）；类型不符视为未注入。`index.js` 从 `ctx.get('memoryProvider'\|'personaProvider'\|'emotionProvider')` 取，回退 `config.*`。 |
| FR-2 | 能力表：provider 注入 → `memory`/`persona`/`emotion` 为 `ready`（只读、`writable=false`）；未注入 → `unavailable` + `reasons:['NO_PROVIDER']`。 |
| FR-3 | `GET /memory`、`GET /persona`、`GET /emotion`：未注入 → 503 `CAPABILITY_UNAVAILABLE` + `details.reason='NO_PROVIDER'`；provider 抛错或返回非法结构 → 502 `UPSTREAM_UNAVAILABLE`；成功 → 200 契约外壳（`availability.source` 分别为 `memoryProvider`/`personaProvider`/`emotionProvider`）。 |
| FR-4 | 归一化（不透传 provider 内部结构）：`memory` 保留 `summary`（字符串）与 `items`（可选；逐项 `text`/`content`/`summary`/`title` 取文本、无文本丢弃；可选 `id`/`kind`(`type`)/`at`(ISO 化)/`tags`(去重非空)/`scope`）；`persona` 保留 `name`/`summary`/`traits`；`emotion` 必须有 `mood`(`emotion`/`state`)，否则视为非法（不伪造情绪）。 |
| FR-5 | 假宿主 `startMockHost({ memory, persona, emotion })` 同规则归一化与 503/502；`meta` 按注入情况给出 ready/unavailable。`tools/dev-mock-host.mjs` 新增 `--memory`、`--pet`（各注入演示数据，可叠加 `--approvals`）。 |

### 2.2 App 数据层

| 编号 | 需求 |
| --- | --- |
| FR-6 | `HostApi.fetchMemory()/fetchPersona()/fetchEmotion()` 走 `/host-adapter/v1/{memory,persona,emotion}`，沿用 Bearer + `X-Contract-Version` + `X-Trace-Id`；错误外壳（含 503 + `NO_PROVIDER`）映射为 `ApiResult.Failure(reason)`。 |
| FR-7 | DTO `MemoryPage(summary, items?, availability)`（`items=null` 与空列表严格区分）、`MemoryItem`、`Persona`、`Emotion(mood?, intensity?, updatedAt?, reason?)`；解析只读投影字段，缺失即缺省，不由 App 推算。 |
| FR-8 | `UiState` 新增 `memory`/`persona`/`emotion`（`LoadState`）与 `pet: PetUi(name, skinId)`；`loadMemory()/loadPersona()/loadEmotion()` 先做能力门禁（能力非 ready 直接 `Failed(原因)`，不发请求），成功/失败写回；重连成功重置为 `Idle`，切主机后旧响应丢弃（比对 hostUrl）。 |

### 2.3 App 界面

| 编号 | 需求 |
| --- | --- |
| FR-9 | 注册 `FeatureModule(id="pet", parentCore=ME)`：左栏「宠物小屋 / 表达 / 宠物设置」（各带子路径）与右栏「宠物状态」区块、`ME_AFTER_TOOLS` 工作台卡「宠物小屋」；`pageTitles` 提供 house/expression/settings 标题；`defaultSubPath="house"`。注册 `FeatureModule(id="memory", parentCore=ME)`：左栏「记忆」、右栏「记忆状态」、工作台卡「记忆摘要」。底栏仍固定 3 项。 |
| FR-10 | 宠物小屋 `/ext/pet/house`：2D 化身（Compose Canvas 几何脸，颜色取自真实情绪）+ 名称（宿主人格优先，缺失回退本机名称）+ 6 情绪徽标（颜色+文字）+ 快捷互动（摸摸/喂食/安慰置灰，显示契约未提供原因）+ 外观摘要 + 快捷入口（表达/记忆/设置）。 |
| FR-11 | 表达 `/ext/pet/expression`：只读展示化身/情绪；输入框与图片/视频/生图/说话全部置灰并显示 `UNSUPPORTED` 说明（契约 v1 无写端点，不假发送）。 |
| FR-12 | 宠物设置 `/ext/pet/settings`：本机名称保存（仅写 `PetPrefs`，不写宿主）、皮肤单选（默认几何化身可选；大肥鱼两套 `PENDING_DECISION` 置灰并显示原因码与署名/许可/来源）、依赖与诊断（persona/emotion/memory 状态 + 互动写能力 UNSUPPORTED + 皮肤素材 PENDING_DECISION）。 |
| FR-13 | 记忆页 `/ext/memory`：摘要、条目列表、按 kind 筛选（真实计数）、`buildMemoryExport` 生成只读导出文本并可复制（不含 token）；`items=null` 显示「条目未提供」，空列表显示「暂无记忆条目」，两者不混同。 |
| FR-14 | 「我的」页：`WorkbenchSlotHost` 渲染宠物小屋卡片（化身 + 名称 + 情绪 + 特征 + 进入小屋）与记忆摘要卡片（摘要 + 条数 + 打开记忆）；右栏「扩展」区渲染宠物状态摘要（化身/名称/情绪/打开小屋）与记忆状态摘要（摘要/条数/打开记忆）。进入「我的」时懒加载三项只读投影。 |
| FR-15 | 刷新按路由分派：在 `/ext/pet/*` 刷新重取 persona+emotion，在 `/ext/memory` 刷新重取 memory。壳顶栏标题取模块 `pageTitles`（未登记回退模块标题）。 |

## 3. 非功能需求

- **不伪造**：情绪只来自 `/emotion`（缺失显示「情绪未提供」，不按时间/互动推算）；记忆不建本地副本、不写宿主；写操作一律 `UNSUPPORTED` 置灰；皮肤素材未决就置灰，不装假素材。
- **降级明确**：能力未注入/未声明 → 页面与卡片显示原因码（`NO_PROVIDER` / `CAPABILITY_UNAVAILABLE` / `UNSUPPORTED` / `SKIN_ASSET_PENDING_DECISION`）。
- **安全**：不新增权限与依赖；不打印 token；导出文本不含 token；本机名称/皮肤仅存 SharedPreferences。
- **视觉**：沿用既有 Material3 语义色与 `SectionCard/InfoRow/FilterChipButton`，情绪色取 `WbEmotion`；可点击行 ≥44dp。

## 4. 范围外

- 宠物世界 / 宠物记忆时间线 / 宠物生活 / 皮肤换装素材打包（v0.11b）。
- 多模态（看图/看视频/生图/说话）与模型/余额（v0.11c）；渠道接入（v0.11d）；悬浮窗（v0.11e）。
- 记忆写入、记忆删除、宠物互动写端点：契约 v1 未定义，需契约 minor + ADR，不在本版。
- 大肥鱼素材内置/按需下载方式仍待用户拍板。

## 5. 验收

| 编号 | 断言 | 证据 |
| --- | --- | --- |
| AC-1 | 适配层与假宿主三端点接线正确（未注入 503 NO_PROVIDER / 注入 ready / 归一化 / 502） | 适配层测试 35/35、契约测试 24/24 |
| AC-2 | App 三端点解析与请求头、降级映射 | `ReadOnlyProjectionTest` 6 条、`ReadOnlyEndpointTest` 3 条 |
| AC-3 | 宠物域纯逻辑（情绪标签、导出、皮肤清单、模块注册与子路径解析） | `PetDomainTest` 10 条 |
| AC-4 | 构建与全量测试 | 见 `acceptance-v0.11.md` |
| AC-5 | 演示路径可跑（`dev-mock-host --memory --pet`） | 冒烟输出：`/meta` 三项 ready、`/memory` 3 条、`/persona` 小蓝、`/emotion` calm |
| AC-6 | 真机界面（小屋/表达/设置/记忆页、右栏摘要、明暗主题） | **未验证**（需安装 0.11.0 APK） |