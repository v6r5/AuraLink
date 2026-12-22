# 架构与需求（AuraLink）

> 版本：0.8.0 · 2026-12-22（随各版本增量更新）
> 一句话：**原生 Android 控制台**，只做 UI 投影；业务事实源在 DSH 宿主，经 `/host-adapter/v1` 契约通信。

## 1. 需求

### 1.1 产品定位

面向「在自己电脑 / NAS / 手机上跑 DSH（DeepSeek-Harness）」的个人开发者：手机是**遥控器与仪表盘**，不是执行体。

三个必须同时成立的能力：

1. **AI 编程助手控制台**：派活、看任务、审批、读产出。
2. **本地容器运维工具**：连本机 proot 里的 DSH（`127.0.0.1:3080`），看能力与健康、断线重连。
3. **可完全自定义前端**：宿主自带 Web UI 可自定（见 [CUSTOM-FRONTEND.md](CUSTOM-FRONTEND.md)）；本 App 保持原生、可继续扩展页面。

### 1.2 功能范围（已交付 v0.8）

| 能力 | 状态 |
| --- | --- |
| 连接（手动地址 + 设备 token，本机回环/远程 TLS） | ✅ |
| `/meta` 能力探测 + 降级横幅 + 原因码 | ✅ |
| 收件箱 / 任务列表 / 任务详情（只读投影） | ✅ |
| 派活（表单 + 二次确认 + 幂等键） | ✅ |
| 任务动作（停止；暂停/恢复如实降级） | ✅ |
| 审批同意/拒绝（缺提供方 503 `NO_PROVIDER`，不伪造） | ✅ v0.7 接线 |
| 审批队列（收件箱顶部列表 / 点选决定 / 冲突重取 / 离线入队） | ✅ v0.8 |
| 事件（游标 `GET /events` + 最近活动 + `gap` 全量重取） | ✅ v0.7 |
| 多主机分组 + 本地审计 + 待发队列 | ✅ v0.4 |
| 前端双模式（原生 / 宿主 Web）+ 前台健康探测 | ✅ v0.5 |
| 对话面板 + 断网入队 | ✅ v0.6 |

### 1.3 非功能需求

| 项 | 要求 | 落地 |
| --- | --- | --- |
| 离线可用 | 无网不崩，能重试 | 连接失败 → 明确错误 + 重试/换主机 |
| 降级诚实 | 能力缺失不伪造数据 | 能力门禁；只显示原因码 |
| 写安全 | 幂等 + 乐观锁 + 二次确认 | `Idempotency-Key`、`expectedVersion`、确认弹窗 |
| 隐私 | token 不进日志；不外泄 | SharedPreferences 私有 → 迁 Keystore（G-24） |
| 体积 | 小包 | 无 WebView、无图片库、单 Activity |
| 可测试 | 核心逻辑纯 JVM 单测 | MockWebServer + JUnit4 |

## 2. 系统架构

```
┌──────────── App（Kotlin + Compose，单 Activity） ────────────┐
│ ui/           三 Tab：收件箱 / 任务 / 我的 + 详情 + 对话框      │
│ ui/AuraLinkViewModel   状态编排、能力门禁、写流程、幂等键     │
│ data/HostApi            OkHttp + org.json，契约客户端          │
│ data/HostStore          连接配置（→ SQLite 多主机，v0.4）       │
│ data/LocalDb            SQLite：hosts / audit / outbox         │
└───────────────────────────┬──────────────────────────────────┘
                            │ HTTPS（远程）或 http://127.0.0.1（本机）
                            │ Bearer + X-Contract-Version
┌───────────────────────────▼──────────────────────────────────┐
│ 宿主：DSH + adapters/auralink-host-adapter（Node 插件）             │
│  /meta /health  能力表与依赖                                  │
│  /tasks /tasks/{id}       sessionQuery 会话 → 任务投影         │
│  POST /dispatch           sessionController.create + prompt    │
│  POST /tasks/{id}/actions cancel（仅 stop）                    │
│  其余端点：503 CAPABILITY_UNAVAILABLE + 原因码                 │
└──────────────────────────────────────────────────────────────┘
```

v0.7 增补：App 侧新增 `data/EventFeed`（游标 / 去重 / 上限 100 / `gap`），宿主侧新增 `GET /events`（会话快照差分）与 `GET|POST /approvals*`（`approvalProvider`，未注入 503 `NO_PROVIDER`）。

**数据流（写）**：UI 确认 → ViewModel 生成/复用幂等键 → `HostApi.dispatch` → 适配层校验键与字段 → 建会话 + 投提示词 → 201 `{taskId}` → App 刷新任务列表（不做乐观更新）。

**失败流**：409 `VERSION_CONFLICT` → 清本地版本、提示刷新；503 `CAPABILITY_UNAVAILABLE` → 按钮置灰 + 原因码；网络错 → 可重试（同幂等键）。

## 3. 技术选型及理由

