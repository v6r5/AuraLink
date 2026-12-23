# 验收记录 v1.5（2026-12-23）

> 口径：只记录本轮实测证据；未验证项单列，不计入交付。

## 1. 交付物
| 能力 | 层级 | 提交 | 状态 |
|---|---|---|---|
| 环境包解包（路径白名单/2GiB 上限/失败清理） | 纯逻辑+单测 | a81fb65 | 已验证（5 测） |
| 环境落位（下载→解包→envReady） | VM | 086847a | 已编译，真机未验 |
| dsh-api 契约冻结（协议/鉴权/错误码/版本 0.3.0-rc.4） | 文档 | b95e1ce | 已完成 |
| dsh-api 转发路由 + 内建 ctx.remote + namespaces | adapter | 693d640 / 27b3d1c / 16dd6d0 | 已验证（115 测） |
| dsh-api 数据层（callDshApi / listDshApiNamespaces） | data | e39c5a4 / e63bc59 | 已验证（4 测） |
| dsh-api VM（四态） | VM | 50a6d26 / b6d50e5 | 已编译 |
| dsh-api 调试卡（调用 + 列出命名空间） | UI | f5e67a1 / b6d50e5 | 已编译，真机未验 |
| SAF 纯逻辑（8MiB/文件名净化） | 纯逻辑+单测 | 53dbc26 | 已验证（2 测） |
| SAF 读取器（DISPLAY_NAME/SIZE + SHA-256） | data | 66af031 | 已编译 |
| SAF 上传接线（OpenDocument → uploadAttachment） | UI | 53d11e5 | 已编译，真机未验 |

## 2. 门禁实测（2026-12-23T10:47+08）
- 适配层 `npm test`：**115/115** fail 0
- 契约 `node --test tests/*.test.mjs`：**39/39** fail 0
- 后端 `npm test`：**66/66** fail 0
- JVM（`app/build/test-results/testDebugUnitTest/*.xml`）：**223/223** fail 0
- `bash tools/build-android-local.sh :app:testDebugUnitTest :app:assembleDebug`：**BUILD SUCCESSFUL**

## 3. dsh-api 实测（真实调用取证，2026-12-23）
- `GET /?token=***` → 303（下发会话 cookie）；携 cookie `GET /` → 200
- 携 cookie `GET /api`、`/api/remote.mux`、`/api/sessions/list`、`POST /api`、`/api/goals/current` → **404**（鉴权已过，路由不存在）
- `/api/remote.mux` WebSocket 升级 → **101**；node `ws` 携正确 cookie → **OPEN**（无服务端推送）
- 结论：本实例仅流式 mux 通道；**无一元 `/api/<ns>/<method>` 端点** → 业务调用未通，需宿主加载 adapter 插件走 `ctx.remote`（见 `docs/GUIDE-dsh-api-verify.md`）

## 4. 未完成 / 被阻塞（不计交付）
1. **dsh-api 业务调用**：需宿主装插件（我方无法在容器内加载宿主）；已给指引，未取证。
2. **附件字节上传**：适配层只收元数据；提案 `docs/PROPOSAL-feedback-attachment-bytes.md`（`bf0633f`）待批。
3. **末段二选一（原生 / 完整版）差异化安装**：`a048e1e` 起已删除基础版，仅存选择值 `ParkRootChoice`；各档包清单未定义，未驱动安装。
4. **环境解包后启动规则**：未定义（拉起何种入口 / 仅资源目录）。
5. **APPR-FB 审批**：提案 `docs/PROPOSAL-approvals-feedback-resource.md`（`6136e11`）待批。
6. **真机端到端**：本容器无 adb/模拟器，全部 UI 仅编译级验证。

## 5. 安全事项
- 调试期使用过用户提供的本机 token；探针临时文件（含 cookie）已删除并 `ls` 复核。
- 因 token 曾出现在会话记录中，**建议在 App 内轮换一次 token**。

## 6. 复核记录（2026-12-23T04:19Z）
- 适配层 **115/115**、契约 **39/39**、后端 **66/66**、JVM **247/247**（41 个测试类）、`:app:testDebugUnitTest :app:assembleDebug` **BUILD SUCCESSFUL in 14s**。
- 覆盖并发工作流已提交的路由功能（`e3c33b8`）与末段二选一改造（`a048e1e`，回归用例 `d3a3e76`）。
- 扫描 `app/src/main/res` 与主源码：`基础版`、`三选一` 无残留（仅测试注释记录历史变更）。
