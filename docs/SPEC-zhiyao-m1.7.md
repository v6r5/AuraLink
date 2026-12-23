# SPEC · 知遥 M1.7 关系模型与时间线

> 范围：只做关系状态、关系事件与只读时间线的数据层；不改契约、底栏、依赖与版本号。
> 依据：`docs/zhiyao/00-full-plan.md` §3.3 关系模型、§3.4 关系时间线，里程碑 M1.7。

## 1. 功能需求（FR）

- FR-1 关系状态由 8 个维度组成（trust/intimacy/familiarity/collaboration/emotionalStability/boundaryRespect/communicationQuality/sharedExperience），初值 0.5，取值 0..1，带 `updatedAt` 与 `version`。
- FR-2 关系变化只能由关系事件驱动：单条事件对单一维度的位移绝对值封顶 0.05；空影响事件拒绝写入。
- FR-3 关系事件含类型（first_meeting/milestone/conflict/repair/shared_goal/learning/creation/boundary/memory）、标题、描述、情绪、影响维度、证据 ID、可见性、可编辑标记。
- FR-4 普通对话与记忆候选不修改关系状态，也不自动生成事件。
- FR-5 时间线按发生时间倒序只读展示；本轮不提供编辑与删除。

## 2. 非功能需求（NFR）

- NFR-1 关系数据存 `zhiyao.db`：`zhiyao_relation_state`（单行）与 `zhiyao_relation_events`；`DB_VERSION` 由 1 升到 2，`onUpgrade` 只增量建表，不重建、不清空既有对话与记忆。
- NFR-2 不新增依赖；不调用模型；不改 `contract-v1/`、底栏 `CoreTab`、`app/build.gradle.kts` 依赖与版本号。
- NFR-3 关系事件写入与状态更新在同一事务内完成。

## 3. 验收标准（AC）

- AC-1 `ZhiyaoRelationTest`：基线 8 维 0.5；单事件位移封顶 0.05；状态钳制 0..1；空影响抛错；普通对话不动关系；事件倒序且证据保留。
- AC-2 `:app:testDebugUnitTest` 通过，0 失败。
- AC-3 `:app:assembleDebug` 通过，产出 APK。
- AC-4 静态核对：`contract-v1/`、`CoreTab`、依赖与版本号未改。

## 4. 明确不做（本轮）

- 关系事件的新建/编辑 UI 与状态编辑、删除（下一分支）。
- 由对话或记忆自动生成关系事件（需先定判定规则，另立 SPEC）。
- 时间线筛选、导出、宿主同步。

## 5. 数据与隐私

- 关系事件只存 App 私有目录下的 `zhiyao.db`，`visibility` 默认 `private`。
- 不记录密钥；事件描述不写 token。
- 升级失败时 `onUpgrade` 抛错，旧库保持 v1 可用（不 drop 表）。
