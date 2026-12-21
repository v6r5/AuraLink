# 状态（2026-12-22 · v0.6.1）

## 当前版本

`v0.6.1-debug` —— 只读投影 + 写路径（派活/停止/审批/对话）+ 多主机与本地审计 + **前端双模式（原生 / DSH 原生 Web）** + 前台健康探测。
APK：`/sdcard/dsh/dist/AuraLink-0.6.1-debug.apk`（10,201,775 B，sha256 `08df1b12…e5c9`）。

## 已完成

- 仓库骨架（本地，待推 GitHub）：`/root/工作台app开发/AuraLink`
- **v0.1「能装能连」**：Kotlin 2.0.21 + Compose + OkHttp；`/meta`、`/health`、URL 安全校验、连接持久化、三 Tab 壳、能力表与降级横幅
- **v0.2「只读投影」**：收件箱 / 任务列表 / 任务详情（overview + messages / subtasks / outputs），`LoadState` 区分失败与空数据
- **v0.3「写路径」**：派活 FAB（表单 + 二次确认）、任务动作（停止不可逆提示）、审批同意/拒绝（拒绝必填理由）；`Idempotency-Key` 一次性复用策略、`expectedVersion`、`VERSION_CONFLICT` 提示刷新、能力门禁、成功后重拉（无乐观更新）
- **适配层**：`/meta`、`/health`、`/tasks`、`/tasks/{id}`（会话映射）、`POST /dispatch`（建会话 + 投提示词）、`POST /tasks/{id}/actions`（仅 stop = cancel）；Bearer 鉴权 + 版本协商 + 幂等回执 24h
- **测试**：JVM 23/23、契约 21/21、适配层 24/24
- **SDD 文档**：constitution、DECISIONS（D0–D12 + A1–A21 + O1–O8）、SPEC/plan/tasks/acceptance v0.1–v0.3、ADR 0001–0004、`DEPLOYMENT-GUIDE.md` / `UPGRADE-GUIDE.md` / `MAINTENANCE-CHECKLIST.md` / `GAP-BACKLOG.md` + `gaps/` 四分册、模板与 Issue/PR 模板
- **构建**：本地工具链（JDK 17 + SDK 35 + Gradle 8.9 + qemu aapt2）可产 debug/release；CI（契约测试 + 单测 + APK）/ Release（tag 触发、签名可选、SHA256）

## 本地验证（2026-12-21）

- `tools/build-android-local.sh :app:testDebugUnitTest :app:assembleDebug --rerun-tasks` → BUILD SUCCESSFUL 53s，41 任务全量执行
- JVM 单测 23/23；契约 21/21；适配层 24/24
- **v0.4 数据层**：SQLite `hosts/audit/outbox`（`LocalDb.kt`），旧 SharedPreferences 自动迁移；「我的」Tab 列主机并切换
- 全量复跑（2026-12-22）：JVM 23/23、契约 21/21、适配层 24/24；`assembleDebug` BUILD SUCCESSFUL
- APK 0.6.1：versionCode 7 / versionName 0.6.1-debug，sha256 `08df1b125fc677ad2ab782159d6ea3cf8572aa7516d317c3b729662b4824e5c9`；JVM 27/27、契约 21/21、适配层 26/26
- 真机安装与验收仍未完成：`phone_sh` 后端不可用（Shizuku 未启动）、手机控制白名单为空

- 工程镜像：`/sdcard/dsh/AuraLink`（122 文件，逐文件哈希一致）；`tools/sync-shared.sh pull` 可一步恢复
- 共享存储构建已验证：`--src /sdcard/dsh/AuraLink :app:assembleDebug` → BUILD SUCCESSFUL 14s，产物 `AuraLink-0.6.1-debug.apk`（sha256 `08df1b12…e5c9`）
- 全量复验（2026-12-22）：`tools/build-android-local.sh :app:testDebugUnitTest :app:assembleDebug` → BUILD SUCCESSFUL 20s；JVM 27/27、契约 21/21、适配层 26/26
- 镜像一致性（2026-12-22）：手机侧镜像已由旧名 `AuraLink` 改为 `AuraLink`，`tools/sync-shared.sh diff` → 一致（122 个文件）；顺带修掉该脚本 diff 误把 `.git` 算作差异的问题
- GitHub（2026-12-22）：远端已修正为 `https://github.com/v6r5/AuraLink.git`（原 `AuraLink` 大小写不符，301/认证失败）；仓库私有且为空；**当前 PAT 只有 metadata 读权限**，`git push` 返回 403（缺 Contents: RW）

## 等待用户

1. GitHub 仓库已存在（`v6r5/AuraLink`，private、空），远端与凭据已配好；**还差可写 token**：fine-grained PAT 需勾选 Contents: Read and write + Workflows: Read and write。
2. 可写 PAT 写入 `/sdcard/dsh/.secrets/github-token`；`v6r5/AuraLink` 写入 `/sdcard/dsh/.secrets/github-repo`（该目录目前为空，凭据暂存在 `~/.git-credentials`）。
3. 回一句「推」→ `node tools/push-to-github.mjs "feat: v0.3 write path"`，看 Actions 产物。
4. 真机安装：手机文件管理器点 `/sdcard/dsh/dist/AuraLink-0.3.0-debug.apk`，或启动 Shizuku 后我用 `pm install`。
5. （可选）备份 profile 并同意后，把 `adapters/auralink-host-adapter` 装进 DSH profile → 真机用 `http://127.0.0.1:3080` + 设备 token 连真实宿主，端到端验派活。
6. 拍板 `DEPLOYMENT-GUIDE.md` 里的两项：**多 host 管理**与**扫码配对**是否进 v0.4（配对需契约 minor）。

## 下一步（v0.4 候选）

- 多 host 管理（连接列表 + 切换 + 每 host 独立 token，O6）
- `GET /events` 游标事件端点 + 打开页面增量刷新 + `gap` 全量重取（A19/O8）
- 任务详情四视图、DAG 只读与校验（契约已有 `POST /dag/validate`）
- 桌宠 P0（页面内悬浮，情绪只投影 `dsh-world-core`）
- token 迁 Android Keystore（A8/O3）

## 关键默认值（可改）

- 应用名：AuraLink；applicationId：`dev.auralink`（debug 为 `.debug`）
- minSdk 26 / target & compileSdk 35；JDK 17；AGP 8.7.3；Gradle 8.9；Kotlin 2.0.21
- 仓库名暂定 `AuraLink`；许可待定
