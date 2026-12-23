# 状态（2026-12-22 · v0.11.1 + Backend M2）

## 当前版本

`v0.11.1-debug` —— 只读投影 + 写路径（派活/停止/审批/对话）+ 多主机与本地审计 + 前端双模式（原生 / DSH 原生 Web）+ 前台健康探测 + 事件流增量刷新 + 审批队列 + traceId 全链路 / 本地审计页 / 后端 `/health` 分项 + token 迁 Android Keystore / 权限说明 / 依赖扫描 + 工具优先壳（双侧栏 + 路由返回栈 + 扩展注册表）+ 记忆只读投影 + 宠物域 P0 + **多线路候选（一主机多地址 + 探测择优）**。
APK：`app/build/outputs/apk/debug/app-debug.apk`（versionCode 14 / 0.11.1-debug，10,545,881 B，sha256 `bd9e582d…19c0`，2026-12-22 全量重建产物）。

## 已完成

- 仓库骨架（本地，待推 GitHub）：`/root/工作台app开发/AuraLink`
- **v0.11.2「模型 / 线路 / 用量只读投影」**：适配层接线 `providers` / `models` / `usage` / `model-selection`（GET/PUT，幂等 + 版本冲突 409 + 作用域/等级校验）；App「我的」增只读「模型与用量」卡片（懒加载、能力门禁、三端点全有或全无）；适配层 35→**41**、JVM 148→**153**；见 `SPEC-v0.11.2.md` / `acceptance-v0.11.2.md`。**未做**：`PUT /model-selection` 的 App 写入口（需宿主声明 scope）
- **v0.12「派活目标书」**：`DispatchBrief` 七字段（目标七问）纯逻辑 + `DispatchMode.PLAIN/STRUCTURED` 双模式 + 结构化表单（必填标红 / `n/2000` 计数 / issues 阻塞 / suggestions 弱提示）+ `POST /dispatch` 可选 `title`（≤48，取目的首行）；调用 `DispatchBriefTest` 12 条（JVM 136→**148**）；见 `SPEC-v0.12.md`。**注**：该功能随 `0.11.1-debug`（versionCode 14）构建一并交付，versionName 未单独升到 0.12
- **v0.11.1「多线路候选」（P1–P3 已实现，P4 真机待验）**：一台主机可存多条候选地址（本机/局域网/隧道/公网），连接时按优先级探测择优
  - 数据层：`host_lines` 表 + `hosts.active_line_id`（DB v2→v3 增量迁移，按 `base_url` 回填首选线路，历史远程明文 http 标 `invalid` 不删除）；`HostLines` 纯逻辑（归一化/类型推断/排序/60s 冷却/状态映射）
  - 探测接入：`HostProbe`（404→`not_adapter`、401/403→`unauthorized`、网络→`unreachable`、`hostId` 不符→`host_mismatch`）+ `connect()` 逐条两阶段探测；成功写 `last_ok_at` 并切线路，失败逐条记 `last_status/last_reason`，全失败时断连卡片列原因
  - UI：`/connect` 线路列表（连接/重试/编辑/删除/添加、标签、优先级）、左栏当前线路标签、「我的」线路表、连上后「已切换线路」提示条、写确认框显示目标主机 + 线路、内置 WebView 按同源键重建
  - 修复：多线路下 `save()` 误按 `base_url` 新建主机（改为已知主机按 id 更新）；`saveLine()` 不再清空探测历史
  - 测试：`HostLinesTest` 11 + `HostProbeTest` 7 + `HostUrlTest.origin` 1（JVM 128→**136**）；见 `SPEC-v0.11.1.md` / `acceptance-v0.11.1.md` / `ADR-0007`
