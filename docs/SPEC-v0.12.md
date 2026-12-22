# SPEC v0.12 — 派活「目标书」（目标七问）

> 状态：**已实现**（2026-12-22）：P1 纯逻辑 `DispatchBrief` + P2 ViewModel 接线 + P3 结构化表单 UI
> 验证：JVM **148/148**（含 `DispatchBriefTest` 12 条）、`contract-v1/tests/contract.test.mjs` **24/24**、清单校验 **15/15**、适配层 35/35、后端 66/66；`assembleDebug` BUILD SUCCESSFUL
> 说明：v0.11.3（外部应用安装）尚未并入本树——其 `ParkAppsTest` 12 条与 29 条版契约测试未在此次统计内，待该功能合入后再更新。
> 依据：方法来源 `khazix-skills/leader` 的「目标七问」；字段上限对齐适配层 `MAX_GOAL_CHARS = 2000`
> 范围：**纯 App 侧**；契约与适配层协议面不变（目标书仍以 `goal` 纯文本提交）

## 0. 与既定排期的关系

| 编号 | 内容 | 状态 |
| --- | --- | --- |
| v0.11.1 | 多线路候选（一主机多地址 + 探测择优） | 已实现（P1–P3），真机手动项另列 |
| **v0.12（本 SPEC）** | 派活目标书：目标七问结构化填写，组合为纯文本 `goal` | 已实现 |
| v0.12 之后 | 目标书模板/收藏、跨任务复用 | 未开始（需另行设计，不在本 SPEC） |

> 说明：本 SPEC 是 `DispatchBrief.kt` 文档注释里引用的规格文件；代码先落地、规格本轮补写，属补救欠账，非先规格后实现。

## 1. 目标

把「派活」从「一句话目标」升级为**可按结构追问的目标书**：用户逐项填写「目标七问」，
App 只把**非空**段落按固定顺序拼成一段纯文本作为 `goal` 提交，宿主与契约完全不用改；
同时保留旧的「直接写目标」方式，两种方式可随时切换且互不丢内容。

## 2. 功能需求

| 编号 | 需求 | 状态 |
| --- | --- | --- |
| FR-1 | `BriefFields` 七个字段：`purpose` / `doneWhen` / `evidence` / `antiCheat` / `boundaries` / `tradeoffs` / `unknowns`；字段规格（标签、提示、是否必填、单字段上限）由 `DispatchBrief.SPECS` **唯一一份**定义，UI 与纯逻辑共用，不各写一套 | ✅ |
| FR-2 | 必填仅三项：目的、完成态、验收证据；其余四项留空时**不写入**目标书 | ✅ |
| FR-3 | `compose()` 段落顺序固定：`【目标】`→`【完成态】`→`【验收证据】`→`【反作弊】`→`【地界】`→`【取舍】`→`【待裁决】`；证据/反作弊/待裁决按行转成 `- ` 列表并去掉用户原有的 `-`/`·`/`*` 前缀 | ✅ |
| FR-4 | 空字段不产出占位文字（不出现「未填写」之类假内容），也不做任何自动补全或猜测 | ✅ |
| FR-5 | 组合全文上限 `LIMIT = 2000`（对齐适配层 `MAX_GOAL_CHARS`）；`issues()` 在超限/缺必填时返回问题清单，**阻止提交**；UI 实时显示 `n / 2000`，超限标红 | ✅ |
| FR-6 | 单字段输入按各自 `maxChars` 截断（`withField()`），未知 key 原样返回不抛异常（便于 UI 泛化绑定） | ✅ |
| FR-7 | 任务标题：`title()` 取「目的」首个非空行，目的为空时退化为「完成态」，再为空返回 null；长度截断 `TITLE_LIMIT = 48`；非空时随 `POST /dispatch` 以可选 `title` 字段提交 | ✅ |
| FR-8 | `DispatchMode.PLAIN / STRUCTURED` 两种方式切换**不丢已填内容**：切到结构化时用 `compose(fields)` 重算 `goal`，切回直接写目标时保留原 `goal` | ✅ |
| FR-9 | `suggestions()` 提供**不阻塞**的弱提示（缺反作弊/地界/取舍、证据不像可核对产物）；必填与超限才阻塞 | ✅ |
| FR-10 | 幂等与二次确认沿用 v0.3：`Idempotency-Key` 失败重试复用同一个键；二次确认框展示与最终提交**同一份**文本（结构化时显示「以下目标书将提交给宿主：」） | ✅ |

## 3. 非功能需求

