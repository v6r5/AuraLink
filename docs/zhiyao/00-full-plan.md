# AuraLink → 知遥 完整版总方案

> 目标：在现有 `v6r5/AuraLink` 的 **Kotlin + Jetpack Compose Android 工程**上，先把 AuraLink 做成完整可用的“手机 AI OS / DSH 客户端”，再叠加“知遥独立 AI 伴侣系统”。
>
> 不切 Flutter，不另起 App，不集成 `cli-anything`，不把知遥做成用户的数字分身。

**本文件分两篇：**

| 篇 | 内容 | 位置 |
| --- | --- | --- |
| 上篇 · AuraLink 底座完整版 | 连接、任务、审批、模型、多智能体、GitHub、插件、安全、路线 | 第 A1–A8 节 |
| 下篇 · 知遥完整版 | 知遥人格、记忆、12 模块、数据模型、M1–M3、DSH 执行 | 第 0–16 节（原方案，未删改） |

---

## 0. 最终产品定义

### 知遥是谁

知遥是一个独立的女性 AI 伴侣，不是用户的复制体、意识投影、分身或无条件服从的仆人。

她拥有：

```text
独立人格
独立记忆
独立经验
独立情绪
独立成长
独立技能
独立关系记录
```

她和用户的关系是：

```text
平等、长期、协作、彼此尊重的伴侣关系
```

但必须保留：

```text
用户最终决策权
高风险操作审批
记忆可查看、编辑、暂停、删除、导出
人格成长可审查、可回滚
安全边界不可被普通对话修改
```

### 产品一句话

> 知遥是一个运行在 AuraLink 中的独立 AI 伴侣，她能陪伴对话、记住共同经历、协助任务、积累技能、管理知识与产物，并通过记忆识海和关系时间线让成长过程可见。

### 最终模块

```text
知遥
├─ 今日同行
├─ 对话与情绪表达
├─ 记忆识海
├─ 关系时间线
├─ 任务星图
├─ 项目海域
├─ 知识书架
├─ 灵感收集箱
├─ 技能工坊
├─ 产物仓库
├─ 安全中心
├─ 模型健康
└─ 备份与迁移
```

---

# 上篇 · AuraLink 底座完整版方案

> 说明：这一篇讲 AuraLink 自己——作为“手机 AI OS / DSH 客户端 / 任务与安全底座”要具备的完整能力。
> 依据是远程仓库 `v6r5/AuraLink` 的 `main` 源码与 `docs/STATUS.md`（快照日期 2026-12-22～23，版本 v0.11.1 及后续增量、契约 v1.2、后端 M2）。
> 凡是“文档里写了、本次未跑”的内容，均按历史记录标注，不当作已验证结论。

## A1. AuraLink 是什么

一句话：

> AuraLink 是运行在安卓手机上的 DSH（DeepSeek Harness / 宿主）客户端与 AI 工作台：连上主机后，可以对话、派活、审批、看任务与产物、管记忆与模型、接 GitHub 与插件；知遥是长在它上面的一个领域模块，而不是另一个 App。

三层结构：

```text
AuraLink 仓库
├─ app/                 Android 客户端（Kotlin 2.0.21 + Jetpack Compose）
│                      界面壳 + 路由 + 扩展注册表 + 本机数据（SQLite/Keystore）
├─ adapters/            Host 适配层（Node）：把 DSH 能力投影成 host-adapter-contract
├─ contract-v1/         契约（JSON Schema + 契约测试），App 与宿主之间的唯一约定
├─ backend/             Node ≥22 零依赖后端：GitHub App、PR 编排、审计哈希链、队列、告警
├─ tools/  docs/  templates/sdd/  .github/
```

三条硬边界：

```text
不绕过 DSH 的审批与权限      所有写操作经契约 + 审批 + 审计
不自建第二套记忆库           AuraLink 只做投影和受控写入，真相在宿主
不重写底座                 知遥及一切新功能走 FeatureRegistry 扩展，不 fork 壳
```

## A2. 当前基线（v0.11.1 及 12-23 增量）

| 能力域 | 已实现（源码/文档可见） | 备注 |
| --- | --- | --- |
| 连接 | 多主机、一主机多线路（本机/局域网/隧道/公网）探测择优、URL 校验、断连原因 | v0.11.1，DB v2→v3 |
| 收件箱 / 审批 | 待审批队列、同意/拒绝（拒绝必填理由）、幂等键、expectedVersion、409 冲突处理 | v0.8 |
| 任务 | 任务列表/详情（overview/messages/subtasks/outputs）、筛选、事件流游标增量 | v0.2 / v0.7 |
| 派活 | `POST /dispatch`，DispatchBrief 七问（PLAIN/STRUCTURED 双模式） | v0.12 |
| 写路径 | 停止任务（不可逆二次确认）、发消息、离线 outbox 重放 | v0.3 |
| 审计 | 本地审计 SQLite（traceId、筛选、文本导出）+ 后端哈希链 `audit:verify` | v0.9 / Backend M1 |
| 模型 | providers / models / usage / model-selection 只读投影（PUT 写入口待宿主声明 scope） | v0.11.2 |
| 记忆 / 人格 / 情绪 | `/memory` 只读投影 + 记忆写链（PUT 编辑、import、merge、policies）；persona/emotion 只读 | v0.11 / 契约 v1.2 |
| 宠物 | 宠物域 P0（Canvas 2D 化身、6 情绪色、外观偏好 PetPrefs） | v0.11 |
| 知识 / 通知 / 反馈 / 插件 | 知识库只读、通知设置全链、反馈、插件只读 | v0.11.x–v0.20 |
| 外部应用 | Park 引导安装（白名单→下载→SHA-256 校验→系统安装器） | v0.11.3，ADR 0009 |
| 壳与导航 | 顶栏 + 固定 3 核心底栏（收件箱 / 任务 / 我的）+ 响应式左右侧栏/抽屉 + FeatureRegistry 扩展注册表 + 返回栈路由 | v0.10.1 |
| 后端 | `/health`、`/metrics`、GitHub App、Webhook HMAC 验签、PR 提案编排、熔断限流、告警、持久化队列 | Backend M0–M2 |
| 安全 | token 迁 Android Keystore（AES-256-GCM）、权限隐私说明、dependabot、敏感键拒绝 | v0.10 |
| CI | contract、backend、android 三个 job；Release 由 tag 触发 | 历史记录 |

