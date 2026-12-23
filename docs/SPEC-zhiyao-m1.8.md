# SPEC · 知遥 M1.8 今日同行

> 范围：知遥模块内的「今日同行」页签，聚合本地可核实的问候、关系状态、新记忆候选、待审批、今日任务与最近关系事件；不改契约、底栏、依赖与版本号。
> 依据：`docs/zhiyao/00-full-plan.md` §5.1 今日同行、里程碑 M1.8。

## 1. 功能需求（FR）

- FR-1 问候：按本机小时分段（清晨/上午/中午/下午/晚上/深夜）生成问候，附候选记忆条数提示；不调用模型、不做人格拟造。
- FR-2 关系状态：只读展示关系状态版本号与最近关系事件条数；8 维明细由关系时间线页签承载。
- FR-3 新记忆候选：取本地记忆库中 status=CANDIDATE 的前 5 条，点击可跳到「记忆」页签。
- FR-4 待审批：只展示宿主审批队列中 status=pending 的前 5 条；宿主未连接、能力不可用或加载失败时如实显示原因码，不以空列表冒充。
- FR-5 今日任务：只展示宿主任务列表中未结束（status 不在 done/completed/canceled/cancelled/failed/closed）的前 5 条，按 updatedAt 倒序；宿主侧不可用时同上如实标注。
- FR-6 最近关系事件：取本地关系事件倒序前 5 条，展示类型、标题与发生时间。
- FR-7 聚合逻辑为纯函数 `ZhiyaoTodayBriefComposer.compose`，可单测；不新增数据库表、不写任何数据。

## 2. 非功能需求（NFR）

- NFR-1 不新增依赖；不调用模型；不改 `contract-v1/`、底栏 `CoreTab`、`app/build.gradle.kts` 依赖与版本号。
- NFR-2 宿主侧数据只做投影，不在 App 侧推算或缓存；宿主不可用时不伪造条目。
- NFR-3 今日同行是 `ZhiyaoScreen` 内的第四个页签，底部三 Tab 导航不变。

## 3. 验收标准（AC）

- AC-1 `ZhiyaoTodayTest`：问候分段命中；候选只取 CANDIDATE 且封顶 5 条；任务过滤已结束项并按 updatedAt 倒序；审批只取 pending；不可用原因原样透传；事件倒序保留。
- AC-2 `:app:testDebugUnitTest` 通过，0 失败。
- AC-3 `:app:assembleDebug` 通过，产出 APK。
- AC-4 静态核对：`contract-v1/`、`CoreTab`、依赖与版本号未改。

## 4. 明确不做（本轮）

- 天气、日程、灵感提醒等可选区块。
- 今日任务按截止时间筛选（契约 v1 `TaskSummary` 无截止字段），缺口登记到 `docs/zhiyao/GAP-BACKLOG.md`。
- 在今日同行页直接确认记忆或审批（沿用记忆/审批既有入口）。

## 5. 数据与隐私

- 今日同行不落库、不新增表；数据均来自本地 `zhiyao.db` 与宿主只读投影。
- 不记录密钥；不把 token 写入任何展示字段。