| 选择 | 理由 | 被否方案 |
| --- | --- | --- |
| **Kotlin + Jetpack Compose（单 Activity）** | D7 不内嵌 WebView，界面必须原生重做；Compose 组合优于多 Fragment 状态 | Flutter（多端但引入第二套运行时）、WebView 壳（认证/白屏/内核体积） |
| **OkHttp + org.json（无 kotlinx-serialization）** | 契约字段多变、容错解析优先；少一个 KSP/插件依赖，离线构建更稳 | Retrofit（多一层注解处理）、kotlinx-serialization（需插件与严格模型） |
| **SharedPreferences → SQLite（`SQLiteOpenHelper`）** | 多主机/审计/发件箱需要查询与事务；**不引入 Room**（避免新增注解处理器与联网依赖，本机离线构建已验证） | Room（构建依赖不可靠）、DataStore（不适合事务查询） |
| **前台轮询探活，不做长连接** | Android 省电策略下长连接存活率低；契约只定义游标 `GET /events`（ADR 0004） | WebSocket（契约无定义）、后台周期轮询（耗电且契约禁止） |
| **JUnit4 + MockWebServer** | 纯 JVM 跑，不需要真机；契约断言可复现 | Robolectric（重、慢、离线依赖大） |
| **GitHub Actions 构建 + 本地工具链兜底** | 正式分发走 CI；本机 arm64 用 qemu 跑 x86_64 aapt2 已验证 | 纯本地（不可复现）、纯 CI（离线时无法验证） |

## 4. 项目文件结构

```
AuraLink/
├── app/                                  Android 应用
│   ├── build.gradle.kts                  版本号/签名/依赖
│   └── src/
│       ├── main/java/dev/auralink/
│       │   ├── MainActivity.kt           单 Activity 入口
│       │   ├── data/                     契约客户端与本地存储
│       │   │   ├── HostApi.kt            47 端点的客户端子集 + 容错解析
│       │   │   ├── HostStore.kt          连接配置（→ 多主机）
│       │   │   ├── LocalDb.kt            SQLite：hosts/audit/outbox
│       │   │   ├── EventFeed.kt          事件游标/去重/上限/gap（v0.7）
│       │   │   ├── HealthProbe.kt        前台探活（指数退避，v0.5）
│       │   │   ├── UiPrefs.kt            前端模式偏好（原生 / Web，v0.5）
│       │   │   └── CapabilityLabels.kt   能力名与原因码中文映射
│       │   └── ui/
│       │       ├── HomeScreen.kt         三 Tab + 列表 + 详情 + 徽标
│       │       ├── ConnectScreen.kt      连接页
│       │       ├── AuraLinkViewModel.kt 状态编排与写流程
│       │       ├── DispatchDialogs.kt    派活表单/确认
│       │       ├── WriteDialogs.kt       动作/审批确认
│       │       ├── WebScreen.kt          宿主 Web 承载（v0.5，不注册 JS 桥）
│       │       ├── Theme.kt / tokens/   设计令牌
│       └── test/java/dev/auralink/data/    JVM 单测
├── adapters/auralink-host-adapter/           宿主侧 Node 插件（契约实现）
│   ├── index.js                          webServer 注册 + 服务注入
│   ├── lib/handler.js                   端点实现 + 幂等 + 能力表
│   ├── test/adapter.test.mjs            30 条适配层测试
│   └── contract/host-adapter-contract.v1.json   冻结契约（副本）
├── contract-v1/                         契约本体 + 22 条契约测试 + 假宿主
├── docs/                                宪法/决定/SPEC/ADR/运维/缺口文档
├── tools/                               构建、自检、无 git 推送脚本
├── templates/sdd/                       SPEC/plan/tasks/acceptance 模板
└── .github/workflows/                   CI（契约+单测+APK）与 Release
```

## 5. 关键约束（不可违背）

- **D7**：默认原生壳，不内嵌 WebView 承载界面；v0.5 起按 ADR 0005 / A24 提供可选「DSH 原生 Web」模式（不注册 JS 桥、不注入 token），D7 已部分撤销。
- **A19/ADR 0004**：事件走游标 `GET /events`，不做 WebSocket、不做后台周期轮询。
- **A20**：沙箱部署/内核/开机自启属一体式方案，不在本仓库。
- **constitution §三**：下游唯一事实源；能力缺失必须降级而不是伪造。

详见 [DECISIONS.md](DECISIONS.md)（D0–D12 + A1–A21）与 [docs/adr/](adr/)。

## 6. 质量与验证

| 层 | 手段 | 当前证据 |
| --- | --- | --- |
| 契约 | `node --test contract-v1/tests/contract.test.mjs` | 22/22 |
| 适配层 | `node --test adapters/auralink-host-adapter/test/*.test.mjs` | 30/30 |
| App | `:app:testDebugUnitTest`（JVM + MockWebServer） | 37/37 |
| 构建 | `tools/build-android-local.sh :app:assembleDebug` | BUILD SUCCESSFUL |
| 真机 | 安装 APK → 连宿主 → 派活/停止 | 待 Shizuku/白名单（见 STATUS） |

## 7. 演进路线

见 [GAP-BACKLOG.md](GAP-BACKLOG.md)：v0.4 多主机 + 审计 + 发件箱、v0.5 前端双模式 + 前台健康探测、v0.6 对话 + 断网入队、v0.7 事件增量刷新均已交付；剩余候选（真机验证、Keystore、暂停/恢复）见 backlog。