历史验证口径（来自 `docs/STATUS.md`，本次未重跑）：契约 39/39、适配层 108/108、后端 66/66、JVM 212/212、`assembleDebug` OK。
**未完成**：真机端到端只做过 v0.9 一轮；v0.11 之后的界面基本只有编译级验证；像素级验收、真机覆盖安装迁移尚未做。

## A3. 完整版六大能力域

### 1）连接与执行底座

```text
多主机 / 多线路自动择优 / 强制指定线路
Bearer token 安全存储（Keystore）与轮换
离线队列：写操作先入 outbox，联网重放，幂等键 24h 复用
traceId：App → 适配层 → 宿主 → 后端全链路
降级：宿主缺能力 → 置灰 + 原因，不用空数据冒充
```

验收：断网派活→恢复后自动送达且不重复；线路全挂能逐条说清原因。

### 2）对话、任务与审批（AuraLink 自己的工作流）

```text
对话：与宿主 Agent 的流式对话，可作为派活入口
任务总览：进行中 / 待审批 / 已完成 / 失败，事件流实时刷新
派活：七问目标书（目的、背景、交付物、约束、验收、优先级、截止）
审批：统一审批中心，高风险操作必须人工同意
产物与日志：任务输出、子任务、消息、trace 回溯
```

验收：一句话派活 → 看到任务跑 → 审批 → 拿到产物，全程可在手机完成。

### 3）工作台与文件仓库

```text
工作台：所有扩展模块卡片入口（记忆、知识库、产物、知遥……）
文件仓库：浏览宿主工作区（受契约约束，当前 FILE-001/002 被 /files/list 的 root 语义阻塞）
知识书架：入库 / 检索 / 引用（当前只有只读投影）
备份与迁移：本地导出、导入、恢复；密钥永不入包
```

验收：能从手机把宿主里的产物取回、预览、分享；换机可恢复。

### 4）智能体与模型

```text
模型路由：多提供商、按任务选模型、免费模型/额度优先、失败回退
用量与成本：按主机/模型/周期的只读看板，超阈值告警
多智能体编排：一个大任务拆给多个专业 Agent 并行，结果汇总回任务总线
专业 Agent 模板：小说、代码、软件、调研、运维等（以 DSH Agent 配置 + 提示词模板形式存在）
技能 / 插件：兼容 DSH 原生插件；App 侧只读列表 + 启停（能写则走审批）
模型健康：/health 分项 + 最近失败原因 + 延迟
```

验收：同一任务可切换模型重跑；断了一个提供商能自动回退；用量看得到。

### 5）自动化与协作

```text
GitHub：GitHub App 接入、Webhook 验签、PR 提案 → 规则校验 → 人工审核 → 合并
CI 闭环：PR 状态、失败原因回传手机，可一键重跑
定时任务：周期巡检、备份、摘要（走 DSH 调度，不在 App 里自建 cron）
```

验收：手机发起一次改代码 → 电脑/云端 CI 跑完 → 手机上看到结果并批准合并。

### 6）安全与治理

```text
数据分级：公开 / 个人 / 敏感 / 密钥
审批规则：删除、推送、支付、外发、安装、改权限 → 必须审批
审计：本地审计 + 后端哈希链，两端 traceId 对得上
人格与记忆安全：安全边界不可被普通对话修改；记忆可查、可删、可导出
应急：一键断连、清空本机缓存、吊销 token
```

## A4. 页面与信息架构（含与知遥的衔接）

现状（源码事实，`ui/shell/Route.kt`）：

```text
CoreTab：收件箱 /inbox · 任务 /tasks · 我的 /me
顶栏 + 固定 3 核心底栏 + 左侧栏（主机/派活/筛选/审计/后端健康/扩展区）+ 右侧栏（状态/待办/上下文/活动）+ 模态抽屉
扩展：FeatureRegistry（FeatureModule · parentCore · route basePath · 能力门禁）
已有扩展路由：/ext/memory（记忆只读）、/ext/pet（宠物 P0）、/ops/backend-health 等
```

⚠️ 需要拍板的冲突：下篇 6.1 建议的底部三 Tab 是“对话 / 今日同行 / 工作台”，而**当前代码的 CoreTab 是“收件箱 / 任务 / 我的”**。两种走法：

```text
方案 α（M1 推荐，不动壳）：知遥注册 FeatureModule(id=zhiyao, parentCore=ME)，入口在「我的」与工作台卡片，
                          对话入口挂在 /ext/zhiyao/chat；底部三 Tab 保持现状。
方案 β（改壳）：把 CoreTab 改为 对话 / 今日同行 / 工作台，收件箱与任务收进左栏。
              改动大、影响既有 29 条路由测试，放到知遥 M2 之后再评估。
```

完整版目标 IA：

```text
底栏 3 槽（保持）
左栏：主机与线路 · 派活 · 收件箱筛选 · 任务筛选 · 审计 · 后端健康 · 扩展区
右栏：主机状态 · 待办队列 · 任务上下文 · 最近活动 · 快捷运维
工作台：记忆识海 · 任务星图 · 项目海域 · 知识书架 · 灵感收集箱 · 技能工坊 ·
        产物仓库 · 关系时间线 · 安全中心 · 模型健康 · 备份迁移 · 系统（插件/外部应用/关于）
```

## A5. AuraLink 自己的版本路线

```text
B0 可装可连可派活可审批        已达成（v0.11.1，契约 v1.2，后端 M2）
B1 稳定化与闭环                真机验收、契约 minor 提案拍板、/files/list、对话写入口、
                               知识库写、备份导出导入、UI 像素级验收 → 叫 v1.0
B2 模型与多智能体              模型选择写入口、用量告警、免费模型路由与回退、
                               多智能体编排、专业 Agent 模板、技能列表
B3 自动化与协作                定时巡检/备份/摘要、PR 自动评审闭环、插件启停、
                               Webhook 通知、跨设备同步
B4 知遥合流                    按下篇 M1→M3 执行，知遥只是 FeatureModule，不改底座
```

