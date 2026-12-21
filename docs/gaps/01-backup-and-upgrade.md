# 01 · 备份、恢复与升级管理缺口

> 2026-12-21 · v0.3 · 分册 1/4，编号与总表 [GAP-BACKLOG.md](../GAP-BACKLOG.md) 一致。
> 事实依据：`contract-v1/host-adapter-contract.v1.json`（47 端点，pathPrefix `/host-adapter/v1`）、
> 适配层 `adapters/auralink-host-adapter` 当前实现、App v0.3.0 的 `HostStore` / 能力表。

## 适用范围

本册只讨论「AuraLink」（本仓库，Kotlin + Compose 原生控制台，当前 v0.3.0）
在**备份、恢复、升级**三条链上的缺口。四条边界先划清：

- **本仓库（只远程控制台）**：能发指令、读清单、做客户端校验；宿主文件系统与进程不在手机里，
  App 不代跑打包、不代跑 npm、不直接改 `.dsh`。
- **属一体式沙箱（DSHBox 口径，A20、D7/D9b）**：Debian / Node / DSH 三层环境、沙箱启动与更新
  生命周期、层替换与 `previous`、离线层包、整套实例迁移——本仓库不做，只留只读展示位。
- **需契约 minor**：任何触发、恢复、预检都先在 `/host-adapter/v1` 做加法。契约的版本锁允许
  minor/patch 加法（App 忽略不认识的字段与能力），但**没有的端点不能假装有**，也不能用空列表
  或假成功冒充（baselineDegradation）。
- **安卓底层不可解**：Doze、厂商后台管控、精确定时。本册没有条目落 A 类，但「App 自己定时
  备份」若硬做就会落 A，所以定时一律交宿主或沙箱。

## 分类、优先级与里程碑口径

| 标记 | 含义 | 本册判定口径 |
| --- | --- | --- |
| `C` 本仓库可做 | 只动 App（Kotlin）或适配层插件（Node） | 端点已存在，直接排期 |
| `D` 需契约 minor | 主路径卡在缺失的端点或字段 | 先提契约 minor，再实现 |
| `B` 属一体式沙箱 | 要碰三层环境、层管理器、沙箱文件系统 | 本仓库不做，只留接口与展示 |
| `A` 安卓底层不可解 | 受系统 / 厂商 / 权限限制 | 如实告知，给降级方案 |

> 跨类的条目按**阻塞主路径**的那一类归口，次要类写进「怎么落地」，不塞进分类列。
> 优先级：`P0` = 不修会丢数据或无法恢复；`P1` = 拖慢或放大风险；`P2` = 体验优化。
> 本册共 8 条，`P0` 2 条（G-03、G-05），与总表「跨册 P0」一致。

## 缺口主表

