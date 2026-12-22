# SPEC v0.11.2 — 模型 / 线路 / 用量只读投影

> 状态：**已实现**（2026-12-23）。范围：适配层接线 4 个契约端点 + App 「我的」只读卡片。不改契约、不新增依赖。
> 验证：JVM **153/153**、契约 24/24、清单 15/15、适配层 **41/41**、后端 66/66；`assembleDebug` BUILD SUCCESSFUL。

## 1. 目标

把契约 v1 已声明但适配层未实现的三类只读能力接上，并在 App 侧按当前主机只读展示：

| 端点 | 能力 | 语义 |
| --- | --- | --- |
| `GET /providers` | `providers` | API 线路列表（仅名称/状态/类型/说明，**不含密钥**） |
| `GET /models` | `models` | 模型目录（id/名称/可用性/是否免费/推理等级/风险提示） |
| `GET /usage` | `usage` | 用量与额度（source/period/used/quota/unit/updatedAt，缺字段为 null） |
| `GET`/`PUT /model-selection` | `model-selection` | 当前选择读写（`scope` 必填，PUT 需 `Idempotency-Key` + `expectedVersion`） |

## 2. 功能需求

| 编号 | 需求 | 状态 |
| --- | --- | --- |
| FR-1 | 适配层注入 `providersProvider`/`modelsProvider`/`usageProvider`（只需 `get()`）与 `modelSelectionProvider`（需 `get()`+`put()`）；类型不符视为未注入 | ✅ |
| FR-2 | 能力表：注入即 ready；未注入标 `unavailable` + 原因 `NO_PROVIDER`；`model-selection` 注入时同时进 writable | ✅ |
| FR-3 | 三个只读端点复用既有 `handleReadonlyProjection` 模式：无 provider → 503 `CAPABILITY_UNAVAILABLE`；provider 抛错或返回非法 → 502 `UPSTREAM_UNAVAILABLE` | ✅ |
| FR-4 | 归一化只保留契约字段；`providers` 无 `name` 丢弃，`models` 无 `id` 丢弃，`usage` 全空判非法（不当成「用了 0」） | ✅ |
| FR-5 | `GET /model-selection` 缺 `scope` → 400 `VALIDATION_FAILED`/`SCOPE_NOT_DECLARED` | ✅ |
| FR-6 | `PUT /model-selection`：需 `Idempotency-Key`（否则 400 `IDEMPOTENCY_KEY_REQUIRED`）、需整数 `expectedVersion`（否则 400 `EXPECTED_VERSION_REQUIRED`）、字段白名单外 → 400 `UNSUPPORTED_FIELD` | ✅ |
| FR-7 | `PUT` 幂等：同键同体重放回放原回执（响应头 `idempotency-replayed: true`），同键异体 → 409 `CONFLICT`/`IDEMPOTENCY_KEY_REUSED` | ✅ |
| FR-8 | provider 错误码映射：`SCOPE_NOT_DECLARED`/`LEVEL_NOT_ALLOWED` → 400；`GLOBAL_SCOPE_FORBIDDEN` → 403 `FORBIDDEN`；`VERSION_CONFLICT` → 409 `CONFLICT`；其它 → 502 | ✅ |
| FR-9 | App：`HostApi` 增 4 个取数与解析；`usage` 缺字段保持 null（不填 0） | ✅ |
| FR-10 | App：「我的」增「模型与用量」卡片，进入 Tab 懒加载；能力未就绪显示原因、不发请求；**任一端点失败整体失败**，不展示半截数据 | ✅ |

## 3. 非功能需求

- **不伪造**：缺字段留 null；无 provider 时显示 `NO_PROVIDER`，不用空列表冒充「没有线路/模型」。
- **零密钥**：`/providers` 只透出名称/状态/类型/说明，归一化显式丢弃未知字段，杜绝密钥外泄。
- **不改契约、不新增依赖**：端点与字段全部来自契约 v1 既有声明。
- **可单测**：解析与归一化均为纯函数，Node 测试与 JVM 测试双覆盖。