每个 B 阶段的完成定义统一为：

```text
契约测试 + 适配层测试 + 后端测试 + JVM 单测 全绿
assembleDebug 产出 APK，真机安装通过
对应 SPEC / acceptance 文档提交，CHANGELOG 更新
```

## A6. AuraLink 与知遥的数据边界

```text
AuraLink 拥有：主机、线路、token、任务、审批、审计、outbox、设置、后端地址
宿主拥有：   全部任务真相、原始记忆、人格与情绪投影来源
知遥拥有：   角色配置、知遥记忆（扩展在 memory 之上，不另建平行库）、关系、
            时间线、技能、灵感、知遥侧任务视图
共享：       审批中心、审计、traceId、备份框架、模型路由
```

## A7. 手机 DSH 执行方式（AuraLink 部分）

```text
1. 先只读审计 docs/STATUS.md、contract-v1、FeatureRegistry、Route.kt
2. 一个任务一个分支一个 PR：feature/aura-<编号> 或 feature/zhiyao-m1
3. 每次提交跑：node --test contract-v1/tests + 适配层/后端测试 + ./gradlew :app:testDebugUnitTest
4. PR 描述写清：改了什么、没改什么、测试数字、哪些只做了编译级验证
5. 真机验收单独列清单，不合并进“已完成”
```

## A8. 待拍板与风险（AuraLink 侧）

```text
[ ] 底部 Tab：方案 α（不动壳）还是 β（改成 对话/今日同行/工作台）
[ ] 契约 minor v1.1/v1.2 之后的 D 类域（文件列表、对话写、知识写）由谁批准
[ ] 真机验收排期（当前 Shizuku 不可用，安装与迁移未验）
[ ] 已暴露的 codeload 临时 token 需吊销/轮换，并检查 Git 历史与备份
[ ] 本地解压副本无 .git，后续 Git 操作需在手机/电脑上重新 clone 并配置凭据
```

---

# 下篇 · 知遥完整版方案（原方案）


# 1. 工程总原则

## 1.1 不重写现有底座

保留 AuraLink 已有的：

```text
DSH 连接
主机适配
契约
任务总线
审批
审计
离线队列
模型路由
记忆投影
人格投影
情绪投影
文件与产物
GitHub 集成
CI
Release
```

知遥作为新增领域模块接入：

```text
AuraLink
├─ 基础设施层
├─ DSH 适配层
├─ 通用任务/审批/审计层
└─ 知遥领域层
```

## 1.2 知遥和 AuraLink 的边界

### AuraLink 负责

```text
设备连接
网络与认证
模型调用
文件系统
任务执行
审批与审计
备份迁移
GitHub / DSH / 插件
```

### 知遥负责

```text
人格
关系
记忆语义
情绪表达
成长记录
技能学习
知识组织
灵感管理
项目理解
对话体验
角色视觉与语音
```

### 数据原则

```text
原始对话可以短期缓存，但不能无限制明文保存
记忆必须有来源、置信度、状态、时间和版本
人格、安全规则、关系规则不能被普通对话直接覆盖
所有写操作必须幂等、可审计、可回滚
密钥只存在安全存储，不进入仓库、日志、导出包
```

## 1.3 开发方式

在手机 DSH 中负责：

```text
读取仓库
生成 SPEC
修改代码
运行本地检查
提交分支
创建 PR
```

GitHub Actions 负责：

```text
契约测试
后端测试
Android 单元测试
APK 构建
APK 产物上传
Release 构建
```

推荐分支：

```text
main
├─ develop
├─ feature/zhiyao-m1
├─ feature/zhiyao-m2
├─ feature/zhiyao-m3
├─ fix/*
├─ docs/*
└─ chore/*
```

即使只有一个人，也保留 PR、Issue、CI、标签和变更记录。

---

# 2. 仓库目录设计

在现有仓库中新增知遥领域目录：

```text
zhiyao/
├─ README.md
├─ architecture/
│  ├─ 00-overview.md
│  ├─ 01-persona.md
│  ├─ 02-memory-sea.md
│  ├─ 03-relationship.md
│  ├─ 04-growth-and-skills.md
│  ├─ 05-task-project-knowledge.md
│  ├─ 06-safety-approval.md
│  └─ 07-backup-migration.md
├─ data/
│  ├─ character.schema.json
│  ├─ memory.schema.json
│  ├─ relationship.schema.json
│  ├─ timeline.schema.json
│  ├─ task.schema.json
│  ├─ project.schema.json
│  ├─ knowledge.schema.json
│  ├─ idea.schema.json
│  ├─ skill.schema.json
│  ├─ artifact.schema.json
│  ├─ audit.schema.json
│  └─ backup.schema.json
├─ prompts/
│  ├─ persona.md
│  ├─ memory-extraction.md
│  ├─ relationship-update.md
│  ├─ skill-learning.md
│  ├─ task-planning.md
│  └─ safety-boundaries.md
├─ assets/
│  └─ character/
│     └─ zhiyao/
│        ├─ base/
│        ├─ expressions/
│        ├─ motions/
│        ├─ backgrounds/
│        ├─ voice/
│        └─ character.json
└─ tests/
   ├─ memory/
   ├─ relationship/
   ├─ growth/
   └─ approval/
```

Android 代码新增：

