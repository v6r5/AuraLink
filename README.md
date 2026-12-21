# AuraLink（aura-link）

一个新的 DSH 客户端 Android App：原生 Compose 壳，只经 GitHub Releases 分发。

**最终目标**：可视化工作台 · 记忆引擎 · 桌宠世界 · vibecoding · SDD 规范驱动开发 · GitHub 管理。

**当前状态**：`v0.6.1-debug` —— 只读投影 + 写路径（派活 / 停止 / 审批 / 对话）+ 多主机与本地审计 + 断网入队 + **前端双模式（原生 / DSH 原生 Web）+ 前台健康探测**。详见 [docs/STATUS.md](docs/STATUS.md)、[docs/SPEC-v0.6.md](docs/SPEC-v0.6.md)。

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
adapters/            宿主侧 DSH 插件（auralink-host-adapter：/meta + /health）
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

本地容器也有一套可用工具链（`/root/toolchain`：JDK 17 + Android SDK 35 + Gradle 8.9）；
arm64 上用 `qemu-x86_64-static` 跑 Google 的 x86_64 `aapt2`，由脚本自动注入 override：

```bash
tools/build-android-local.sh :app:testDebugUnitTest :app:assembleDebug
```

工程镜像与恢复（容器重置不丢，源码常驻共享存储）：

```bash
tools/sync-shared.sh push|pull|diff
tools/build-android-local.sh --src /sdcard/dsh/aura-link :app:assembleDebug
```

本地验证契约测试（只需 Node ≥ 22）：

```bash
node --test contract-v1/tests/contract.test.mjs
node --test adapters/auralink-host-adapter/test/*.test.mjs
```

## 连接宿主

1. 宿主侧安装并启用 host-adapter 插件（`/host-adapter/v1` 可用）。
2. App 里填主机地址：本机 `http://127.0.0.1:3080`（仅本机地址允许 http；远程必须 https，D2）。
3. 填设备 token（宿主侧发放，read 作用域即可）。App 会带 `Authorization: Bearer <token>` 与 `X-Contract-Version: 1.0`。

## 文档

- [docs/constitution.md](docs/constitution.md) —— 不可违背的约束
- [docs/DECISIONS.md](docs/DECISIONS.md) —— 决定表（D0–D12 + 本 App 的决定）
- [docs/STATUS.md](docs/STATUS.md) —— 当前版本、验证证据、待用户拍板项
- [docs/SPEC-v0.3.md](docs/SPEC-v0.3.md) —— 写路径规格与验收项（v0.1/v0.2 同名文件保留）
- [docs/SPEC-adapter-v0.3.md](docs/SPEC-adapter-v0.3.md) —— 适配层写端点实现说明
- [docs/DEPLOYMENT-GUIDE.md](docs/DEPLOYMENT-GUIDE.md) —— 手机端安装/权限/配对/保活/运维
- [docs/UPGRADE-GUIDE.md](docs/UPGRADE-GUIDE.md) —— 升级、备份、回滚（三条升级线）
- [docs/MAINTENANCE-CHECKLIST.md](docs/MAINTENANCE-CHECKLIST.md) —— 月度维护清单（备份→更新→验证→清理→保活→回滚）
- [docs/GAP-BACKLOG.md](docs/GAP-BACKLOG.md) —— 缺口总表（G-01…G-49，分类 C/D/B/A，跨册 P0 与路线图）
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
