# 缺口总表（GAP-BACKLOG）

> 2026-12-21 · 由「现有短板」清单整理成可执行 backlog。分册见 [`docs/gaps/`](gaps/)，本文只做**统一编号、分类、优先级与归属**。
> 原则：不编造能力；契约没有的写「需契约 minor」；Android 做不到的如实标「不可解」，不画饼。

## 1. 分类定义

| 分类 | 含义 | 处理方式 |
| --- | --- | --- |
| **C｜本仓库可做** | 只动 App（Kotlin/Compose）或适配层插件（Node）就能交付 | 直接进里程碑 |
| **D｜需契约 minor** | 要先给 `/host-adapter/v1` 增补端点/字段，App 才能诚实实现 | 先提契约 minor，再排期 |
| **B｜属一体式沙箱** | 沙箱三层环境、Gecko/内核、开机自启等（DSHBox 口径，A20） | 本仓库不做，只留接口边界 |
| **A｜安卓底层不可解** | 受系统/厂商/PRoot 限制，任何 App 都做不到稳定承诺 | 如实告知，给降级方案 |

## 2. 编号与分册

| ID 区间 | 主题 | 分册 | 条数 |
| --- | --- | --- | --- |
| G-01 … G-08 | 备份恢复与升级管理 | [gaps/01-backup-and-upgrade.md](gaps/01-backup-and-upgrade.md) | 8 |
| G-09 … G-19 | 运行监控、探活与守护、日志、共享目录、插件隔离 | [gaps/02-runtime-ops.md](gaps/02-runtime-ops.md) | 11 + G-09b |
| G-20 … G-33 | 多实例远程、通知分源、密钥与审计、网络与隧道、角色 | [gaps/03-remote-and-security.md](gaps/03-remote-and-security.md) | 14 |
| G-34 … G-49 | 任务迁移/排队/快照、审批策略、自动化、终端与分屏 | [gaps/04-tasks-automation-ux.md](gaps/04-tasks-automation-ux.md) | 16 |

## 3. 跨册 P0（先做这些）

> 判定口径：**不做就会丢数据 / 升完炸环境 / 挂机整晚白跑 / 连不上**。以分册表格为准，这里是汇总视图。

| ID | 缺口 | 为什么是 P0 | 归属 |
| --- | --- | --- | --- |
| G-03 | 备份完整性校验 + 恢复预览 | 坏包要到恢复才发现 = 备份形同虚设 | C（清单/校验）+ D（触发恢复要 minor） |
| G-05 | 更新前预检（空间/网络/运行中任务） | 中途中断会损坏环境，代价最高 | C + B（层管理在沙箱侧） |
| G-13 | 共享目录 ACL（只读挂载 + 路径黑名单） | Agent 误删手机文件 = 不可逆数据丢失 | C（App 侧开关）+ B（挂载在沙箱侧） |
| G-10 | 端口 3080 探活 + 离线告警（**只管探与告警**） | 挂机刚需：崩了没人知道 | C（探活/告警）。「自动拉起」是 G-12，属沙箱侧 B——两者不要重复做 |
| G-20 | 多主机分组与切换 | 本仓库当前只存一个 host，双环境根本没法用 | C（v0.4 核心） |
| G-21 | 连接健康探测与离线标记 | 连不上时用户只能盲猜，没有离线态 | C（前台探活，指数退避） |
| G-23 | 当前实例醒目标识 | 本地/远程混用会对着错误的宿主发指令 | C（徽标 + 配色） |
| G-24 | 设备 token 进 Android Keystore + 备份脱敏 | 明文 token/密钥随备份外泄 | C（A8/O3） |
| G-40 | 审批超时（超时提醒 / 自动拒绝策略） | 审批挂住 = 任务永久卡死 | C（提醒）+ D（超时策略在宿主） |
| G-42 | 离线写队列（断网不丢审批决定） | 断网时决定静默丢失，用户以为已处理 | C（本地持久队列 + 幂等重放）+ 未获回执一律显示「未确认」 |

## 4. 路线图（按里程碑切）

### v0.4（能把双环境用起来）
- G-20 多主机列表/分组/切换（P0）
- G-21 连接健康探测与离线标记（前台轻量探活，指数退避，不做后台轮询——A19 口径）——**已实现**：`HealthProbe`（基础 60s、封顶 5min、连续 3 次判离线）+ VM `startHealthLoop()`（成功清计数/`becameOnline`，失败 `becameOffline` 审计 `health_offline`）+ 简报横幅「主机离线：连续 N 次探活失败」(`HomeScreen.kt:518`)。
- G-22 通知按主机分渠道（可单独静音）
- G-23 当前实例醒目标识（本地/远程不混）——**已实现**：`instanceBadge()/isLoopbackHost()`（`HealthProbe.kt` 末尾），用于顶栏 hostLabel (`HomeScreen.kt:279`)、详情「实例」行 (`:1856`)、状态文案 (`:3140`)。
- G-24 token 迁 Keystore；备份导出脱敏
- G-46 ~~页面可见时拉 `/events` 增量 + `gap` 全量重取~~ **已实现（v0.7）**：适配层快照差分 + `ev:<seq>` 游标，App 侧 `EventFeed` 合并/去重/断档重取；剩余：SSE/WebSocket 推送不做（ADR 0004）