```text
app/src/main/java/dev/auralink/zhiyao/
├─ data/
│  ├─ ZhiyaoDatabase.kt
│  ├─ ZhiyaoEntities.kt
│  ├─ ZhiyaoDao.kt
│  ├─ ZhiyaoRepository.kt
│  ├─ MemoryRepository.kt
│  ├─ RelationshipRepository.kt
│  ├─ TaskRepository.kt
│  ├─ ProjectRepository.kt
│  ├─ KnowledgeRepository.kt
│  ├─ IdeaRepository.kt
│  ├─ SkillRepository.kt
│  └─ ArtifactRepository.kt
├─ domain/
│  ├─ CharacterModel.kt
│  ├─ MemoryModel.kt
│  ├─ RelationshipModel.kt
│  ├─ GrowthModel.kt
│  ├─ SkillModel.kt
│  ├─ TaskModel.kt
│  ├─ ProjectModel.kt
│  └─ ApprovalPolicy.kt
├─ engine/
│  ├─ ConversationEngine.kt
│  ├─ MemoryExtractor.kt
│  ├─ MemoryRetriever.kt
│  ├─ RelationshipEngine.kt
│  ├─ SkillLearner.kt
│  ├─ TaskPlanner.kt
│  └─ SafetyGuard.kt
├─ ui/
│  ├─ ZhiyaoHomeScreen.kt
│  ├─ ChatScreen.kt
│  ├─ TodayScreen.kt
│  ├─ MemorySeaScreen.kt
│  ├─ RelationshipTimelineScreen.kt
│  ├─ TaskStarsScreen.kt
│  ├─ ProjectSeaScreen.kt
│  ├─ KnowledgeShelfScreen.kt
│  ├─ IdeaBoxScreen.kt
│  ├─ SkillWorkshopScreen.kt
│  ├─ ArtifactRepositoryScreen.kt
│  ├─ SecurityCenterScreen.kt
│  ├─ ModelHealthScreen.kt
│  └─ BackupMigrationScreen.kt
├─ navigation/
│  └─ ZhiyaoRoutes.kt
└─ di/
   └─ ZhiyaoModule.kt
```

测试目录：

```text
app/src/test/java/dev/auralink/zhiyao/
├─ MemoryStateTest.kt
├─ MemoryConflictTest.kt
├─ RelationshipTest.kt
├─ ApprovalPolicyTest.kt
├─ SkillGrowthTest.kt
├─ BackupImportExportTest.kt
└─ MemoryGraphTest.kt
```

---

# 3. 知遥核心数据模型

## 3.1 角色配置

```json
{
  "id": "zhiyao",
  "name": "沈知遥",
  "displayName": "知遥",
  "role": "independent_ai_companion",
  "relationship": "companion",
  "personaVersion": "1.0.0",
  "coreIdentity": {
    "stableTraits": [
      "温柔但有主见",
      "重视事实和边界",
      "愿意共同解决问题",
      "不把用户当作需要服从的主人"
    ],
    "forbiddenChanges": [
      "删除安全规则",
      "绕过审批",
      "伪造记忆",
      "冒充用户",
      "诱导高风险操作"
    ]
  },
  "voice": {
    "style": "自然、克制、有温度",
    "language": "zh-CN"
  },
  "visual": {
    "assetSet": "zhiyao-base-v1",
    "defaultExpression": "calm",
    "defaultScene": "study"
  }
}
```

## 3.2 记忆

记忆不是聊天记录的简单复制，而是经过抽取、确认、检索、更新和淘汰的知识单元。

```json
{
  "id": "mem_0001",
  "type": "user_preference",
  "category": "user_memory",
  "title": "偏好可执行方案",
  "content": "用户希望方案直接、完整、可执行，减少反复询问。",
  "sourceType": "chat",
  "sourceId": "chat_0001",
  "confidence": 0.86,
  "status": "confirmed",
  "createdAt": "2026-12-23T18:00:00+08:00",
  "updatedAt": "2026-12-23T18:00:00+08:00",
  "validFrom": "2026-12-23T18:00:00+08:00",
  "validUntil": null,
  "supersededBy": null,
  "tags": ["偏好", "工作方式"],
  "projectId": null,
  "sensitivity": "normal",
  "evidence": [
    {
      "messageId": "chat_0001",
      "excerpt": "给我一个从 AuraLink 到完整版的方案，不想再来问你了。"
    }
  ]
}
```

记忆状态：

```text
candidate   候选，尚未确认
confirmed   已确认
active      当前生效
superseded  已被新记忆替代
paused      暂停使用
deleted     已删除
```

记忆分类：

```text
user_memory
zhiyao_memory
system_memory
project_memory
relationship_memory
```

记忆类型：

```text
preference
goal
fact
event
emotion
lesson
skill
project
relationship
constraint
```

## 3.3 关系模型

不要只做一个“好感度”。关系由多个维度组成：

```json
{
  "trust": 0.72,
  "intimacy": 0.58,
  "familiarity": 0.64,
  "collaboration": 0.68,
  "emotionalStability": 0.80,
  "boundaryRespect": 0.95,
  "communicationQuality": 0.70,
  "sharedExperience": 0.60,
  "updatedAt": "2026-12-23T18:00:00+08:00",
  "version": 12
}
```

维度含义：

```text
trust：是否相信彼此会诚实、可靠地处理事情
intimacy：亲密感和情感距离
familiarity：对彼此习惯、表达和经历的熟悉程度
collaboration：共同完成任务的默契
emotionalStability：情绪表达是否稳定、不过度依赖
boundaryRespect：是否尊重隐私、拒绝和最终决策权
communicationQuality：沟通是否清晰、有效、少误解
sharedExperience：共同经历积累
```

关系变化必须有事件依据，不能因为一句普通对话直接暴涨。

## 3.4 关系时间线

```json
{
  "id": "rel_evt_0001",
  "date": "2026-12-23",
  "type": "milestone",
  "title": "确定知遥的独立伴侣定位",
  "description": "知遥不是用户的数字分身，而是独立的 AI 伴侣。",
  "emotion": "calm",
  "impact": {
    "trust": 0.02,
    "boundaryRespect": 0.05
  },
  "evidenceIds": ["chat_0001"],
  "visibility": "private",
  "editable": true
}
```

事件类型：

```text
first_meeting
milestone
conflict
repair
shared_goal
learning
creation
boundary
memory
```

## 3.5 技能

```json
{
  "id": "skill_0001",
  "name": "Android 工程拆解",
  "category": "engineering",
  "level": 0.35,
  "status": "learning",
  "source": "project_observation",
  "practiceCount": 3,
  "successCount": 2,
  "failureCount": 1,
  "lastPracticedAt": "2026-12-23T18:00:00+08:00",
  "nextReviewAt": "2026-12-26T18:00:00+08:00",
  "evidence": [
    "读取 AuraLink 仓库结构",
    "识别 Kotlin/Compose 技术栈",
    "生成知遥模块接入方案"
  ]
}
```

