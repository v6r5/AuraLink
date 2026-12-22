# AuraLink

一个新的 DSH 客户端 Android App：原生 Compose 壳，只经 GitHub Releases 分发。

**最终目标**：可视化工作台 · 记忆引擎 · 桌宠世界 · vibecoding · SDD 规范驱动开发 · GitHub 管理。

**当前状态**：`v0.11.1-debug` —— 只读投影 + 写路径（派活 / 停止 / 审批 / 对话）+ 多主机与本地审计 + 断网入队 + 前端双模式（原生 / DSH 原生 Web）+ 前台健康探测 + 事件流增量刷新 + 审批队列 + traceId 全链路 / 本地审计查看 / 后端 `/health` 分项 + token 迁 Android Keystore / 权限说明 / 依赖扫描 + 工具优先壳（双侧栏 + 路由返回栈 + 扩展注册表）+ 记忆只读投影与宠物域 P0 + **多线路候选（一主机多地址 + 探测择优）**；PR Agent 后端 M0–M2 已实现。详见 [docs/STATUS.md](docs/STATUS.md)、[docs/SPEC-v0.11.1.md](docs/SPEC-v0.11.1.md)。

**边界**：本仓库只做**原生控制台**（Kotlin + Compose，默认原生壳；可选内置 WebView 承载宿主 Web，ADR 0005 / A24，D7 已部分撤销），沙箱部署 / Gecko 内核 / 开机自启属一体式方案（DSHBox 口径，A20），两者共用 `/host-adapter/v1`。手机侧完整使用链条见 [docs/DEPLOYMENT-GUIDE.md](docs/DEPLOYMENT-GUIDE.md)。

## 已有能力

- 原生 Android 壳（Kotlin + Jetpack Compose，默认原生界面；可选 WebView 承载宿主 Web，不注册 JS 桥、不注入 token）
- 手动填入主机地址 + 设备 token，走 `/host-adapter/v1` 连接宿主
- 调用 `GET /meta` 与 `GET /health`，展示主机信息、能力表、降级原因
- 连接信息存本机私有 SharedPreferences，重开自动重连；失败时明确报错、不伪造数据
- 三 Tab 工作台（收件箱 / 任务 / 我的）+ 能力表与降级原因
- v0.2：收件箱 / 任务列表 / 任务详情（overview + messages / subtasks / outputs），不可用块只显示原因码
- v0.3：派活（表单 + 二次确认 + 幂等键）、任务动作（停止带不可逆提示）、审批同意/拒绝（拒绝必填理由）；`expectedVersion` 冲突提示刷新
- v0.4：多主机（SQLite `hosts` 分组 / 网络标签 / 最近状态）+ 一键切换 + 本地审计 `audit` + 待发队列 `outbox` + 旧偏好自动迁移
- v0.5：前端承载（原生 / DSH 原生 Web）+ 前台健康探测（指数退避、离线横幅）+ 本机 / 远程徽标
- v0.6：自研对话面板（追加消息带幂等键）+ 断网入队（派活 / 动作 / 审批 / 对话）+ 契约 `POST /tasks/{taskId}/messages`
- v0.7：事件流增量刷新（`GET /events` 游标、`gap` 断档提示 + 全量重取、最近活动卡片）+ 适配层事件差分与审批提供方注入
- v0.8：收件箱顶部「待审批」队列（能力门禁、无 provider 显示 `NO_PROVIDER`、点选展开同意/拒绝、冲突重取、离线入队）；适配层插件支持注入 `approvalProvider`，`dev-mock-host --approvals` 演示
- v0.9：traceId 全链路（App→适配层→后端）、本地审计只读页（类型/时间筛选+文本导出）、「我的」后端 `/health` 分项展示
- v0.10：设备 token 迁 Android Keystore（AES-256-GCM + 旧数据自动迁移/降级提示）、权限与隐私说明、Dependabot 依赖扫描
- v0.10.1：工具优先壳（UI-REDESIGN Phase 1–4）—— `AppShell` 顶栏/固定 3 核心底栏/响应式左右侧栏与模态抽屉（折叠持久化）、路由 `Route` + 返回栈 `NavState`、编译期扩展注册表 `FeatureRegistry`（槽位/能力门禁/路由解析，不预建业务页）、收件箱/任务筛选写路由 query、后端健康独立页 `/ops/backend-health`、壳内 404
- v0.11：记忆只读投影页 `/ext/memory`（摘要/条目/kind 筛选/只读导出）+ 宠物域 P0 `/ext/pet/{house,expression,settings}`（2D 化身 + 6 情绪投影 + 本机名称/皮肤偏好）+ 「我的」宠物与记忆卡片 + 右栏状态摘要；适配层可注入 `memoryProvider`/`personaProvider`/`emotionProvider` 接线 `/memory` `/persona` `/emotion`，`dev-mock-host --memory --pet` 演示
- v0.11.1：多线路候选——一台主机可存多条地址（本机 / 局域网 / 隧道 / 公网），连接时按优先级两阶段探测（`/meta` 判适配层与 `hostId` → `/health` 判可用）择优；`/connect` 线路列表（连接/重试/编辑/删除/标签/优先级）、「已切换线路」非静默提示、断连卡片逐条列原因、写确认框显示目标主机 + 线路、内置 WebView 同源换线路即重建
- v0.12：派活「目标书」——目标七问结构化填写（目的/完成态/验收证据必填，其余留空不写入），组合成纯文本 goal 提交；与「直接写目标」双模式切换不丢内容；`POST /dispatch` 可带可选 `title`（≤48 字，取目的首行）
- 保存连接、重试、更换主机、断开连接