### v0.5（运维可观测）
- G-09 只读监控面板（复用 `GET /maintenance` 的 health/services，先不新增端点）——**已实现**：`HostApi.fetchMaintenance`（`parseMaintenance`）+ VM `maintenanceView` + MineTab「服务状态（只读）」卡 `MaintenanceRows`，另含 `GET /maintenance/backups` 备份列表；未新增端点。
- G-11 日志轮转 + 关键词告警 + 单任务日志导出
- G-25 本地审计事件（连接/写操作）——**已实现**：`Route.Audit` + `AuditScreen`/`AuditList`（含筛选、空态，`HomeScreen.kt:717/2677`），事件经 `store.audit(...)` 落本地（如 `health_offline`/`health_recovered`）；G-31 跨实例汇总面板——需宿主 `GET /audit`，未做
- G-12 沙箱自动拉起（沙箱侧守护，B；与 G-10 探活分工）
- G-03 备份清单校验 + 恢复预览
- G-41 免打扰时段——**已实现（设置侧）**：通知设置 `DndWindow`（`HostApi.kt:382/749/1743`）+ 「免打扰」开关（`HomeScreen.kt:2076-2078`）；通知聚合未做
- G-48 电量/温度联动抑制重任务

### v0.6（安全与治理）
- G-24 密钥保管库（token/API Key 进 Keystore，导出默认脱敏）
- G-33 设备授权过期与临时授权（D：契约 minor）
- G-32 角色/作用域（D：契约 minor，token scope read/write/admin）
- G-26 沙箱网络隔离开关（B：沙箱侧）+ App 侧可见状态
- G-49 更新前后配置差异对比（B）

### v1.x / 不做
- G-34 任务跨宿主迁移（D：宿主语义，App 只能做「导出 + 重建派活」的降级路径）
- G-35/G-36 资源阈值与优先级队列（C 侧客户端闸门 + D 侧宿主限流）
- G-37 任务执行快照（D）
- G-43 可视化自动化规则引擎（D/B 混合）
- G-44 对外 API（D：契约 minor，且需安全设计）
- G-45 定时任务调度（需要宿主侧调度器，D）

## 5. 需要契约 minor 的最小清单

| 端点/字段 | 用途 | 关联缺口 |
| --- | --- | --- |
| `POST /pairing/code`、`POST /pairing/redeem` | 扫码配对换设备 token（A6/A14/O7） | G-20 |
| `POST /maintenance/backups`（触发/恢复） | 现在只有只读 `GET /maintenance/backups` | G-01/G-03 |
| `POST /maintenance/preflight` | 更新前预检（空间/网络/运行中任务） | G-05 |
| `POST /tasks/{id}/transfer`（或 `/dispatch` 增 `fromHost`） | 跨宿主任务迁移 | G-34 |
| `POST /tasks/{id}/snapshot`、`POST /tasks/{id}/resume` | 任务现场快照与续跑 | G-37 |
| `/maintenance` 增 `limits`（CPU/内存/温度阈值） | 宿主侧限流策略 | G-35/G-36 |
| 设备授权：`expiresAt`、`scope`、`lastActiveAt` | 过期/临时授权/审计 | G-32/G-33 |
| `GET /audit`（宿主侧审计查询） | 跨实例审计 | G-25/G-31 |
| `POST /tasks/{taskId}/messages` | 原生对话面板追加消息（已由适配层先行实现，待契约 v1.1 收编） | G-40 相关/UI-SCHEME §3.1 |

## 6. 不可解（如实告知，不承诺）

| 项 | 原因 | 降级方案 |
| --- | --- | --- |
| 熄屏长时间高负载稳定计算 | Android 厂商电池策略与 Doze | 交远程宿主；本地只跑短任务 |
| 绕过厂商后台管控 | 系统层限制 | 引导用户手动放行 + 月度保活重置 |
| PRoot 容器资源上限 | 系统对容器进程有隐性限制 | 阈值触发排队/拒绝重任务（G-35） |
| 插件级进程隔离 | DSH 插件同进程（Node 单上下文） | 安全模式排查 + 兼容性标记（G-38） |
| 无缝跨宿主任务迁移 | 会话日志属于单宿主 | 「导出 + 新宿主重建派活」并明示非无缝 |

## 7. 文档集索引

| 文档 | 定位 |
| --- | --- |
| [DEPLOYMENT-GUIDE.md](DEPLOYMENT-GUIDE.md) | **怎么用**：安装、权限、配对、保活、安全、运维 |
| [UPGRADE-GUIDE.md](UPGRADE-GUIDE.md) | **怎么升级**：三条升级线、备份、回滚 |
| [MAINTENANCE-CHECKLIST.md](MAINTENANCE-CHECKLIST.md) | **每月照做**：备份→更新→验证→清理→保活→回滚 |
| 本文（GAP-BACKLOG） | **缺什么、先做哪个、谁来做** |
| [gaps/](gaps/) | 四份分册：每条缺口的现状、方案、分类、里程碑 |