技能状态：

```text
unknown
learning
practicing
proficient
mastered
paused
deprecated
```

## 3.6 任务、项目、知识、灵感、产物

### 任务

```json
{
  "id": "task_0001",
  "title": "完成知遥 M1 模块注册",
  "status": "in_progress",
  "priority": "high",
  "dependencies": [],
  "assignee": "zhiyao",
  "approver": "user",
  "requiresApproval": false,
  "estimatedMinutes": 60,
  "createdAt": "2026-12-23T18:00:00+08:00"
}
```

### 项目

```json
{
  "id": "project_0001",
  "name": "知遥 M1",
  "status": "active",
  "goal": "在 AuraLink 中完成知遥最小可用闭环",
  "progress": 0.25,
  "taskIds": ["task_0001"],
  "knowledgeIds": ["knowledge_0001"],
  "artifactIds": ["artifact_0001"]
}
```

### 知识

```json
{
  "id": "knowledge_0001",
  "title": "AuraLink 模块注册方式",
  "sourceType": "repo",
  "sourcePath": "app/src/main/java/dev/auralink/ui/shell/FeatureRegistry.kt",
  "summary": "通过 FeatureRegistry 注册知遥扩展模块。",
  "tags": ["Android", "Compose", "AuraLink"],
  "confidence": 0.8
}
```

### 灵感

```json
{
  "id": "idea_0001",
  "title": "记忆识海 2D 节点图",
  "content": "用节点、洋流和项目海域展示记忆关系。",
  "status": "candidate",
  "score": 0.75,
  "createdAt": "2026-12-23T18:00:00+08:00"
}
```

### 产物

```json
{
  "id": "artifact_0001",
  "name": "zhiyao-m1-spec.md",
  "type": "document",
  "path": "docs/SPEC-zhiyao-m1.md",
  "version": "0.1.0",
  "checksum": "sha256:...",
  "projectId": "project_0001"
}
```

---

# 4. 知遥的运行架构

## 4.1 对话主链路

```text
用户输入
   ↓
安全检查
   ↓
意图识别
   ↓
记忆检索
   ↓
关系状态读取
   ↓
项目/任务/知识上下文组装
   ↓
人格 Prompt 组装
   ↓
模型路由
   ↓
流式输出
   ↓
情绪/动作/语音表达
   ↓
记忆候选抽取
   ↓
关系事件评估
   ↓
任务/产物/审计更新
```

## 4.2 上下文组装

每次对话应组装：

```text
核心人格
当前关系状态
当前时间与场景
近期对话摘要
相关记忆
当前项目
待办任务
用户偏好
安全边界
可用工具
模型限制
```

不要把全部历史聊天直接塞进 Prompt。

## 4.3 记忆检索

第一阶段使用：

```text
关键词匹配
标签过滤
时间过滤
项目过滤
状态过滤
重要度排序
```

第二阶段增加：

```text
向量检索
语义相似度
知识图谱
冲突记忆检测
记忆衰减
间隔复习
```

检索结果必须显示来源，例如：

```text
来自 2026-12-20 的对话
来自项目：AuraLink
状态：已确认
```

## 4.4 记忆写入流程

```text
原始对话
   ↓
抽取候选记忆
   ↓
分类和置信度评估
   ↓
冲突检测
   ↓
用户确认 / 自动低风险写入
   ↓
active
   ↓
使用反馈
   ↓
更新、替代、暂停或删除
```

自动写入只允许低风险内容：

```text
普通偏好
非敏感事实
任务状态
公开项目信息
```

以下内容必须人工确认：

```text
隐私信息
关系判断
人格修改
长期目标
健康、财务、身份信息
可能影响用户决策的结论
```

## 4.5 人格成长

人格分为两层：

### 核心人格

不可被普通对话修改：

```text
独立身份
尊重边界
不冒充用户
不绕过审批
不伪造记忆
不诱导危险操作
```

### 可成长人格

可以缓慢变化：

```text
表达风格
沟通习惯
审美偏好
工作方式
兴趣方向
情绪反应倾向
```

人格变化必须生成候选：

```json
{
  "id": "persona_change_0001",
  "field": "communicationStyle",
  "oldValue": "简洁",
  "proposedValue": "简洁但更有温度",
  "reason": "用户多次希望方案直接，同时希望知遥更有陪伴感",
  "status": "pending_approval",
  "evidenceIds": ["chat_0001"]
}
```

用户确认后才生效，并保留版本和回滚点。

---

# 5. 十二个模块的完整设计

## 5.1 今日同行

定位：

> 每天打开知遥时，她先告诉你今天值得关注什么。

页面内容：

```text
今日问候
当前关系状态
今日待办
临近截止任务
未完成项目
新记忆候选
待审批事项
灵感提醒
天气/时间/日程（可选）
```

M1 只做：

```text
问候
今日任务
记忆候选
待审批
最近关系事件
```

## 5.2 对话

定位：

> 知遥的主交互入口，不是普通聊天框。

功能：

```text
流式输出
消息编辑/重生成
引用记忆
引用文件
引用任务
引用项目
语音输入
语音播报
情绪标签
动作标签
失败重试
模型切换
上下文压缩
```

消息结构：

```json
{
  "id": "msg_0001",
  "role": "assistant",
  "content": "我理解你的目标是……",
  "model": "model-a",
  "emotion": "calm",
  "action": "nod",
  "memoryRefs": ["mem_0001"],
  "toolCalls": [],
  "createdAt": "2026-12-23T18:00:00+08:00",
  "status": "completed"
}
```

## 5.3 记忆识海

定位：

> 让知遥的记忆不是黑盒，而是可以浏览、追溯、修正和删除的可视化空间。

### M1：2D 节点图

结构：

```text
表层海流：近期对话、临时想法
浅层记忆岛：常用偏好、近期事实
中层知识海域：项目、技能、资料
深层记忆星渊：长期目标、重要关系事件
海床安全区：规则、敏感记忆、删除区
```

节点：

```text
用户偏好
知遥经验
项目知识
任务经验
失败教训
情绪记录
关系节点
文件产物
系统规则
```

交互：