## 明确不做（当前）

- 不做配对码换 token 流程（契约 v1 未定义配对端点，先手动填 token）
- 不做自带运行时/沙箱部署（属一体式方案，A20）
- 不做 WebSocket 事件通道：按 A19 / ADR 0004 走契约游标 `GET /events`
- 不做桌宠、记忆、vibecoding 业务页（v0.4 之后）
- 不做本地假执行：能力不可用一律置灰 + 原因码
- 不做独立 SPA 承载（v0.6.1 按用户要求移除，自定义前端改走宿主侧，见 [docs/CUSTOM-FRONTEND.md](docs/CUSTOM-FRONTEND.md)）；不上应用商店

## 仓库结构

```
app/                 Android 应用（Compose）
backend/             PR Agent 后端（Node ≥ 22 ESM 零依赖）：M0 骨架 + M1 可观测与安全底座 + M2 稳定性（队列/去重/熔断/限流/告警/指标、提案编排与评审闭环）
adapters/            宿主侧 DSH 插件（auralink-host-adapter：契约 47 端点已接线 6 组 —— meta/health/tasks/dispatch/actions/approvals/events，其余按契约 503 降级）
contract-v1/         宿主适配契约 v1 + 契约测试 + 假宿主
docs/                宪法、决定表、版本规范（SPEC）、验收、ADR
templates/sdd/       SDD 模板（spec / plan / tasks / acceptance）
tools/               辅助脚本（如无 git 时的 GitHub 发布脚本）
.github/             CI、Release、Issue/PR 模板
```

## 构建

正式构建仍走 GitHub Actions 云构建：

1. 推到 `main` → `.github/workflows/ci.yml` 跑契约测试 + 单元测试 + `assembleDebug`，产出 artifact `app-debug`。
2. 打 tag `v*` → `.github/workflows/release.yml` 构建并创建 GitHub Release，附 APK 与 SHA256。
3. Release 签名密钥通过仓库 Secrets 注入（`RELEASE_KEYSTORE_BASE64`、`RELEASE_KEYSTORE_PASSWORD`、`RELEASE_KEY_ALIAS`、`RELEASE_KEY_PASSWORD`）；未配置时回退 debug 签名，仅供内测安装。