## 4. 实现要点

| 文件 | 改动 |
| --- | --- |
| `adapters/auralink-host-adapter/lib/handler.js` | provider 解析 4 个；能力注册；`normalizeProviders/Models/Usage`；`readonlyRoutes` 增 `/providers` `/models` `/usage`；新增 `handleModelSelection`（GET/PUT）；`MODEL_SELECTION_FIELDS`；分派钩子放在只读路由之前 |
| `adapters/auralink-host-adapter/index.js` | `readInjected(...) \|\| config.*` 注入 4 个 provider 并传入 `services` |
| `adapters/auralink-host-adapter/test/models.test.mjs` | 新增 6 条：未注入 503×3 + meta unavailable；归一化与 ready；usage 缺字段与非法；GET 缺 scope；PUT 缺键/缺版本/成功/重放；`VERSION_CONFLICT` → 409 |
| `app/src/main/java/dev/auralink/data/HostApi.kt` | `ProviderInfo/ModelInfo/ModelSelection/UsageInfo`；`fetchProviders/fetchModels/fetchModelSelection/fetchUsage`；对应 4 个 parser |
| `app/src/main/java/dev/auralink/ui/AuraLinkViewModel.kt` | `ModelsOverview`；`UiState.modelsView`；`loadModels()`（能力门禁 + 全有或全无）；`modelsJob`；Tab 懒加载；连接成功重置 |
| `app/src/main/java/dev/auralink/ui/HomeScreen.kt` | MineTab 增 `modelsView` 参数与「模型与用量」卡片（Idle/Loading/Failed/Ready 四态） |
| `app/src/test/java/dev/auralink/data/ModelsProjectionTest.kt` | 新增 5 条解析测试（含「无 id 不当作模型」「usage 缺字段为 null」） |

## 5. 验收

| 编号 | 断言 | 证据 | 状态 |
| --- | --- | --- | --- |
| AC-1 | 未注入 provider：三端点 503 `CAPABILITY_UNAVAILABLE`/`NO_PROVIDER`，`/meta` 四项能力 `unavailable` | `models.test.mjs` | ✅ |
| AC-2 | 注入后：`/providers` `/models` 归一化正确、能力 ready | `models.test.mjs` | ✅ |
| AC-3 | `usage` 只回宿主给的字段；全空 → 502 | `models.test.mjs` | ✅ |
| AC-4 | `model-selection` GET 缺 scope → 400 `SCOPE_NOT_DECLARED` | `models.test.mjs` | ✅ |
| AC-5 | PUT 缺幂等键/缺 expectedVersion 被拦；成功可重放且不重复调用 provider | `models.test.mjs` | ✅ |
| AC-6 | provider `VERSION_CONFLICT` → 409 `CONFLICT` | `models.test.mjs` | ✅ |
| AC-7 | App 解析：providers/models 丢弃脏项、usage 缺字段为 null、空 items 为空列表 | `ModelsProjectionTest`（5 条） | ✅ |
| AC-8 | 不回归：JVM 153/153、契约 24/24、清单 15/15、适配层 41/41、后端 66/66；`assembleDebug` 成功 | 构建日志 | ✅ |
| AC-9 | 真机：`/meta` 四项能力 ready 时「我的」显示线路/模型/用量；provider 缺失时显示原因 | 真机 | ⏳ 未验证 |

## 6. 未做 / 边界

- **未做** `PUT /model-selection` 的 App 侧写入口：契约要求 `scope` 由宿主声明，App 目前不知道合法 scope，故只做只读展示；写入口待宿主提供 scope 声明或契约 minor 后再做。
- **未验证**：真机渲染与窄屏布局（容器无屏宽模拟）。
- `usage` 的 `availability=partial` 语义：本切片要求三端点全成功才展示，未做字段级 partial 提示。