- **v0.1「能装能连」**：Kotlin 2.0.21 + Compose + OkHttp；`/meta`、`/health`、URL 安全校验、连接持久化、三 Tab 壳、能力表与降级横幅
- **v0.2「只读投影」**：收件箱 / 任务列表 / 任务详情（overview + messages / subtasks / outputs），`LoadState` 区分失败与空数据
- **v0.3「写路径」**：派活 FAB（表单 + 二次确认）、任务动作（停止不可逆提示）、审批同意/拒绝（拒绝必填理由）；`Idempotency-Key` 一次性复用策略、`expectedVersion`、`VERSION_CONFLICT` 提示刷新、能力门禁、成功后重拉（无乐观更新）
- **v0.7「事件流增量刷新」**：任务页 `GET /events` 游标增量（首调建基线、按 id 去重、最多 100 条；`gap` 断档提示 + 全量重取；失败保留游标）；适配层事件源由会话快照差分推导（内存 500 条、`ev:<seq>` 游标），审批提供方改为注入式（未注入 → `NO_PROVIDER`）
- **v0.8「审批队列」**：收件箱 Tab 顶部「待审批」区（能力门禁；无 provider 显示 `NO_PROVIDER`，不用空列表冒充）；点选条目展开同意/拒绝（拒绝理由必填），决定带 `Idempotency-Key` + `expectedVersion`；`409 VERSION_CONFLICT`/`ACTION_NOT_ALLOWED` 提示并重取队列；网络失败入 `outbox` 复用幂等键；成功后重取队列；适配层插件支持注入 `approvalProvider`，`dev-mock-host --approvals` 注入 2 条示例审批
- **Backend M0（PR Agent 后端骨架）**：新建 `backend/`（Node ≥ 22 ESM 零依赖）；`auralink-config.json` schema 校验 + 敏感键拒绝 + `config-history` 快照原子保存；traceId JSON 行日志（脱敏）；`/health` 四检查项；`/metrics` 计数器注册表；`agent-memory/` 初始化；CI 新增 backend job；测试 21/21（见 `acceptance-backend-M0.md`）
- **Backend M1（可观测与安全底座）**：审计哈希链 + `audit:verify` CLI；GitHub App JWT/installation token + `/health` 真实连通性；`POST /github/webhook` HMAC 验签 + 输入校验 + 写审计；`src/validate.mjs` 与 `src/rules.mjs`（受保护路径/既有测试/仅格式化/大改动保护）；测试 39/39（见 `acceptance-backend-M1.md`）
- **Backend M2（稳定性与评审编排）**：持久化任务队列（优先级/背压/重启恢复/重试/指纹去重）；熔断器 + 滑动窗口限流接入 GitHub 客户端；告警引擎（PR 失败/Webhook/巡检/token 到期，冷却去重）；PR 提案编排（注入 generator→规则→建 PR→审计/指标/告警，熔断延迟）与评审/CI 闭环；agent-memory 最小读写 + 指标埋点；测试 66/66（见 `acceptance-backend-M2.md`）
- **v0.9「可观测打通」**：`HostApi` 请求带 `X-Trace-Id` 并解析响应头 traceId；适配层沿用/重生成 + 响应头回传 + 可选请求日志；local audit v2（`trace_id`，`ALTER TABLE` 保留旧记录）；本地审计只读页（类型/时间筛选 + 文本导出）；「我的」后端 `/health` 四项分项展示与地址持久化（见 `SPEC-v0.9.md` / `acceptance-v0.9.md`）
- **v0.9 真机审核（2026-12-22）**：真机连接 Mock 宿主 `127.0.0.1:3999`（`--approvals`）+ 后端 `127.0.0.1:8787`；待审批队列、本地审计（trace/筛选/导出文本）、后端健康分项、审批决定、任务/事件流/对话回归均正常（用户确认「全部正常」；后端日志 `03:35:41 UTC GET /health 200 degraded traceId=0a858d82…`）
- **v0.10「安全收口」**：token 迁 Android Keystore（TokenCipher AES-256-GCM + TokenVault AndroidKeyStore；旧 SQLite/SharedPreferences 明文自动迁移并清除；不可用降级内存 + 首页提示）；权限与隐私说明（连接页 + 我的）；`.github/dependabot.yml` 四个生态；见 `SPEC-v0.10.md` / `acceptance-v0.10.md`
- **v0.10.1「工具优先壳」**（UI-REDESIGN-SHELL Phase 1–4）：`ui/shell/` 新增 `AppShell`（顶栏 + 固定 3 核心底栏 + 响应式左右侧栏/模态抽屉 + 折叠持久化）、`Route`/`NavState` 路由返回栈、`FeatureRegistry` 编译期扩展注册表（槽位/能力门禁/路由解析，生产为空不预建业务页）、`TaskFilters`；`UiState` 用 `nav` 替代 `tab`/`selectedTaskId`/`auditOpen`（派生属性兼容）；左侧栏（主机/派活/刷新/收件箱与任务筛选/审计/后端健康/扩展区）与右侧栏（主机状态/待办队列/任务上下文/最近活动/快捷运维）；后端健康独立页 `/ops/backend-health`、壳内 404；见 `SPEC-v0.10.1.md` / `acceptance-v0.10.1.md`
- **适配层**：`/meta`、`/health`、`/tasks`、`/tasks/{id}`（会话映射）、`/events`（快照差分 + 游标）、`/approvals*`（注入提供方）、`POST /dispatch`（建会话 + 投提示词）、`POST /tasks/{id}/actions`（仅 stop = cancel）、`POST /tasks/{id}/messages`；Bearer 鉴权 + 版本协商 + 幂等回执 24h
- **测试**：JVM **153/153**（含 Route 29 / FeatureRegistry 17 / TaskFilters 8 / PetDomain 10 / HostLines 11 / HostProbe 7 / HostUrl 5 / DispatchBrief 12 / ModelsProjection 5 / ReadOnlyProjection 6 / ReadOnlyEndpoint 3）、契约 24/24、清单校验 15/15、适配层 **41/41**、后端 66/66
- **SDD 文档**：constitution、DECISIONS（D0–D12 + A1–A21 + O1–O8）、SPEC/acceptance v0.1–v0.8、plan v0.1–v0.3、tasks v0.1–v0.4、ADR 0001–0004、`DEPLOYMENT-GUIDE.md` / `UPGRADE-GUIDE.md` / `MAINTENANCE-CHECKLIST.md` / `GAP-BACKLOG.md` + `gaps/` 四分册、模板与 Issue/PR 模板
- **构建**：本地工具链（JDK 17 + SDK 35 + Gradle 8.9 + qemu aapt2）可产 debug/release；CI（契约测试 + 单测 + APK）/ Release（tag 触发、签名可选、SHA256）

