# 知遥运行日志（取证与结论）

> 只在真机取证时追加；一行一条事实，长输出截断保留关键行，副本数据不入库。

## 2026-12-23 23:35 Z-06 根因

```
12-23 23:35:18.325 27134 27501 W HostStore: vault.seal 失败：InvalidAlgorithmParameterException: Caller-provided IV not permitted
```

结论：`TokenVault` 生成的 AndroidKeyStore 密钥满足 `randomizedEncryptionRequired`（默认 true），
而 `TokenCipher.encrypt` 用 `GCMParameterSpec` 自带 IV，Keystore 直接拒绝 → 加密失败 →
`HostStore.sealForStorage` 降级为内存态、库里 `hosts.token` 落空串。

修复（`fix/token-iv`）：加密不再传 IV，改由 `cipher.init(ENCRYPT_MODE, key)` 生成 12B 随机 IV，
读取 `cipher.iv` 后与密文一起保存；解密仍用保存的 IV。格式 `enc:v1:<IV||ct>` 不变。

同轮 UI 取证（真机 dump）：

```
text="• token 安全存储不可用：token 仅保存在内存中，重启 App 后需要重新输入"
text="• 不可用能力：收件箱、DAG 读取、校验与提交、审批队列与决定 等 31 项"
text="展开能力明细"
```

判定：折叠横幅已生效（31 项压成一行 + 展开按钮）；气泡语义未取到，因当时停在主机详情页而非知遥对话页。

## 2026-12-24 集成分支 fix/zhiyao-integration-v2

- 分支含 3 个提交：`cfa7826` 气泡补 semantics（Z-07）、`cfe25e1` seal/open 失败写日志、`2a21ba6` Cipher 自生成 IV（Z-06）。
- 门禁（本机实跑）：`:app:testDebugUnitTest` 254 项，failures 0、errors 0；`:app:assembleDebug` BUILD SUCCESSFUL，APK 11,559,099 B。
- 未验证：真机连接与 D8/D11 复验（无 adb 通道）；Z-06 关闭条件仍待库里 `hosts.token` 出现 `enc:v1:` 前缀。
- 合并：fast-forward 到 `main`；无 PR（写权限缺口 Z-04）。
- 合并与推送：`main` 快进到 `7c47fc6` 并推送 `origin/main`（`121ee2c..7c47fc6`）。
- 全量门禁（合并后本机复跑）：契约 24/24（`contract.test.mjs`）+ 15/15（`manifest.test.mjs`）、适配层 118/118、后端 66/66、Android 254/254；`:app:assembleDebug` BUILD SUCCESSFUL。

## 2026-12-24 M1.7 关系模型与时间线（数据层）

- 分支 `feature/zhiyao-m1.7-data`：8 维关系状态（初值 0.5）、关系事件（9 类）、单事件单维度位移封顶 0.05、状态钳制 0..1；事件与状态同事务写入。
- `zhiyao.db` 版本 1→2：新增 `zhiyao_relation_state`（单行）与 `zhiyao_relation_events`，`onUpgrade` 只增量建表，不重建、不清空对话与记忆。
- 门禁：`:app:testDebugUnitTest` 260 项（新增 `ZhiyaoRelationTest` 6 项），failures 0、errors 0；`:app:assembleDebug` BUILD SUCCESSFUL，APK 11,559,099 B。
- 未做：时间线 UI 与入口（下一分支）；自动生成关系事件需另立 SPEC。
- 未验证：SQLite 迁移无 JVM/Robolectric 覆盖，仅编译级；真机 v1→v2 升级后旧数据保留——构建通过，待真机验证。

## 2026-12-24 M1.8 今日同行

- 分支 `feature/zhiyao-m1.8-today`：知遥页签新增「今日」，聚合问候、关系状态版本、新记忆候选、今日任务、待审批、最近关系事件。
- 新增 `ZhiyaoToday.kt`：纯函数 `ZhiyaoTodayBriefComposer.compose`，不落库、不调模型；宿主任务/审批不可用时原样透传原因，不以空列表冒充。
- 宿主数据来自既有 `UiState.tasks` / `UiState.approvals`，经 `HomeScreen` 传入，未新增网络调用与契约端点。
- 门禁：`:app:testDebugUnitTest` 267 项（新增 `ZhiyaoTodayTest` 7 项），failures 0、errors 0；`:app:assembleDebug` BUILD SUCCESSFUL，APK 11,559,084 B。
- 缺口：`Z-08` 今日任务无截止字段（见 GAP-BACKLOG）。
- 未验证：真机页面渲染与交互未验（无 adb 通道）——构建通过，待真机验证。

## 2026-12-24 M1.9 任务星图

- 分支 `feature/zhiyao-m1.9-starmap`（`dd1d96b`）：知遥页签新增「星图」，投影宿主任务列表，按项目分簇，支持状态/项目/标题筛选。
- 新增 `ZhiyaoStarMap.kt`：纯函数 `ZhiyaoStarMapComposer`，只映射契约 v1 `TaskSummary` 真实字段；优先级/截止时间/依赖关系/审批状态/执行结果以 `GAPS` 显式声明缺失原因，不伪造。
- 门禁（本机实跑，强制去缓存）：`:app:testDebugUnitTest --rerun-tasks --no-build-cache` 274 项 / 0 failures / 0 errors（46 个测试类，新增 `ZhiyaoStarMapTest` 7 项）；`:app:assembleDebug` BUILD SUCCESSFUL，APK 11,021,570 B。
- 全量门禁（本分支，未触及契约/适配层/后端）：契约 39/39、适配层 118/118、后端 66/66、Android 274/274，均 0 失败。
- 缺口：`Z-09` 任务看板只在 `docs/zhiyao-rules-v2`，主线无看板可勾；`Z-10` 需求台账与任务树在仓库外，CHANGELOG 此前停在增量16。
- 未验证：真机页面渲染与筛选交互未验（无 adb 通道）——构建通过，待真机验证。未推送、未合并。


## 2026-12-24 M1.9 合入 main 与主线看板重建

- 合并：`git merge --ff-only feature/zhiyao-m1.9-starmap`，`main` `a8ca3a7`→`f84ad43`（4 提交：星图实现、门禁与 CHANGELOG、M1-PLAN 状态、四门禁记录）。
- 重复声明核查：`AuraLinkViewModel.kt` 及 `app/src` 全量 grep `pullRequests` / `PullRequest` 均为 0 处，原阻塞已不存在，未改代码。
- 全量门禁（main 本机实跑）：契约 24/24、适配层 118/118、后端 66/66、Android 274/274（46 类，0 failures / 0 errors），`:app:assembleDebug` BUILD SUCCESSFUL，APK 11,021,570 B。
- 看板：在 `main` 重建 `docs/zhiyao/TASK-BOARD.md`（不搬 `docs/zhiyao-rules-v2` 旧版），关闭 `Z-09`。
- 未验证：真机安装与交互（Z-02，无 adb 通道）；SQLite v1→v2 升级仍待真机。