| ID | 缺口 | 现状（契约与仓库事实） | 方案要点 | 分类 | 优先级 | 里程碑 |
| --- | --- | --- | --- | --- | --- | --- |
| G-01 | 缺少增量备份：只有一次性全量打包，体积大耗时长；不能只备份变更的 `.dsh` 配置/会话，不能排除缓存与日志 | 两份指南只写手动「实例完整备份 / 工作区导出」；契约 `GET /maintenance/backups` 明确「只读列表，不提供触发/恢复」，`maintenance` 能力 `writable:false`；适配层 v0.3 未实现该端点，调用返回 503 `CAPABILITY_UNAVAILABLE`（reason=UNSUPPORTED） | 宿主侧对 `.dsh/sessions`、`.dsh/profiles` 做 mtime+size 清单比对 + 硬链接去重，排除 cache/logs/tmp；增补 `POST /maintenance/backups`（mode=incremental/full、include/exclude） | D | P1 | v0.6 |
| G-02 | 没有自动定时备份（每周/每月）；沙箱启动前不自动备份；更新前不自动快照 | 契约无调度或自动触发字段，只有只读 `GET /maintenance/backups`；D6 明确 App 只做前台尽力保活、无人值守交远程宿主 | 沙箱启动前 / 切层前钩子归 DSHBox 生命周期；远程宿主用宿主自己的 cron；App 只做「上次成功备份时间 + 超期横幅」 | B | P1 | 不在本仓库范围 |
| G-03 | 备份校验与恢复预览缺失：备份完不校验完整性；恢复前看不到包内配置/会话清单；坏包要到恢复才发现 | `GET /maintenance/backups` 只回 `items:[BackupInfo]`，`BackupInfo` 字段在契约中未定义（无 sha256/manifest）；`/files/content` 文本上限 100KB 或 2000 行、`/files/raw` ≤256KB，GB 级整包拉不到手机；恢复端点不存在 | 备份收尾由宿主写 manifest（条目 size+sha256+版本）；App 读清单并比对 `/files/list`；恢复前展示会话/profile 差异，确认后才允许恢复 | C | P0 | v0.5 |
| G-04 | 跨设备迁移不方便：换手机缺一键迁移整套沙箱 + 全部配对主机 | `HostStore` 只存一个 host 的 url/token/hostId/hostName 到私有 SharedPreferences，且 `allowBackup=false`；多 host 是 v0.4（O6）；契约无实例导出/导入端点 | 整套沙箱走 DSHBox 实例导出/导入；本仓库先做主机清单导出/导入，token 默认不带（重配对），坚持带则口令加密 | B | P1 | 不在本仓库范围 |
| G-05 | 缺少更新预检：更新 Debian/Node/DSH 前不检测剩余空间、网络、插件兼容性、是否有任务在跑 | `GET /maintenance` 只回 `health/services/maintenance` 三块，无磁盘/镜像字段定义；`GET /tasks` 可判 live；无预检端点；适配层未实现维护能力 | 空间/网络/运行中任务三项硬门禁（空间 ≥3GB 且 ≥2×解包体积）；blockers 不清就禁用更新按钮；增补 `POST /maintenance/preflight` | D | P0 | v0.5 |
| G-06 | 缺少插件依赖树检查：批量更新不检测版本冲突/依赖不匹配，更新完才报错 | 契约无插件清单或依赖端点；插件更新属 DSH 插件市场（宿主侧），App 只能投任务、看日志 | 宿主侧返回 version / peerDependencies / engines.dsh；App 求 semver 交集出「可更新 N / 阻塞 M」计划，安装仍由市场执行 | D | P1 | v1.x |
| G-07 | 变更日志与回滚快照粒度粗：只保留一份 `previous`，多轮更新后旧版本被覆盖，无法选更早历史版本 | UPGRADE-GUIDE §2.2 与维护清单都写「自动保留旧版为 `previous`」，即一份；契约无层版本历史端点 | 层管理器保留 N 份并带版本+时间戳，层历史经维护接口只读暴露；App 只显示回滚时间线，不改层目录 | B | P1 | 不在本仓库范围 |
| G-08 | 缺少离线更新包统一管理：离线层包散落目录，没有列表/版本标注/过期清理提醒 | 部署与升级指南只写「导入离线环境包」；`/files/list` 只读且需 files 能力；契约无包仓库概念 | 沙箱层管理器建离线包仓库（类型/版本/架构/sha256/导入时间/过期）；App 用 `/files/list` 只读展示 | B | P2 | 不在本仓库范围 |

## 怎么落地

### G-01 增量备份（D · P1 · v0.6）

引擎必须跑在宿主侧：扫描 `.dsh/sessions` 与 `.dsh/profiles` 里的配置、模型选择、自定义指令，
逐文件记 mtime+size 成快照清单，与上一份清单比对得出变更集；未变文件用硬链接挂进新备份目录
（同一文件系统内），体积按「变更量」而不是「总量」增长。
缓存、日志、tmp 与可重建的 `node_modules` 默认排除，排除规则随清单一起存档，
恢复时才能解释「为什么少了某个文件」。
触发只能走契约 minor：`POST /maintenance/backups` 带 mode 与 include/exclude，长任务按既有
`GET /operations/{operationId}` 轮询；现有 `maintenance` 只读，还需拆出可写子能力
（参照 `vibecoding` 的 subcapabilities），不要把整个 maintenance 变成 writable。

### G-02 自动定时备份（B · P1 · 不在本仓库范围）

定时这件事分两半：沙箱的「启动前快照」与「切层前快照」必须由 DSHBox 的层管理器在生命周期
钩子里做，因为只有它知道什么时候要动三层环境；远程电脑宿主则用宿主自己的 cron 或计划任务，
备份目录继续通过 `GET /maintenance/backups` 只读回给 App。
手机侧只保留提醒：本地记录上一次成功备份时间，超过设定周期在首页醒目提示，并说明
「本机不代跑定时」——这符合 D6「无人值守交远程宿主」，也避免硬做 WorkManager 后落到 A 类。

### G-03 备份校验与恢复预览（C · P0 · v0.5）