- **v0.11「记忆只读投影 + 宠物域 P0」**：`GET /memory` 只读页 `/ext/memory`（摘要/条目/kind 筛选/只读导出复制，`items=null` 与空列表区分，App 不建第二套记忆库）；宠物域 P0 `FeatureModule(id=pet, parentCore=ME)` → `/ext/pet/{house,expression,settings}`（Canvas 2D 化身 + 6 情绪色 + 名称以宿主人格优先、本机名称回退 + 互动/表达/宿主设置写入口一律置灰 `UNSUPPORTED`）；宠物本机外观偏好 `PetPrefs` + `PetSkinCatalog`（大肥鱼两套 `PENDING_DECISION` 不可选）；「我的」宠物/记忆卡片与右栏两个摘要区块；适配层可注入 `memoryProvider`/`personaProvider`/`emotionProvider` 接线三端点（未注入 503 `NO_PROVIDER`、非法 502 `UPSTREAM_UNAVAILABLE`），`dev-mock-host --memory --pet` 演示；见 `SPEC-v0.11.md` / `acceptance-v0.11.md`
## 本地验证（2026-12-21）

- `tools/build-android-local.sh :app:testDebugUnitTest :app:assembleDebug --rerun-tasks` → BUILD SUCCESSFUL 53s，41 任务全量执行
- JVM 单测 27/27；契约 21/21；适配层 26/26
- **v0.11.1 全量验证（2026-12-22）**：`tools/build-android-local.sh :app:testDebugUnitTest :app:assembleDebug --rerun-tasks` → BUILD SUCCESSFUL 55s，41 任务全部 executed；JVM 136/136；契约 24/24、适配层 35/35、后端 66/66；`assembleRelease`（R8 + lintVitalRelease）BUILD SUCCESSFUL 1m24s；APK versionCode 14 / 0.11.1-debug，10,545,881 B，sha256 `bd9e582d…19c0`；`dev-mock-host 3999` 冒烟：`/meta` 200（能力 ready）、无 token 401、非适配层路径 404（与 `HostProbe.classify` 判据一致）
- **v0.11.0 全量验证（2026-12-22）**：`tools/build-android-local.sh :app:testDebugUnitTest :app:assembleDebug --rerun-tasks` → BUILD SUCCESSFUL 46s；JVM 117/117；契约 24/24、适配层 35/35、后端 66/66；APK 10,496,729 B，sha256 `07a3631e…0acb4`；`dev-mock-host 3998 --memory --pet` 冒烟：meta 三项 ready、/memory 3 条、/persona 小蓝、/emotion calm
- **v0.10.1 全量验证（2026-12-22）**：`tools/build-android-local.sh :app:testDebugUnitTest :app:assembleDebug` → BUILD SUCCESSFUL 41s（`--rerun-tasks` 全量重建）；JVM 98/98；契约 22/22、适配层 31/31、后端 66/66；APK 10,414,809 B，sha256 `61e42316…57124`
- **v0.4 数据层**：SQLite `hosts/audit/outbox`（`LocalDb.kt`），旧 SharedPreferences 自动迁移；「我的」Tab 列主机并切换
- 全量复跑（2026-12-22）：JVM 27/27、契约 21/21、适配层 26/26；`assembleDebug` BUILD SUCCESSFUL
- APK 0.6.1：versionCode 7 / versionName 0.6.1-debug，10,218,143 B，sha256 `d495d4b69854066b589232f36cdecf4fdd04fc3fed5a3f8bfcc5486643a17227`；JVM 27/27、契约 21/21、适配层 26/26
- 真机安装与验收仍未完成：`phone_sh` 后端不可用（Shizuku 未启动）、手机控制白名单为空

