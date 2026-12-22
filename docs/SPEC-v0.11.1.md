# SPEC v0.11.1 — 多线路候选（一主机多地址 + 探测择优）

> 状态：**P1 数据层 + P2 探测接入 + P3 UI 已实现**（2026-12-22）；P4 真机回归待用户设备
> 验证：JVM 136/136、契约 24/24、适配层 35/35、后端 66/66；`assembleDebug` / `assembleRelease` 均 BUILD SUCCESSFUL（证据见 `docs/acceptance-v0.11.1.md`）
> 依据：`docs/adr/0007-host-line-candidates.md`；`docs/UI-REDESIGN-SHELL.md` §23；`docs/DECISIONS.md` A7/D2
> 范围：纯 App 侧（数据层 + 连接逻辑 + UI），**不改契约、不新增依赖、不动适配层**

## 0. 与既定排期的关系

| 编号 | 内容 | 状态 |
| --- | --- | --- |
| **v0.11.1（本 SPEC）** | 多线路候选：一台主机多个地址 + 探测择优 | P1–P3 已实现；P4 真机待验 |
| v0.11.2（原「按主机计量接线」） | 适配层接线 `providers/models/model-selection/usage` + App 按主机展示 | 未开始 |
| v0.11i（§23） | 多主机整合：跨页 host 隔离、写确认目标绑定 | 依赖 v0.11.1/0.11.2 |

> 编号说明：基线已到 **v0.11.0**（记忆只读投影 + 宠物域 P0）。多线路作为其后的小里程碑占用 **v0.11.1**；此前口头把「适配层接线」称作 v0.10.2/v0.10.3，现统一为 **v0.11.2**。

## 1. 目标

让「一台主机」可以保存多条候选地址（本机回环 / 局域网 / 隧道 / 公网），连接时按优先级探测并选中第一条可用线路；换网络不换主机、不丢 `hostId`、不动审计与待发队列。

## 2. 功能需求

| 编号 | 需求 | 状态 |
| --- | --- | --- |
| FR-1 | `host_lines` 表：`id/host_id/url/kind/label/priority/last_status/last_reason/last_ok_at/last_try_at/created_at`；`UNIQUE(host_id,url)`；`INDEX(host_id,priority)` | ✅ |
| FR-2 | `hosts` 增列 `active_line_id`；`upsertHost` 在 REPLACE 时保留该列（否则「新建/更新主机」会清空当前线路） | ✅ |
| FR-3 | DB v2→v3 迁移：`ALTER hosts ADD active_line_id` + 建表 + 按 `base_url` 回填一条 `priority=0` 的首选线路（id 由 hostId 决定，可重复执行）；历史远程明文 http 标 `invalid` 并保留 | ✅ |
| FR-4 | 纯逻辑（`HostLines`）：地址归一化（复用 `HostUrl`）、类型推断（loopback/lan/tunnel/direct）、探测排序（priority → 最近成功 → 最久未试）、60 秒失败冷却、`invalid` 不探测、状态码映射 | ✅ |
| FR-5 | `HostStore`：`lines/activeLine/saveLine/removeLine/activateLine/recordProbe/ensurePrimaryLine`；`load()` 返回**当前线路**地址；`save()` 新主机自动补首选线路 | ✅ |
| FR-6 | 探测状态机接入 `connect()`：按 `HostLines.orderForProbe` 逐条试；两阶段探测（`/meta` 先判是否适配层与 hostId 相符 → 再取 `/health`）；`/meta.hostId` 不符 → `host_mismatch` 拒该线路；全部失败 → 断连卡片逐条列原因 | ✅ `probeCandidates()` + `HostProbe` |
| FR-7 | UI：`/connect` 地址列表（增删/标签/优先级/连接/重试）、左栏主机卡显示当前线路标签、「我的」线路表、「已尝试 N 条线路」断连卡片 | ✅ `ConnectScreen` / `ShellSidebars` / `HomeScreen` |
| FR-8 | 写确认框显示「目标主机 + 当前线路标签」；换线路后重试复用同一 `Idempotency-Key` | ✅ `writeTarget()` + 既有幂等键复用策略 |
| FR-9 | 换线路若 `scheme+host+port` 变化，销毁并重建 WebView（不沿用 cookie） | ✅ `HostUrl.origin()` + `key(origin)` |

## 3. 非功能需求

- **不伪造**：线路状态只来自真实探测；`last_ok_at` 只在 200 + `hostId` 匹配时写入。
- **不跨主机回退**：候选集合以 `host_id` 过滤；A 主机全失败不得使用 B 主机线路。
- **单活**：同一时刻只有一个 `Connection.Connected`。
- **不新增依赖**：只用 `java.net.URI` + `HostUrl`；SSH 转发（`KIND_SSH`）仅预留常量，不实现。
- **可解释**：每条线路失败都有 `last_status` + `last_reason`，UI 不显示「未知错误」。

## 4. 实现要点

- `HostLines.orderForProbe`：`priority ASC` → `lastOkAt DESC` → `lastTryAt ASC`；冷却中的线路排到最后但**不被剔除**（用户手点重试仍能试）。
- `HostLines.candidates(lines, triedIds, now)`：跳过已试；全部试过则回退为按序（一轮内不死循环）。
- `HostLines.statusOfProbe`：业务错误码优先于 HTTP 码（`HOST_MISMATCH` 是 200 + 内容不符，不能判成 ok）。
- `LocalDb.upsertLine` 用 `CONFLICT_REPLACE` 配合 `(host_id,url)` 唯一索引天然去重。
- `LocalDb.activeLine`：指向的线路不存在或不属于该主机时，退化为 `priority` 最小的那条。