环境要求：JDK 17 / Android SDK 35 / Gradle 8.9 / Node ≥ 22。纯 Node 部分（契约 24 条 + 适配层 35 条 + 后端 66 条）不需要 Android 工具链；仓库不带 `gradlew`，本地构建统一走 `tools/build-android-local.sh`（自动注入 `/root/toolchain`，缺件时脚本直接报错退出）。完整步骤见 [docs/INSTALL.md](docs/INSTALL.md)。

本地容器也有一套可用工具链（`/root/toolchain`：JDK 17 + Android SDK 35 + Gradle 8.9）；
arm64 上用 `qemu-x86_64-static` 跑 Google 的 x86_64 `aapt2`，由脚本自动注入 override：

```bash
tools/build-android-local.sh :app:testDebugUnitTest :app:assembleDebug
```

工程镜像与恢复（容器重置不丢，源码常驻共享存储）：

```bash
tools/sync-shared.sh push|pull|diff
tools/build-android-local.sh --src /sdcard/dsh/AuraLink :app:assembleDebug
```

本地验证契约测试（只需 Node ≥ 22）：

```bash
node --test contract-v1/tests/contract.test.mjs
node --test adapters/auralink-host-adapter/test/*.test.mjs
```

## 安装

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

本容器内 `adb` 不可用（platform-tools 为 x86_64），请在电脑侧执行，或把 APK 拷到手机用文件管理器安装（首次需允许「未知来源」）。详见 [docs/INSTALL.md](docs/INSTALL.md) §5。

## 连接宿主

1. 宿主侧安装并启用 host-adapter 插件（`/host-adapter/v1` 可用）。
2. App 里填主机地址：本机 `http://127.0.0.1:3080`（仅本机地址允许 http；远程必须 https，D2）。
3. 填设备 token（宿主侧发放，read 作用域即可）。App 会带 `Authorization: Bearer <token>` 与 `X-Contract-Version: 1.0`。

## 文档