- 工程镜像：`/sdcard/dsh/AuraLink`（122 文件，逐文件哈希一致）；`tools/sync-shared.sh pull` 可一步恢复
- 共享存储构建已验证：`--src /sdcard/dsh/AuraLink :app:assembleDebug` → BUILD SUCCESSFUL 14s，产物 `AuraLink-0.6.1-debug.apk`（sha256 `08df1b12…e5c9`）
- 全量复验（2026-12-22 · v0.6.1）：`tools/build-android-local.sh :app:testDebugUnitTest :app:assembleDebug` → BUILD SUCCESSFUL 20s；JVM 27/27、契约 21/21、适配层 26/26
- 全量重建（2026-12-22 · v0.6.1）：同一命令追加 `--rerun-tasks` → BUILD SUCCESSFUL 40s，41 个任务全部 executed（无 UP-TO-DATE）；JVM 27/27（HealthProbe 4 + HostApi 19 + HostUrl 4）、契约 21/21、适配层 26/26；APK 10,218,143 B，sha256 `d495d4b6…7227`
- 全量重建（2026-12-22 · v0.7.0）：`tools/build-android-local.sh :app:testDebugUnitTest :app:assembleDebug --rerun-tasks` → BUILD SUCCESSFUL 36s，41 个任务全部 executed；JVM 36/36（EventFeed 7 + HostApi 21 + HealthProbe 4 + HostUrl 4）、契约 21/21、适配层 29/29；APK versionCode 8 / 0.7.0-debug，10,218,143 B，sha256 `154a23eb…b77d`
- 可复现性复验（2026-12-22 · v0.7.0）：`tools/build-android-local.sh clean :app:testDebugUnitTest :app:assembleDebug` → BUILD SUCCESSFUL 15s（42 任务，20 executed / 22 from cache）；JVM 36/36（7+4+21+4，failures 0）；APK 10,218,143 B 且 sha256 与上条**完全一致**（字节级可复现），证明安装说明里的构建路径可重复
- 全量重建（2026-12-22 · v0.8.0）：`tools/build-android-local.sh :app:testDebugUnitTest :app:assembleDebug --rerun-tasks` → BUILD SUCCESSFUL 43s，41 个任务全部 executed；JVM 37/37（EventFeed 7 + HostApi 22 + HealthProbe 4 + HostUrl 4）、契约 22/22、适配层 30/30；APK versionCode 9 / 0.8.0-debug，10,234,527 B，sha256 `9a583c87…7793`
- 镜像一致性（2026-12-22）：手机侧镜像目录随仓库一并更名为 `/sdcard/dsh/AuraLink`，`tools/sync-shared.sh diff` → 一致（122 个文件）；顺带修掉该脚本 diff 误把 `.git` 算作差异的问题
- GitHub（2026-12-22）：远端 `https://github.com/v6r5/AuraLink.git`；PAT 具备 Contents: RW（`perms.push=true`，此前 403 已解决）；`main` 已推送并建立跟踪，本地 HEAD 与远端同为 `d6f7d6f`