校验分两层：备份收尾时由宿主写 manifest 与整包哈希，App 只读 manifest（`/files/content` 的
文本额度足够）并逐项比对 `GET /files/list` 的 size/mtime，任何不一致就把该包标成
「损坏，禁止恢复」。
恢复预览直接解析 manifest 里的会话、profile、模型选择条目与相对上一份的差异计数，
用户看到「会覆盖哪 3 个会话、新增哪 2 个 profile」再点确认——这一步只读，C 类就能做完。
真正执行恢复仍要 D 类端点（见 G-01）；整包 sha256 必须宿主算，因为 `/files/raw` 上限 256KB，
手机拉不动 GB 级包。

### G-04 跨设备迁移（B · P1 · 不在本仓库范围）

先把可迁移的部分做掉：v0.4 多 host 落地后（O6），把主机清单导出为 JSON（hostId、hostName、
url），token 默认不写进文件，换机后重新配对；用户坚持连 token 一起迁时，用口令加密容器并
二次确认，避免明文 token 随文件外泄。
整套沙箱（Debian/Node/DSH 三层 + `.dsh` + 工作区）的一键搬家属 DSHBox 的实例导出/导入，
需要目标机路径、端口、权限一致，本仓库没有沙箱文件系统，最多在迁移完成后帮用户重填地址。

### G-05 更新预检（D · P0 · v0.5）

预检做成一次宿主侧计算：空间按「可用空间 ≥ 2×解包后体积且不低于 3GB」（UPGRADE-GUIDE §0.5
的建议值），网络检查镜像源 DNS/TLS 与预估下载体积，运行中任务读 `GET /tasks` 的 live 数并
要求为 0，任一不满足就返回 blocker 而不是警告。
App 在「开始更新」前调用预检，有 blocker 时按钮禁用，并给出去哪清空间、先停哪个任务；
不允许「忽略风险」一把梭。插件兼容不在这一轮做（见 G-06），避免预检变半成品；
需契约 minor 增补 `POST /maintenance/preflight`（只读预检按 `dag/validate` 先例免幂等键）——
理由：预检要读宿主磁盘、网络与任务状态，App 侧自己探测既不准也越权。

### G-06 插件依赖树检查（D · P1 · v1.x）

清单端点是前提：需契约 minor 增补 `GET /maintenance/plugins`，由宿主返回插件名、当前版本、
可升级版本、peerDependencies 与 engines.dsh，App 用 semver 区间求交算出冲突集，
展示「可安全更新 6 个 / 被 2 个依赖阻塞」。
真正的 npm 安装仍由 DSH 插件市场执行，App 最多提交「更新哪些」的选择并回读结果；
不要做「App 里批量 npm install」，那会绕过宿主插件管理器的校验。
可再补只读的 `POST /maintenance/plugins/update-plan`，让电脑与手机看到同一份计划，
避免两边结论不一致。

### G-07 回滚快照粒度（B · P1 · 不在本仓库范围）

现状是层管理器只留一份 `previous`，第二轮更新就把第一版覆盖；要支持选更早版本，得让 DSHBox
的层管理器改成「保留 N 份 + 目录名带版本与时间戳」，并在维护接口里返回层历史（来源、sha256、
启用时间、回滚点）。
App 侧只做只读时间线：显示当前层、上一版、更早 N 版的可用性，回滚按钮仍走沙箱设置页，
避免 App 直接改层目录。
远程宿主插件的历史版本由宿主侧记录，同样不是本仓库能写入的。

### G-08 离线更新包管理（B · P2 · 不在本仓库范围）

离线包本质上是一组带版本的层文件，需要仓库化：层管理器记录包类型（Debian/Node/DSH）、版本、
架构、SHA256、导入时间与最低 App 版本，过期或架构不符的标灰并可清理，清理前提示
「该包是当前 `previous` 的来源」。
App 若只读展示，就用 `GET /files/list` + 约定的 manifest 文件名列条目，不自己解析层包；
删除、导入、校验仍属沙箱侧。这也是 B 类：包在手机沙箱文件系统里，App 没有也不该有写权限。

## 与现有文档的关系

本册只回答「缺什么、归谁、先做哪个」：**怎么升级、怎么回滚**的操作步骤仍以
[UPGRADE-GUIDE.md](../UPGRADE-GUIDE.md) 为准（备份 → 停进程 → 分层更新 → 验证），
**每月照做的顺序与验收**以 [MAINTENANCE-CHECKLIST.md](../MAINTENANCE-CHECKLIST.md) 为准。
两份文档目前把备份校验写成人工确认项（「确认备份文件时间与大小正常」），本册的
G-01 / G-03 / G-05 正是要把这些人工项变成契约化、可校验的机器步骤；补齐之前，
两份文档的操作顺序不变。
