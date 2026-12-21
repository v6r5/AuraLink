# 决定表（DECISIONS）

> 状态：v0.3 · 2026-12-21。来源：`xhub-workbench-feasibility.md`（D0–D12）、`PREP.md`，以及 2026-12-21 用户对第一版的拍板。
> 规则：每条写「决定 / 依据 / 失效条件」。本表不允许「待定」；新决定只能追加或标「已撤销」。

## 继承自 xhub 可行性方案（D0–D12）

| 编号 | 决定 | 依据 | 失效条件 |
| --- | --- | --- | --- |
| D0 | 在研插件 UI 冻结为**设计原型**，新 App 不移植其前端实现 | 方案 C：界面由壳原生重做 | 用户重新拍板界面归属 |
| D1 | 宿主适配层由 DSH 插件 Host 半承载，不 fork DSH | 只做控制台，不做内核 | DSH 官方提供等价稳定 API |
| D2 | 一次性配对码换设备 token；读/写分作用域；远程强制 TLS | 位置无关 API 与鉴权 | 宿主侧鉴权方案变更（须同步契约） |
| D3 | 在宿主侧新建权威审批提供方 | 审批不能被客户端伪造 | 宿主内置等价审批服务 |
| D4a | 运行时以自研为主，tdsh 容器方案仅作加速备选 | 只装一个 App | 运行时方案整体更换（回 D4 重议） |
| D4b | 小 APK + 首启按引导下载，不整包内置 | 包体与安装门槛 | 下载链路不可用时保留离线包旁路 |
| D5a | 电脑/NAS 上直接运行原生 dsh 作远程宿主 | 手机主体 → 电脑/NAS 主体 | — |
| D5b | 跨平台最小宿主管理页 | 不做桌面工作台 | — |
| D6 | 前台服务尽力保活；无人值守交远程宿主 | Android 后台限制 | Android 平台策略重大变化 |
| D7 | ~~**不内嵌 WebView** 承载界面~~ → **已部分撤销**：2026-12-22 用户拍板 Q1-B，允许「宿主 Web / 独立 SPA」作为可选承载模式，原生仍为默认（ADR 0005、A24） | 壳做 UI、原生重做 | 已由 ADR 0005 取代（原生默认保留） |
| D8 | 通知宿主通道优先，APP 本地兜底 | 通知可切换 | — |
| D9a | readshgo 不纳入依赖 | 无可靠公开资料 | 出现稳定接口（重新评估） |
| D9b | dshbox 仅作公开参照，代码不进分发链路 | GPL-3.0 义务 | 许可评估通过且确有必要 |
| D10 | 第一版不做真实创作（小说只有骨架） | 宿主服务未成熟 | 宿主创作服务可用 |
| D11 | 文档版本按三层口径引用（原型 / 契约 / 本 App） | 避免版本混淆 | — |
| D12 | 全局与密钥只读；任务级模型与推理可写；密钥只留宿主 | 安全边界 | — |

## 本 App 的项目决定（2026-12-21）