## 等待用户

1. **真机装 0.11.1 APK**（`/sdcard/dsh/dist` 或本地产物）验收多线路：连接页增删线路/改优先级、断网后自动换下一条并出现「已切换线路」提示、全线路失败时断连卡片逐条列原因、写确认框显示目标主机 + 线路；顺带回归窄/中/宽屏双侧栏与返回键（本机 Shizuku 不可用，未自动安装）。
2. **v0.11.0→v0.11.1 升级迁移**（AC-6）：需真机覆盖安装验证 `host_lines` 回填、审计与待发队列不丢（JVM 无 SQLite 运行时，无法在此容器取证）。
3. 推送 GitHub：回「推」后按惯例提交并 `node tools/push-to-github.mjs`，看 Actions 产物。
4. 下一里程碑 **v0.11.2**（适配层接线 `providers/models/model-selection/usage` + App 按主机展示）仍需契约 minor 或 provider 注入方案定稿。
5. 若要继续做扩展业务页，先走 `FeatureRegistry` 注册并在 SPEC/ADR 定义能力依赖与 `parentCore`。

## 下一步（v0.11.2 候选）

- 记忆引擎（只读 + 导入导出）+ 适配层 `/memory` 接线（需契约 minor 或 provider 注入）
- 宠物域 P0（小屋/表达/设置）作为 `FeatureModule id=pet, parentCore=ME` 接入 `/ext/pet/*`；页面内 2D 化身与 6 情绪投影（只投影 `dsh-world-core`，不伪造）
- 真机端到端验收：安装 0.10.1 连真实宿主 / `dev-mock-host --approvals`
- 后续：v0.11b–v0.11h（世界/记忆/生活/皮肤、多模态+模型余额、渠道、悬浮窗、浏览器桥接、对话体验、自动路由）按 `ROADMAP-overall.md`

## 关键默认值（可改）

- 应用名：AuraLink；applicationId：`dev.auralink`（debug 为 `.debug`）
- minSdk 26 / target & compileSdk 35；JDK 17；AGP 8.7.3；Gradle 8.9；Kotlin 2.0.21
- 仓库名暂定 `AuraLink`；许可待定

## 增量进度（2026-12-22 · 本轮批次 v0.11.3 / v0.13 / v0.14 部分）