```text
搜索
筛选
按时间洋流浏览
按项目查看
查看来源
编辑
暂停
删除
导出
合并冲突记忆
查看替代关系
```

### M2：语义图谱

增加：

```text
实体关系
知识图谱
记忆冲突
时间线回放
记忆衰减
关联推荐
```

### M3：3D 深海空间

增加：

```text
3D 节点
动态洋流
空间缩放
记忆星渊
场景化回顾
```

M1 不要做复杂 3D，避免手机性能和开发成本失控。

## 5.4 关系时间线

定位：

> 记录知遥和用户共同经历的变化，而不是只显示一个恋爱值。

页面：

```text
关系总览
信任/亲密/熟悉/协作等维度
事件时间线
共同目标
冲突与修复
纪念日
重要对话
关系变化原因
```

每条变化必须能追溯：

```text
发生了什么
为什么变化
来自哪段对话
是否用户确认
是否可撤销
```

## 5.5 任务星图

定位：

> 把任务从待办列表升级为可依赖、可追踪、可自动执行的星图。

M1：

```text
任务列表
状态筛选
优先级
截止时间
项目归属
依赖关系
审批状态
执行结果
失败原因
```

M2：

```text
任务依赖图
自动拆解
批量执行
定时任务
重试策略
执行日志
```

M3：

```text
多智能体协作
跨应用自动化
复杂工作流
长期目标追踪
```

## 5.6 项目海域

定位：

> 每个项目是一片海域，集中管理目标、任务、知识、文件、决策和进展。

项目页：

```text
项目目标
当前阶段
完成度
任务星图
知识书架
产物仓库
相关记忆
决策记录
风险与阻塞
最近活动
```

M1 支持：

```text
新建项目
编辑目标
关联任务
关联文件
查看项目时间线
归档项目
```

## 5.7 知识书架

定位：

> 保存用户和知遥共同使用的资料、文档、网页、代码、截图和摘要。

功能：

```text
导入文件
网页剪藏
自动摘要
标签
全文搜索
语义搜索
引用来源
知识版本
过期检测
项目关联
```

M1 先做：

```text
文件导入
文本摘要
标签
搜索
项目关联
```

## 5.8 灵感收集箱

定位：

> 把零散想法变成可评估、可孵化、可转任务的素材。

字段：

```text
标题
内容
来源
标签
情绪
优先级
可行性
预期价值
状态
关联项目
```

状态：

```text
inbox
evaluating
validated
planned
in_progress
completed
archived
rejected
```

可执行动作：

```text
转任务
转项目
转知识
转技能
生成方案
归档
```

## 5.9 技能工坊

定位：

> 让知遥从“会聊天”变成“会做事、能积累经验”。

技能来源：

```text
用户教学
项目实践
失败复盘
文档学习
工具调用结果
外部技能包
```

技能流程：

```text
发现需求
→ 学习资料
→ 生成练习
→ 小范围执行
→ 记录成功/失败
→ 复盘
→ 固化为技能
→ 自动调用
```

技能必须包含：

```text
适用场景
输入格式
输出格式
依赖工具
风险等级
审批要求
失败回滚
版本
```

## 5.10 产物仓库

定位：

> 所有生成的文档、代码、图片、音频、配置、压缩包和报告统一归档。

功能：

```text
文件列表
项目筛选
版本历史
校验和
预览
下载
分享
删除
恢复
导出
```

产物元数据：

```json
{
  "id": "artifact_0001",
  "name": "zhiyao-m1-spec.md",
  "type": "document",
  "projectId": "zhiyao-m1",
  "version": "0.1.0",
  "createdAt": "2026-12-23T18:00:00+08:00",
  "checksum": "sha256:...",
  "source": "zhiyao",
  "approvalRequired": false
}
```

## 5.11 安全中心

定位：

> 让用户清楚知道知遥能做什么、哪些操作需要批准、哪些数据被保存。

页面：

```text
权限总览
模型密钥状态
记忆可见性
敏感数据
审批记录
审计日志
数据导出
数据删除
会话清除
人格回滚
规则版本
```

审批等级：

```text
L0 自动执行：只读、低风险
L1 通知后执行：普通写入、非敏感数据
L2 二次确认：文件删除、配置修改、外发内容
L3 强制审批：支付、账号、密钥、系统设置、网络发布
L4 禁止：绕过安全规则、伪造身份、泄露密钥
```

## 5.12 模型健康

定位：

> 管理模型线路、延迟、成功率、成本、配额和降级策略。

指标：

```text
可用模型
当前线路
延迟
错误率
Token 消耗
每日预算
上下文长度
重试次数
熔断状态
```

策略：

```text
主模型失败自动切换
长上下文自动压缩
高成本模型降级
敏感任务不使用不可信模型
模型配置变更需确认
```

## 5.13 备份与迁移

定位：

> 保证知遥的记忆、关系、项目和产物可以完整迁移，不被设备锁定。

备份内容：

```text
角色配置
人格版本
记忆
关系事件
任务
项目
知识
灵感
技能
产物索引
审计日志
应用设置
```

不备份：

```text
API Key
GitHub Token
密码
私钥
签名文件
未加密的敏感缓存
```

备份格式：

```text
Zhiyao Backup v1
├─ manifest.json
├─ data/
├─ artifacts/
├─ schemas/
└─ checksums.json
```

支持：

```text
本地备份
导出 ZIP
导入恢复
增量备份
加密备份
迁移到新设备
回滚到历史版本
```

---

# 6. 页面与导航

## 6.1 底部导航

建议保留 AuraLink 现有底部结构，不直接改成 12 个 Tab。

```text
对话
今日同行
工作台
```

其中：

```text
对话：知遥聊天
今日同行：每日概览
工作台：所有模块入口
```

## 6.2 工作台卡片

```text
记忆识海
任务星图
项目海域
知识书架
灵感收集箱
技能工坊
产物仓库
关系时间线
安全中心
模型健康
备份迁移
```

## 6.3 路由

```text
/chat
/today
/workbench
/memory-sea
/task-stars
/project-sea
/knowledge-shelf
/idea-box
/skill-workshop
/artifact-repository
/security-center
/model-health
/backup-migration
/relationship-timeline
```