| 编号 | 决定 | 依据 | 失效条件 |
| --- | --- | --- | --- |
| A1 | 应用名 **AuraLink**；applicationId `dev.auralink` | 便于与 DSH 家族对应 | 用户指定新包名（上架前可改） |
| A2 | Flutter/多端不采用；技术栈 **Kotlin + Jetpack Compose**（单 Activity） | D7 原生壳；PREP §D | 用户要求多端（需新 ADR） |
| A3 | `minSdk 26`，`compileSdk / targetSdk 35`，JDK 17，AGP 8.7.3，Kotlin 2.0.21，Gradle 8.9 | 覆盖 Android 8+ 与当前真机 Android 17 | 需要更高 API 或插件要求升级 |
| A4 | **APK 只在 GitHub Actions 云构建**（用户拍板） | 本容器无 JDK / Android SDK / Gradle | 用户提供可用的本地构建机 |
| A5 | 第一版只做 **「能装能连」空壳**（用户拍板） | 尽快真机验证最小闭环 | 用户要求扩大范围 |
| A6 | v0.1 连接方式为**手动填主机地址 + 设备 token**；配对码换 token 后置 | 契约 v1 未定义配对端点 | 契约新增配对端点（minor）后实现 |
| A7 | 明文 http 仅允许 `127.0.0.1` / `localhost`；其他主机必须 https | D2 远程强制 TLS | 宿主提供局域网明文方案且用户书面同意 |
| A8 | 设备 token 存本机私有 SharedPreferences（`MODE_PRIVATE`），不写日志；迁移到 Android Keystore 列入 v0.2 | 先跑通；隐私边界不变 | v0.2 完成 Keystore 迁移 |
| A9 | 仓库先 **private**，许可待定；分发只走 GitHub Releases | PREP §E；用户未指定许可 | 用户指定 LICENSE / 公开仓库 |
| A10 | 仓库名暂定 `aura-link`（由用户创建并告知 owner） | 与工作目录一致 | 用户指定其他名字 |
| A11 | v0.1 只读 `/meta`、`/health`，不做任何业务数据与写路径 | 最小竖切片；避免在能力未验证时做假功能 | v0.2 规格增补 |
| A12 | 连接信息（URL/token/hostId/hostName）持久化；启动自动重连；失败显示主机不可达并允许重试/换主机 | G4：断网首启不崩 | — |
| A13 | 宿主适配层首个实现只做 `/meta` + `/health`；其余能力在 `/meta` 标 `unavailable/UNSUPPORTED`，不应答假数据 | 让 v0.1 能连真实 DSH；诚实边界 | 逐个端点实现后按 minor 追加 |
| A14 | 适配层设备 token 放插件配置 `tokens` 或环境变量 `DSH_HOST_ADAPTER_TOKEN`；不做配对码 | 契约 v1 无配对端点（A6） | 契约新增配对/轮换端点 |
| A15 | 本地构建：JDK 17 + Gradle 8.9 + Android SDK 35 装在 `/root/toolchain`（不改系统）；用 qemu-user 跑 x86_64 aapt2（`-Pandroid.aapt2FromMavenOverride`），本地可产出 debug/release 包；**正式分发仍只由 GitHub Actions 构建** | ARM64 上 aapt2 无官方二进制，qemu 方案已验证可行 | 本机工具链失效或构建机可用 |
| A16 | 本地 Release 未配置签名 Secrets 时用 debug 证书签名，文件名/说明标注「debugsigned」，仅供内测；不当作正式发布包 | G9 需要用户确认签名密钥归属 | 配置 `RELEASE_*` Secrets |
| A17 | 适配层 v0.2：`/tasks`、`/tasks/{id}` 由 DSH `sessionQuery` 的会话映射（Task = Session，status = live/persisted）；`/inbox`、subtasks、outputs 仍未实现并如实标 UNSUPPORTED | 契约未定义 TaskSummary 语义；先给 App 真实只读数据 | 宿主侧有更贴切的任务/审批数据源后重新映射（走 minor） |
| A18 | 适配层 v0.3 写路径：`POST /dispatch` = `sessionController.create()` + `prompt(mode='queue')`；`POST /tasks/{id}/actions` 只实现 `stop`（= `cancel()`），`pause`/`resume` 如实 503 UNSUPPORTED；幂等回执进程内 24h，指纹为规范化 JSON 的 sha256 | 用宿主既有服务实现，不 fork 内核；能力缺失必须如实降级，不伪造成功 | DSH 提供暂停/恢复或持久幂等表 |
| A19 | 事件通道按契约走**游标 `GET /events`**，v0.3 不引入 WebSocket；准实时用「页面可见时拉一次增量 + 刷新入口」，不做后台周期轮询，`gap=true` 全量重取 | 契约 v1 无长连接定义，且其降级条款明确禁止周期轮询；见 ADR 0004 | 契约 minor 提供长连接通道（须新 ADR） |
| A20 | 一体式沙箱（DSHBox 口径：自带 Debian+Node+DSH、Gecko/WebView 内核、开机自启）**不在本仓库范围**；本仓库只做原生控制台，两者共用 `/host-adapter/v1`；沙箱能力不并入本 App（WebView 承载由 A24 单独授权，不等于支持沙箱） | 仓库边界与 GPL/体积原因（D9b/D4b）；用户可分开装两个 App | 用户重新拍板把沙箱并入本 App（须新 ADR + 许可评估） |
| A21 | 缺口统一登记在 `docs/GAP-BACKLOG.md`（编号 G-01…G-49，分类 C/D/B/A，含跨册 P0 与路线图）；新增缺口只追加编号，不改旧号 | 避免"想到哪做到哪"；分册可并行维护 | 需求规模变化到需要拆多份 backlog |
| A22 | 本地持久化改用 **SQLite（`SQLiteOpenHelper`）**：`hosts`（多主机/分组/网络标签）、`audit`（本地留痕）、`outbox`（断网写队列）；**不引入 Room**；旧版 SharedPreferences 连接信息首次启动自动迁移 | 多主机与审计需要查询/事务；离线构建新增注解处理器风险高（已用 Kotlin+org.json 回避同类风险） | 本地数据规模或查询复杂度显著上升 |
| A23 | v0.4 主机切换复用现有连接流程（`switchHost` → 载入地址/token → 重新 `/meta`+`/health`），切换前不丢弃页面状态而是重拉；主机列表做「当前」标记 | 一致性优先：不做多连接并行，避免会话/状态串台 | 需要同时盯两台宿主（须新 ADR） |
| A24 | v0.5 起提供三种前端承载模式：原生（默认）/ 宿主原生 Web / 独立 SPA；WebView 不注入 token、不注册 JS 接口、地址复用 HostUrl 规则；业务事实源与写路径仍在原生 | 用户拍板 Q1-B；ADR 0005 | 用户要求改回纯原生，或引入自建内核 |

## 开放项（不阻塞 v0.1）

| 编号 | 事项 | 当前倾向 | 归属 |
| --- | --- | --- | --- |
| O1 | 签名密钥归属与生成 | 用户生成或 CI 生成后离线备份两份；Secrets 注入 | 用户（G9） |
| O2 | LICENSE | 先 private 不声明；公开前定 MIT 或专有 | 用户 |
| O3 | 设备 token 的 Keystore 加密存储 | v0.2 迁移（A8） | 本 App |
| O4 | 桌宠视觉与素材 | 先用占位原创素材；2D 精灵图 | 用户 |
| O5 | 自带运行时（D4）的落地时间 | v1 之后（先远程/本机已有宿主） | 后续版本 |
| O6 | 多 host 管理与切换 UI | v0.4：连接列表 + 一键切换 + 每 host 独立 token | 本 App |
| O7 | 扫码配对（一次性/限时二维码 → 设备 token） | 契约 minor 增补 `POST /pairing/code`、`POST /pairing/redeem` 后再实现；当前手动填 | 契约 + 电脑端适配器 |
| O8 | 事件准实时的体验口径 | 先「打开页面拉一次 + 下拉刷新 + gap 全量重取」，不承诺推送 | 本 App（随 A19） |