## 5. 验收

| 编号 | 断言 | 证据 | 状态 |
| --- | --- | --- | --- |
| AC-1 | 远程明文 http 被拒绝；回环 http 与任意 https 归一化后去尾斜杠 | `HostLinesTest`（3 条） | ✅ |
| AC-2 | 类型推断：loopback / 私网 lan / tailscale 与隧道域名 / 公网 direct | `HostLinesTest` | ✅ |
| AC-3 | 探测顺序：priority 优先、同优先级按最近成功、冷却排最后、`invalid` 不参与 | `HostLinesTest`（4 条） | ✅ |
| AC-4 | 状态映射与 `needsReason`；`HOST_MISMATCH` 不被判成 ok | `HostLinesTest` | ✅ |
| AC-5 | 同一主机同一地址线路 id 稳定；重复添加不产生第二行 | `HostLinesTest` + `LocalDb` 唯一索引 | ✅（逻辑）/ ⏳（真机） |
| AC-6 | v2 库升级到 v3：主机/审计/outbox 全部保留；历史远程明文 http 标 invalid 不删除 | `LocalDb.onUpgrade` 增量迁移（代码走查）+ 真机迁移走查 | ⏳ 真机（本容器无 SQLite 运行时） |
| AC-7 | 首选线路不可达 → 自动试下一条并连上；UI 显示「已切换线路」，非静默 | `HostProbeTest`（换线提示/断连文案）+ `probeCandidates` 顺序实现；真机端到端待验 | ✅ 逻辑 / ⏳ 真机 |
| AC-8 | `/meta.hostId` 与已存 `serverHostId` 不符 → 拒该线路、不写入任何数据 | `HostProbeTest.hostMismatch` + `probeCandidates` 在 save() 之前返回失败 | ✅ 逻辑 / ⏳ 真机 |
| AC-9 | 换线路后重试用同一 `Idempotency-Key` 重放，不产生第二次派活 | 既有写路径策略：失败保留 `DispatchUi/ChatUi/WriteUi.idempotencyKey`，重连不改键（代码走查） | ✅ 逻辑 / ⏳ 真机 |
| AC-10 | 既有功能不回归：JVM 136/136、契约 24/24、适配层 35/35、后端 66/66；`assembleDebug` / `assembleRelease` 成功 | `docs/acceptance-v0.11.1.md` 构建日志 | ✅ |

## 6. 实现记录（2026-12-22，本轮）

> 逐文件改动（与代码一一对应）：
>
> | 文件 | 改动 |
> | --- | --- |
> | `app/src/main/java/dev/auralink/data/HostProbe.kt` | 新增：`LineProbe` / `ProbeVerdict` / `hostMismatch` / `classify` / `attemptsSummary` / `switchedNotice`（纯逻辑） |
> | `AuraLinkViewModel.kt` | 新增 `lines/activeHostId/lineEditor/lineNotice` 状态与 `probeCandidates()`；`Connection.Connected` 增线路字段、`Unreachable` 增 `attempts`；线路 CRUD/重试/换线动作；`save(savedHostId=…)` 按 id 更新避免多线路下新建主机 |
> | `HostStore.kt` | `save()` 增 `savedHostId`；`saveLine()` 保留探测历史；`line(id)` 查询 |
> | `HostApi.kt` | 新增 `HostUrl.origin()`（同源键，供 WebView 重建） |
> | `ConnectScreen.kt` | 线路列表（连接/重试/编辑/删除/添加）+ 编辑对话框 + 线路状态文案 |
> | `HomeScreen.kt` / `ShellSidebars.kt` | 换线提示条、「我的」线路表、断连逐条原因、侧栏当前线路标签 |
> | `WriteDialogs.kt` / `DispatchDialogs.kt` | 确认框显示目标主机 + 当前线路（FR-8） |
> | `MainActivity.kt` | 内置 WebView 以 `HostUrl.origin()` 为 key，同源变化即重建（FR-9） |
> | `tools/build-android-local.sh` | 共享存储同步的清理改为显式遍历（去掉 `find -exec rm -rf`，目标路径由变量拼出时更可控） |
> | `HostProbeTest.kt` / `HostUrlTest.kt` | 新增 7 + 1 条单测（JVM 128 → 136） |

## 7. 范围外 / 未验证（细则）

- **不做** SSH 端口转发（`KIND_SSH` 仅保留常量；需要 SSH 库＝新依赖，另立 ADR）。
- **不做** Noise / 自建中继 / 复用 `dsh-mobile-plugin` 的 relay（ADR-0007 失效条件）。
- **不做** 多线路并行、线路级定时体检（后台轮询被 ADR-0004/A19 禁止）。
- **未验证（需真机）**：`SQLiteOpenHelper.onUpgrade` 的真实执行路径（JVM 单测无 Robolectric）——需从 v0.11.0 升级到本版验证（AC-6）。
- **未验证（需真机）**：`LocalDb`/`HostStore` 的 SQL 行为与多线路端到端探测——纯逻辑单测覆盖不到 SQLite 与真实网络；不因此伪造结果。
- **未验证（需真机）**：窄/中/宽屏下 `/connect` 线路列表与「我的」线路表的实际排版（Compose 布局无法在 JVM 断言）。