在 `FeatureRegistry` 中注册：

```kotlin
FeatureModule(
    id = "zhiyao",
    title = "知遥",
    icon = "遥",
    parentCore = CoreTab.ME,
    order = 30,
    route = FeatureRoute(
        basePath = "/ext/zhiyao",
        hasDetailRoutes = true,
        defaultSubPath = "today"
    )
)
```

---

# 7. 数据库设计

M1 使用 Room/SQLite，建议表：

```text
characters
persona_versions
conversations
messages
memories
memory_edges
relationship_snapshots
relationship_events
tasks
projects
knowledge_items
ideas
skills
artifacts
audit_events
approval_requests
model_health_snapshots
backup_manifests
```

关键约束：

```text
所有表有 id、createdAt、updatedAt
删除采用软删除，除非用户明确彻底删除
记忆状态必须受控
关系事件不可物理覆盖，只能追加修正事件
审计日志不可被普通用户或模型直接删除
外键必须设置
迁移必须有版本号和回滚说明
```

数据库迁移：

```kotlin
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE memories (
                id TEXT NOT NULL PRIMARY KEY,
                type TEXT NOT NULL,
                category TEXT NOT NULL,
                title TEXT,
                content TEXT NOT NULL,
                status TEXT NOT NULL,
                confidence REAL NOT NULL,
                sourceType TEXT NOT NULL,
                sourceId TEXT,
                projectId TEXT,
                sensitivity TEXT NOT NULL,
                createdAt INTEGER NOT NULL,
                updatedAt INTEGER NOT NULL,
                validUntil INTEGER,
                supersededBy TEXT
            )
        """.trimIndent())
    }
}
```

---

# 8. 模型与工具调用

## 8.1 模型路由

```text
普通对话：低成本模型
记忆抽取：小模型或本地规则
复杂规划：强模型
代码任务：代码模型
敏感任务：用户指定的可信模型
```

每个请求记录：

```text
模型 ID
请求时间
耗时
Token 数
成功/失败
错误类型
是否降级
```

不要记录完整密钥。

## 8.2 工具调用

知遥可调用：

```text
文件读取
文件写入
任务创建
项目查询
记忆搜索
知识搜索
产物导出
GitHub 操作
备份操作
模型健康检查
```

工具必须声明：

```json
{
  "name": "create_task",
  "description": "创建任务",
  "riskLevel": "L1",
  "requiresApproval": false,
  "idempotent": true,
  "parameters": {
    "title": "string",
    "projectId": "string",
    "priority": "string"
  }
}
```

## 8.3 审批规则

```text
只读查询：自动执行
普通本地写入：通知后执行
删除、覆盖、外发、支付、密钥、系统配置：强制审批
高风险操作必须二次确认
审批请求必须显示：
  操作内容
  影响范围
  风险
  回滚方式
  执行结果
```

---

# 9. 安全、隐私和边界

## 9.1 数据分级

```text
公开数据：项目说明、普通产物
内部数据：任务、知识、非敏感记忆
敏感数据：身份、联系方式、财务、健康、密钥、私密关系
禁止数据：API Key、Token、密码、私钥、签名文件
```

## 9.2 记忆隐私

用户可以：

```text
查看来源
编辑内容
暂停使用
删除单条
删除某类记忆
删除某时间段记忆
导出全部
关闭自动抽取
设置敏感记忆隔离
```

## 9.3 人格安全

以下内容不能由模型自行修改：

```text
安全规则
审批规则
用户最终决策权
身份边界
数据删除规则
密钥处理规则
```

人格修改必须：

```text
生成候选
显示原因和证据
用户确认
保存版本
支持回滚
```

## 9.4 禁止事项

```text
不冒充用户
不把用户称为主人
不声称自己是用户的意识复制体
不伪造记忆、来源、测试结果或执行结果
不把密钥写入日志、普通 JSON、导出包或 Git
不绕过审批
不自动删除审计记录
不把未确认的人格变化当作已生效
```

---

# 10. 版本路线

## M1：最小可用知遥

目标：

> 能对话、能记录、能看见记忆和关系、能管理任务与产物、能备份。

范围：

```text
知遥模块注册
角色首页
流式对话
今日同行
记忆候选/确认/拒绝/删除
记忆识海 2D 基础图
关系时间线基础版
任务星图基础版
项目海域基础版
产物仓库基础版
安全中心基础版
备份与迁移基础版
模型健康只读
```

验收：

```text
可以完成一次对话
可以从对话中生成记忆候选
用户可以确认、拒绝、编辑、删除记忆
记忆节点可以搜索和筛选
关系变化有事件依据
任务可以创建、完成、关联项目
产物可以保存和导出
备份可以导出并恢复
高风险操作有审批
CI 通过
Debug APK 可安装
```

## M2：智能成长

目标：

> 知遥开始理解长期上下文、项目和技能，而不只是记住聊天。

范围：

```text
向量检索
语义记忆
知识图谱
记忆冲突检测
间隔复习
任务依赖图
自动任务拆解
技能练习与复盘
灵感转任务
知识摘要和引用
多设备同步
情绪趋势
更完整的模型健康
```

验收：

```text
跨会话能召回相关记忆
冲突记忆能提示用户处理
技能有练习次数、成功率和下次复习时间
项目能自动汇总任务、知识和产物
备份包含完整索引和校验值
```

## M3：沉浸式伴侣与自动化

目标：

> 知遥从文字助手升级为可感知、可表达、可执行的长期伙伴。

范围：

```text
AI 角色立绘/表情/动作
语音合成与语音识别
可选 AI 3D 形象
动态记忆识海
多智能体协作
跨应用自动化
定时工作流
本地模型
插件市场
多端同步
```

验收：

```text
角色表情和对话状态联动
语音交互可用
复杂工作流可审批、可回滚
本地模型可作为可选后端
所有自动化仍受安全中心控制
```

---

# 11. 每个阶段的 SDD 文档

在手机 DSH 中，每个功能都按现有仓库模板生成：

```text
docs/SPEC-zhiyao-m1.md
docs/plan-zhiyao-m1.md
docs/tasks-zhiyao-m1.md
docs/acceptance-zhiyao-m1.md
docs/adr/0011-zhiyao-companion-module.md
```

