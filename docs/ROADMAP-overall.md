# AuraLink 整体方案排期（ROADMAP）

> 2026-12-22 · 基线：v0.8.0（App）+ 后端 M0 已实现（21/21 测试）
> 依据：`docs/HARDENING-GAP-ROADMAP.md`、`docs/SPEC-backend-M0.md`、`docs/adr/0006-pr-agent-backend.md`、`MASTER-PLAN.md` 五大板块
> 口径：按 1 名全职开发者 + 用户评审估算；每里程碑 = 一次 SDD 闭环（SPEC → 实现 → 测试 → acceptance → CHANGELOG），CI 必绿。业余 2–3h/天 时间约为全职的 2 倍。

## 0. 全景

```
已完成 v0.1–v0.8：连接/只读投影/写路径/多主机+审计+outbox/前端双模式+探活/对话/事件游标/审批队列
                     │
App 轨道            ▼
  v0.9 可观测打通 → v0.10 安全收口 → v0.11 记忆引擎+桌宠 → v0.12 vibecoding+DAG/设置 → v0.13 PR 审核页+离线 → v1.0 收尾
Backend 轨道（并行）  M0 骨架 → M1 可观测+安全底座 → M2 队列/熔断/去重 → M3 备份/Changelog → RBAC/灰度（v1.0 前）
文档/发布轨道        随各里程碑交付：部署/排障/运维手册/开发者文档 + CI/Release
```

关键路径：**Backend M0 → M1 → M2 → M3**；App 侧 **v0.9 → v0.10 → v0.11 → v0.12 → v0.13 → v1.0**。PR 审核页（v0.13）需等待 Backend M3 与 PR 域契约扩展。

## 1. 版本排期总表

| 版本 | 主题 | 范围 | 依赖 | 验收门（DoD） | 预估 |
| --- | --- | --- | --- | --- | --- |
| **v0.9** | 可观测打通（✅ 已实现） | App 审计查看（类型/时间筛选 + 文本导出）+ `X-Trace-Id` 透传 + `/health` 分项展示（适配层/后端） | 无 | 单测/构建绿；审计页只读展示；traceId 跨端可串 | 3–5 天 |
| **Backend M0** | 后端骨架 | `backend/` Node ESM 零依赖；配置 schema（禁密钥）+ 历史快照；traceId JSON 日志；`/health`；`/metrics`；CI | 用户已拍板（ADR 0006） | `SPEC-backend-M0` AC-1–AC-8 全过 | 2–3 天 |
| **Backend M1** | 可观测+安全底座（✅ 已实现） | 业务事件日志；GitHub 连通性探测；Webhook HMAC 校验；输入校验（恶意文件名/payload）；大改动保护与既有测试保护；审计哈希链（actor） | M0 | 每条日志带 traceId；Webhook 验签拒绝伪造；>10 文件自主提案被拒绝；改已有测试被拦；审计可校验 | 4–6 天 |
| **v0.10** | 安全收口（✅ 已实现） | token 迁 Android Keystore + 导出脱敏（G-24）；权限弹窗说明（H-31）；本地审计增强；依赖扫描（H-22） | 无（可与 M1 并行） | 磁盘无明文 token 单测；Keystore 不可用降级提示；构建绿 | 3–4 天 |
| **Backend M2** | 稳定性（✅ 已实现） | 任务队列 + 优先级（用户需求 > 巡检）；需求指纹去重；GitHub API 熔断冷却；限流；告警与冷却；降级保留手动审核 | M1 | 队列优先级/去重/熔断恢复/限流/告警去重单测；故障注入演示 | 4–6 天 |
| **v0.11** | 记忆引擎 + 桌宠 P0 | 记忆状态条 + 只读场景/原子记忆 + 导入导出；适配层 `/memory` 接线（下游可用时）；桌宠 2D + 6 情绪投影 + 页面内悬浮层 | 下游 `dsh-prime-memory` / `dsh-world-core` 可用（不可用则按契约降级演示） | 记忆只读与导入导出可演示；无能力时显示原因码；桌宠不伪造情绪 | 8–12 天 |
| **v0.12** | vibecoding + DAG/设置 | vibecoding 模板→项目→步骤→门禁→产物；DAG 只读与 `POST /dag/validate`；设置子页补齐（通知/备份/关于等） | 契约既有 `/vibecoding/*`、`/dag*`；适配层接线 | 流程可走通/门禁可确认；DAG 校验定位节点；设置项逐项可用 | 8–11 天 |
| **Backend M3** | 备份与评审闭环 | `agent-memory` 定时快照/恢复、`auralink-config.json` 变更历史与回滚命令、PR 评审记录导出、自动 Changelog | M2 | 备份恢复演练通过；配置可回滚；Changelog 可从合并 PR 生成 | 3–4 天 |
| **v0.13** | PR 审核 + 离线 | 控制台 PR 列表/diff/预览/评审页（契约 PR 域 minor 或新项目域）；离线缓存已加载 PR/diff 只读、禁止提交；本地黑名单 | M3 + PR 契约扩展 | 列表/diff/评审闭环；离线可看不可写；黑名单过滤；评审记录写审计 | 8–12 天 |
| **v0.14** | 通知与发布体验 | 通知策略（审批/失败/PR 评审）、权限说明补全、版本更新提示、构建制品台账（commit/时间/打包人/校验） | v0.13 / M3 | 通知可关可开；制品台账可查 | 3–5 天 |
| **v1.0** | 收尾 | RBAC/委派（后端）、不可篡改审计、插件灰度与回滚（若启用）、多设备同步（可选）、全量验收、文档四件套、tag v1.0.0 | 全部 | 验收清单全过；CHANGELOG/Registry/排障/运维/部署文档齐 | 6–9 天 |