- **不伪造**：字段值一律来自用户输入；空项不写占位、不自动补全；`suggestions` 只是建议，不代填。
- **契约兼容**：`goal` 仍是纯文本，语义与 v0.3 一致；`title` 是**可选加法字段**，适配层 `DISPATCH_FIELDS` 已受理（受理时用于重命名会话），未受理 `title` 的宿主会返回 `400 UNSUPPORTED_FIELD`——App 如实显示错误、保留幂等键，不静默降级重发。
- **不新增依赖**：纯 Kotlin 数据类 + 纯函数；不引模板引擎、不引富文本库。
- **可单测**：组合/校验/截断/标题/建议全部纯函数化，JVM 单测可钉住。
- **不改变写路径安全**：目标书不绕过能力门禁、`expectedVersion`、幂等键与二次确认。

## 4. 实现要点

| 文件 | 作用 |
| --- | --- |
| `data/DispatchBrief.kt` | 七字段模型 `BriefFields`、字段规格 `BriefFieldSpec/SPECS`、`valueOf/withField/isEmpty/compose/issues/suggestions/title/remaining`、`LIMIT=2000`、`TITLE_LIMIT=48` |
| `ui/AuraLinkViewModel.kt` | `enum DispatchMode { PLAIN, STRUCTURED }`；`DispatchUi.mode/fields`；`setDispatchMode()`（切换重算 goal 不丢内容）；`onDispatchFieldChange()`（写字段后重算 goal）；`requestDispatchConfirm()`（结构化时先过 `issues()` 门禁）；`confirmDispatch()`（提交前重算 goal，取 `title()`） |
| `data/HostApi.kt` | `dispatch(goal, idempotencyKey, title: String? = null)`：`title` 非空才写入请求体 |
| `ui/DispatchDialogs.kt` | 顶部两个 `ModeChip`（直接写目标 / 结构化目标书）；按 `SPECS` 泛化渲染输入框（必填项 2 行起、必填为空标红）；`n / 2000` 计数；issues 红字、suggestions 灰字；二次确认标题按模式切换 |
| `test/.../DispatchBriefTest.kt` | 12 条：判空、必填逐条、齐全无问题、段落顺序、证据转列表去符号、七段齐全、超限与剩余为负、字段截断、标题取首行与截断、标题退化、建议不阻塞、证据不可核对时建议 |

## 5. 验收

| 编号 | 断言 | 证据 | 状态 |
| --- | --- | --- | --- |
| AC-1 | 空目标书判空并给出提示；缺完成态/证据逐条报必填；三项齐全无问题 | `DispatchBriefTest`（3 条） | ✅ |
| AC-2 | 只含非空段落且顺序固定；证据按行转列表并去项目符号；七项齐全七段都在 | `DispatchBriefTest`（3 条） | ✅ |
| AC-3 | 七项填满（2100 字）时 `compose > 2000`、`issues` 含「上限」、`remaining < 0` | `DispatchBriefTest`（1 条） | ✅ |
| AC-4 | 单字段按 `maxChars` 截断；未知 key 不抛异常 | `DispatchBriefTest`（1 条） | ✅ |
| AC-5 | 标题取目的首行并截断 48；目的为空退化完成态，两者皆空为 null | `DispatchBriefTest`（2 条） | ✅ |
| AC-6 | 缺反作弊/地界只给建议不阻塞；证据不可核对时给建议 | `DispatchBriefTest`（2 条） | ✅ |
| AC-7 | 既有功能不回归：JVM **148/148**、契约 24/24、清单 15/15、适配层 35/35、后端 66/66；`assembleDebug` 成功 | 构建日志（本文件头） | ✅ |
| AC-8 | 真机：结构化表单在窄屏可滚动、必填标红、计数与超限提示、二次确认展示同一份文本 | 真机界面 | ⏳ 未验证（见 §6） |

## 6. 未验证 / 已知边界

- **未验证（需真机）**：结构化表单在窄屏下的滚动与键盘遮挡、`heightIn(max=460.dp)` 的观感；本容器截图受无障碍白名单限制，未能取证。
- **已知边界**：`title` 依赖宿主受理；未受理的宿主返回 `400 UNSUPPORTED_FIELD`。当前策略是**如实报错**（不偷偷去掉 title 重发）。若要兼容老宿主，需另立「能力声明 `dispatch.title`」的方案，不在本 SPEC 范围。
- **已知边界**：`suggestions` 的「像不像可核对产物」是启发式（含 命令/输出/测试/截图/日志/路径/后缀 等标记），可能误判，故只提示不阻塞。
- **不做**：目标书模板库/收藏/跨任务复用、按项目注入默认地界、AI 自动补全（都与「不伪造」冲突或需新契约）。

## 7. 复跑命令

```bash
tools/build-android-local.sh :app:testDebugUnitTest :app:assembleDebug
# 只看本 SPEC 相关：
tools/build-android-local.sh :app:testDebugUnitTest --tests "dev.auralink.data.DispatchBriefTest"
```