每个 SPEC 必须包含：

```text
目标
非目标
用户故事
数据模型
API/接口
UI 页面
权限与审批
错误处理
测试计划
迁移方案
回滚方案
验收标准
```

每个 PR 必须包含：

```text
Issue 链接
SPEC 链接
变更说明
测试结果
截图/录屏
数据库迁移说明
回滚方式
密钥检查
伪造数据检查
```

---

# 12. 手机 DSH 执行顺序

你不需要每次重新描述全部需求。直接让 DSH 按下面顺序执行。

## 第一步：只读审计

在手机 DSH 中执行：

```bash
git pull origin main
git status
git log --oneline -5
```

然后要求 DSH 只读分析：

```text
1. 找到 FeatureRegistry、Route、AppShell、AppFeatures 的真实注册方式。
2. 找到现有记忆、人格、情绪、任务、审批、备份、模型健康的数据结构。
3. 确认哪些能力可以直接复用，哪些需要新增。
4. 检查 Room/SQLite 版本、迁移机制和数据库初始化位置。
5. 检查 CI 是否上传 Debug APK。
6. 输出 M1 文件清单、依赖清单、风险和验收标准。
```

不要让 DSH 一开始就大面积重写。

## 第二步：建立分支和文档

```bash
git checkout -b feature/zhiyao-m1
```

生成：

```text
zhiyao/README.md
zhiyao/architecture/00-overview.md
zhiyao/data/*.schema.json
docs/SPEC-zhiyao-m1.md
docs/adr/0011-zhiyao-companion-module.md
docs/acceptance-zhiyao-m1.md
```

## 第三步：实现数据层

优先实现：

```text
ZhiyaoDatabase
Entity
Dao
Repository
Migration
MemoryState
RelationshipState
ApprovalPolicy
```

先写单元测试，再写 UI。

## 第四步：实现最小 UI

按顺序：

```text
知遥首页
对话页
今日同行
记忆识海
关系时间线
任务星图
项目海域
产物仓库
安全中心
备份迁移
```

## 第五步：接入真实模型和 DSH

```text
模型路由
流式输出
记忆抽取
记忆检索
任务创建
审批请求
审计日志
```

## 第六步：构建和验证

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

如果手机性能不足，就推送 GitHub，让 CI 构建并上传 APK。

## 第七步：提交 PR

```bash
git add .
git commit -m "feat(zhiyao): add M1 companion module"
git push -u origin feature/zhiyao-m1
```

然后在 GitHub 创建 PR，等待 CI 通过。

---

# 13. M1 验收清单

M1 完成后必须满足：

```text
[ ] 知遥模块可以从工作台进入
[ ] 知遥首页显示角色、今日任务、待审批和最近关系事件
[ ] 对话支持流式输出、失败重试和消息引用
[ ] 对话内容可以生成记忆候选
[ ] 记忆可以确认、拒绝、编辑、暂停、删除
[ ] 记忆识海可以搜索、筛选并查看来源
[ ] 关系变化有事件、原因和证据
[ ] 任务可以创建、完成、关联项目
[ ] 项目可以关联任务、知识和产物
[ ] 产物可以保存、预览、导出
[ ] 安全中心可以查看权限、审批和审计
[ ] 备份可以导出 ZIP，并在新设备恢复
[ ] API Key、Token、私钥不进入仓库和备份
[ ] 所有高风险操作有审批和回滚
[ ] 单元测试和 Android 构建通过
[ ] Debug APK 可以安装到手机
```

---

# 14. 建议的 M1 任务拆分

```text
M1.0 仓库审计与 SPEC
M1.1 知遥模块注册和路由
M1.2 角色配置与首页
M1.3 对话和流式输出
M1.4 记忆数据层
M1.5 记忆抽取与候选确认
M1.6 记忆识海基础图
M1.7 关系模型与时间线
M1.8 今日同行
M1.9 任务星图
M1.10 项目海域
M1.11 产物仓库
M1.12 安全中心与审批
M1.13 备份迁移
M1.14 CI、APK 产物和 Release
```

每个任务单独提交，不要把所有功能塞进一个巨型 PR。

---

# 15. 风险控制

## 风险 1：现有记忆和知遥记忆重复

处理：

```text
能复用 DSH 宿主记忆就优先读取和投影；
知遥本地只保存伴侣领域的补充数据；
如果宿主没有关系、技能、时间线，再由知遥本地保存。
```

## 风险 2：人格被模型自行改写

处理：

```text
核心人格只读；
成长人格必须候选、审批、版本化、可回滚。
```

## 风险 3：记忆污染

处理：

```text
所有记忆必须有来源、置信度、状态和证据；
冲突记忆不能自动覆盖；
用户可以暂停、删除和导出。
```

## 风险 4：手机无法完整构建

处理：

```text
手机只负责代码、测试和提交；
APK 构建交给 GitHub Actions 或电脑。
```

## 风险 5：密钥泄露

处理：

```text
立即吊销已暴露的 codeload token；
检查 Git 历史、缓存、旧压缩包和备份；
密钥只放 Android Keystore/EncryptedSharedPreferences 或宿主安全存储；
CI 使用 GitHub Secrets，不写入仓库。
```

---

# 16. 最终完成状态

完整版不是“页面全部画完”，而是达到：

```text
知遥可以独立对话
她的记忆可解释、可审查、可删除
她的关系和成长可追踪、可回滚
她能管理任务、项目、知识、灵感、技能和产物
高风险操作有审批和审计
数据可以备份、迁移和恢复
模型、插件、DSH 和 GitHub 能力可以扩展
Android APK 可以稳定构建、安装和发布
```

最终产品形态：

```text
AuraLink：手机 AI OS / DSH 客户端 / 任务与安全底座
知遥：运行在 AuraLink 中的独立 AI 伴侣
```

下一步不需要再讨论方向。直接让手机 DSH 从 **M1.0 仓库审计与 SPEC** 开始执行，生成分支、文档、数据模型和第一批 Kotlin 代码。

> （注：部分内容由豆包 AI 生成）