- **v0.11.3 外部应用入口**：Park 引导安装（白名单→空间→下载→SHA-256→系统安装器），SPEC/acceptance/ADR 0009；已提交。
- **v0.13 只读扩域（C 类）**：适配层 + App「我的」增 `/agents`、`/projects`、`/maintenance` 三块只读投影（provider 注入 + normalize + 四态 UI + 能力门禁）。**FILE-001/002 阻塞**：`/files/list` 需 root=宿主声明允许根，契约 v1 未暴露，见 `docs/CONTRACT-MINOR-PROPOSAL-v1.1.md`。
- **v0.14 部分**：`我的` 增「关于 / 自检」「离线队列」只读卡片（SET-008/AUDIT-001/AUDIT-005 简化）。待做 HOME-001 聚合首页、AUDIT-002/004/006、SET-002/003。
- **规划**：`docs/GAP-vs-page-spec.md`（97 页×代码×契约差距）、`docs/CONTRACT-MINOR-PROPOSAL-v1.1.md`（D 类域加法式契约提案，待拍板）。
- **本轮全量验证**：契约 24/24、适配层 47/47、后端 66/66、JVM 167/167、`assembleDebug` 产物 `app-debug.apk` 11,387,197 B。
- **阻塞/待拍板**：① 契约 minor v1.1（对话/通知/知识库等 D 类域，公共 API 面）需批准；② IA 3-Tab vs 规格 5-Tab（默认保留 3-Tab + 扩展）；③ 真机/模拟器未接（Shizuku 未起、白名单空），UI 仅编译验，像素未验。

## 增量（2026-12-23 · 契约 v1.2 通知设置 + 记忆写全链闭合）

- **契约 v1.2 正式并入**：`contract-v1/host-adapter-contract.v1.json` 1.1→1.2，只增 7 端点（`/notification-settings` GET/PUT、`/memories/{id}` PUT、`/memories/{id}/merge`、`/memories/import`、`/memory-policies` GET/PUT）+ 2 能力键（notification-settings、memory-write）；端点 57→64、能力键 27→29。`cfa09c8`
- **通知设置全链**：适配层 provider/handler + HostApi DTO/fetch/save + VM + 「通知设置」卡。`2e3764d`
- **记忆写全链**：PUT（编辑，`9c586cf`/`9e9ae62`）、import（`b8d6926`/`101295d`/`b3db436`）、policies GET/PUT（`7febd3c`/`101295d`/`b3db436`/`a9b8534`）、merge（`7febd3c`/`101295d`/`e0a02c6`）——适配层·数据层·VM·UI 均闭合。
- **v1.3 壳→环境→详情分段→选择**：`1825c66`/`c0d0d6c`；**2026-12-23 起由三选一收敛为二选一（原生 / 完整版，`a048e1e`）**；环境包已解包落位（`a81fb65`/`086847a`），无内置清单时整链置灰。
- 全量验证（2026-12-23T08:45+08）：适配层 108/108、契约 39/39、后端 66/66、JVM 212/212、assembleDebug OK。
- 仍未完成/阻塞：环境解包落位、真机端到端、APPR-FB 审批（需审批域 resource=feedback）、SAF 文件选择器；UI 全部仅编译级验证。

## 增量（2026-12-23 · 契约 v1.1 并入 + v0.20 插件）

- **契约 v1.1 正式并入**：`contract-v1/host-adapter-contract.v1.json` 1.0→1.1，只增：+10 端点(57)、+5 能力键(chats/notifications/knowledge/feedback/diagnostics)；契约测试随版本更新（version/端点/能力键/写端点 creation/版本头断言）。回退：/tmp/contract-v1.0.backup.json + git。
- **v0.20 插件列表只读 PLUGIN-001**：适配层 `/plugins`（adapter-first）；HostApi PluginInfo；VM pluginsView；「我的·插件（只读）」卡。
- **本轮已落 App 域**：连接/多线路/写队列/审计/模型用量/宠物/记忆只读 + 反馈(FB-001..009,012) + 通知(NOTI-001/002) + 知识库(KB-001/002) + 插件(PLUGIN-001) + 对话只读 + 服务状态只读 + 智能体/项目只读 + 外观/语言/关于自检/离线队列/外部应用。
- 全量验证（2026-12-22T21:21Z）：契约 24/24、适配层 71/71、后端 66/66、JVM 187/187、assembleDebug OK。
- 待续（需再扩契约或 adapter-first）：安全/备份/通知设置/记忆写(需 ADR)/KB 文档/项目详情/智能体详情。