- [docs/constitution.md](docs/constitution.md) —— 不可违背的约束
- [docs/DECISIONS.md](docs/DECISIONS.md) —— 决定表（D0–D12 + 本 App 的决定）
- [docs/STATUS.md](docs/STATUS.md) —— 当前版本、验证证据、待用户拍板项
- [docs/SPEC-v0.3.md](docs/SPEC-v0.3.md) —— 写路径规格与验收项（v0.1/v0.2 同名文件保留）
- [docs/SPEC-v0.9.md](docs/SPEC-v0.9.md) / [docs/acceptance-v0.9.md](docs/acceptance-v0.9.md) —— 可观测打通（traceId / 本地审计 / 后端 health）
- [docs/SPEC-v0.10.md](docs/SPEC-v0.10.md) / [docs/acceptance-v0.10.md](docs/acceptance-v0.10.md) —— 安全收口（Keystore token / 权限说明 / 依赖扫描）
- [docs/SPEC-v0.10.1.md](docs/SPEC-v0.10.1.md) / [docs/acceptance-v0.10.1.md](docs/acceptance-v0.10.1.md) —— 工具优先壳（双侧栏 / 路由 / 扩展注册，UI-REDESIGN Phase 1–4）
- [docs/SPEC-v0.11.md](docs/SPEC-v0.11.md) / [docs/acceptance-v0.11.md](docs/acceptance-v0.11.md) —— 记忆只读投影 + 宠物域 P0（小屋 / 表达 / 设置）
- [docs/SPEC-v0.11.1.md](docs/SPEC-v0.11.1.md) / [docs/acceptance-v0.11.1.md](docs/acceptance-v0.11.1.md) —— 多线路候选（一主机多地址 + 探测择优）
- [docs/SPEC-v0.11.2.md](docs/SPEC-v0.11.2.md) / [docs/acceptance-v0.11.2.md](docs/acceptance-v0.11.2.md) —— 模型 / 线路 / 用量只读投影
- [docs/SPEC-v0.12.md](docs/SPEC-v0.12.md) —— 派活「目标书」（目标七问；规格为补写，实现见 `DispatchBrief.kt`）
- [docs/UI-REDESIGN-SHELL.md](docs/UI-REDESIGN-SHELL.md) —— 工具优先前端设计（底部三核心 + 左右侧栏 + 路由/扩展机制，仅设计文档）
- [docs/SPEC-adapter-v0.3.md](docs/SPEC-adapter-v0.3.md) —— 适配层写端点实现说明
- [docs/DEPLOYMENT-GUIDE.md](docs/DEPLOYMENT-GUIDE.md) —— 手机端安装/权限/配对/保活/运维
- [docs/UPGRADE-GUIDE.md](docs/UPGRADE-GUIDE.md) —— 升级、备份、回滚（三条升级线）
- [docs/MAINTENANCE-CHECKLIST.md](docs/MAINTENANCE-CHECKLIST.md) —— 月度维护清单（备份→更新→验证→清理→保活→回滚）
- [docs/GAP-BACKLOG.md](docs/GAP-BACKLOG.md) —— 缺口总表（G-01…G-49，分类 C/D/B/A，跨册 P0 与路线图）
- [docs/HARDENING-GAP-ROADMAP.md](docs/HARDENING-GAP-ROADMAP.md) —— 生产化加固清单（运维/权限/熔断/安全/发布/App/灾备/文档）逐条差距与排期
- [docs/SPEC-backend-M0.md](docs/SPEC-backend-M0.md) —— PR Agent 后端 M0 规格（骨架/配置/日志/健康/指标/CI）
- [docs/acceptance-backend-M0.md](docs/acceptance-backend-M0.md) —— 后端 M0 验收证据（21 条测试 + 冒烟记录）
- [docs/SPEC-backend-M1.md](docs/SPEC-backend-M1.md) / [docs/acceptance-backend-M1.md](docs/acceptance-backend-M1.md) —— 后端 M1（审计哈希链 / GitHub App / Webhook 验签 / 边界规则）
- [docs/SPEC-backend-M2.md](docs/SPEC-backend-M2.md) / [docs/acceptance-backend-M2.md](docs/acceptance-backend-M2.md) —— 后端 M2（队列 / 去重 / 熔断 / 限流 / 告警 / 提案与评审闭环）
- [backend/README.md](backend/README.md) —— 后端启动、环境变量、接口与配置说明
- [docs/ROADMAP-overall.md](docs/ROADMAP-overall.md) —— 整体方案排期（v0.9→v1.0 + 后端 M0–M3 + 文档/发布）
- [docs/RUNBOOK-SELFCHECK.md](docs/RUNBOOK-SELFCHECK.md) —— 排障手册（自检 → 隔离 patch → 深度修复 → 清数据/重装）
- [docs/CUSTOM-FRONTEND.md](docs/CUSTOM-FRONTEND.md) —— 自定义宿主前端（CSS 主题／UI 插件／独立 SPA 及其维护分工）
- [docs/PRODUCT-PAGES.md](docs/PRODUCT-PAGES.md) —— 六页功能清单的原生/外壳归属（含 WebView 分叉）
- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) —— 需求、系统架构、技术选型及理由、文件结构
- [docs/DATA-MODEL.md](docs/DATA-MODEL.md) —— 本地 SQLite Schema（hosts / audit / outbox）与保留策略
- [docs/API-DESIGN.md](docs/API-DESIGN.md) —— 契约 47 端点、鉴权、幂等与版本控制、错误码
- [docs/INSTALL.md](docs/INSTALL.md) —— 环境、本地/CI 构建、安装与连接宿主
- [docs/OPEN-QUESTIONS.md](docs/OPEN-QUESTIONS.md) —— 待拍板清单（每条带默认值）
- [docs/REPO-SETUP.md](docs/REPO-SETUP.md) —— GitHub 仓库命名、目录、分支、Release 与合规
- [docs/adr/](docs/adr/) —— 架构决定记录
- [AGENTS.md](AGENTS.md) —— 给 AI 协作的边界与命令

## 许可

待定（仓库先 private）。第三方依赖与素材清单在 [docs/licenses.md](docs/licenses.md) 维护。