合计：约 **55–75 个全职工作日**（≈ 11–15 周全职；业余约 22–30 周）。不含系统悬浮窗/Gecko 内核/应用商店等 P1/外部依赖项。

## 2. 周次排期（全职，自 2026-12-23 起）

| 周 | App 轨道 | Backend 轨道 | 文档/发布 |
| --- | --- | --- | --- |
| W1 | v0.9 可观测打通（审计查看 + traceId + health 分项） | M0 骨架 | 后端 README / 部署环境变量 |
| W2 | v0.10 安全收口（Keystore、权限说明、依赖扫描） | M1 可观测+安全底座 | 后端排障（token/Webhook） |
| W3 | v0.11 记忆引擎（只读 + 导入导出） | M2 队列/去重/熔断/限流/告警 | 运维手册初稿 |
| W4 | v0.11 桌宠 2D + 页面内悬浮层 | M2 收尾 + 告警联调 | — |
| W5 | v0.12 vibecoding 流程 | M3 备份/回滚/Changelog | 备份恢复演练记录 |
| W6 | v0.12 DAG + 设置子页 | PR 域契约设计（minor/新项目域 ADR） | API 设计更新 |
| W7 | v0.13 PR 列表/diff/评审页（前半） | M3 完成；PR 后端接口联调 | 开发者文档（插件边界） |
| W8 | v0.13 离线缓存/黑名单（后半） | 联调 + 故障演练 | 排障/运维手册定稿 |
| W9 | v0.14 通知/制品台账 | RBAC/委派/不可篡改审计（前半） | 部署文档定稿 |
| W10 | v1.0 全量验收 + 修复 | RBAC 收尾 + 灰度/回滚（若启用） | CHANGELOG/acceptance v1.0 + tag |

- 若真机验收资源（Shizuku/白名单）仍不可用，凡需真机项标注「未验证」，不阻塞代码里程碑，但 v1.0 不能关闭这些验收项。
- 若下游插件（memory/world/vibecoding）未就绪，对应页面按契约 `503 CAPABILITY_UNAVAILABLE` 降级演示，不伪造数据；接线部分留到下游可用时补。

## 3. 依赖与风险

| 风险/依赖 | 影响 | 对策 |
| --- | --- | --- |
| 下游 DSH 插件能力不稳定（memory/world/vibecoding） | v0.11/v0.12 无法端到端 | 契约优先、降级展示；用 mock-host/注入 provider 演示；不造假数据 |
| PR 域契约未定义 | v0.13 无法开始 | W6 先出契约 minor/新项目域 ADR；后端接口按契约先行 mock |
| GitHub App 申请与私钥配置 | M1 连通性检查被卡 | 先本地 mock/未配置降级；私钥由用户环境注入 |
| 真机验收不可用（Shizuku/白名单） | 部分 AC 长期「未验证」 | 手动安装 APK + 录屏/截图补证；或用户开启 Shizuku |
| 范围膨胀（新需求插队） | 排期滑坡 | 新需求进 planned 不插队；单里程碑超预估 2 倍即停下重评 |
| 记忆写仓库提交过多 | 仓库膨胀 | 首版接受；M3 加独立快照备份与归档，量大迁独立目录（新 ADR） |

## 4. 每版 DoD 通用要求

1. `docs/SPEC-vX.md`（或 `SPEC-backend-Mx.md`）+ `acceptance-vX.md` 先行/同步；
2. 单测 / 契约 / 适配层测试全绿；Android 改动需 `tools/build-android-local.sh :app:testDebugUnitTest :app:assembleDebug --rerun-tasks`；
3. CHANGELOG 更新，无能力项显示原因码、不伪造数据；
4. 文档索引同步（README）、镜像 `tools/sync-shared.sh push`；
5. 需用户提供的资源（真机、Shizuku、GitHub 私钥/仓库）提前一周列出。

## 5. 并行与停点

- 可并行：Backend M* 与 App v0.9/v0.10；文档随里程碑写，不单独拖到最后。
- 建议停点（需用户确认）：W2 末（M1 安全底座后是否继续 M2）、W6 末（PR 域契约形态）、W8 末（PR 审核页范围与离线上线）。
