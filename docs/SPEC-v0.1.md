# SPEC v0.1 — 「能装能连」竖切片

> 状态：已实现（待真机验收） · 2026-12-21 · 版本 v0.1.0
> 依据：用户 2026-12-21 拍板 A4/A5/A6；契约 `contract-v1/host-adapter-contract.v1.json`（v1.0）。

## 1. 目标

交付一个能装到真机、能连上宿主适配层、能看到真实主机状态的 Android APK，作为后续五大目标域（工作台 / 记忆 / 桌宠 / vibecoding / GitHub）的地基。

## 2. 用户故事

- 作为用户，我安装 APK 后能看到连接页，填主机地址与设备 token，点连接后看到主机名称、DSH 版本、适配层版本、健康状态和能力表。
- 作为用户，我下次打开 App 时不用重新填，自动尝试重连；宿主连不上时能看懂原因并重试或更换主机。
- 作为用户，我能看到哪些能力可用、哪些不可用及原因，不会看到编造的数据。

## 3. 功能需求（FR）

| 编号 | 需求 |
| --- | --- |
| FR-1 | 连接页：主机地址输入、设备 token 输入（掩码）、连接按钮、加载态、可读错误。 |
| FR-2 | 地址校验：允许 `http://` 仅本机回环（`127.0.0.1` / `localhost` / `[::1]`），其他必须 `https://`；缺协议时补 `http://`；只接受纯主机+端口，不接受路径。 |
| FR-3 | `GET {base}/host-adapter/v1/meta`，带 `Authorization: Bearer <token>`、`X-Contract-Version: 1.0`、`Accept: application/json`。解析外壳（hostId / schemaVersion / generatedAt / availability / data）与 hostKind、hostName、dshVersion、adapterVersion、contract、capabilities（含 subcapabilities）。 |
| FR-4 | `GET {base}/host-adapter/v1/health`，同样请求头；解析 status 与 dependencies。 |
| FR-5 | 外壳校验：schemaVersion 必须匹配 `^1\.[0-9]+$`；`availability.status=unavailable` 时 data 必须为 null，否则按协议错误处理；非 2xx 按错误外壳解析 code / message / retryable / details.reason。 |
| FR-6 | 工作台壳：顶部标题 + 刷新；三 Tab（收件箱 / 任务 / 我的）。`我的` 展示主机信息、健康状态、能力列表、重试/更换主机/断开；`收件箱`、`任务` 显示「v0.1 尚未接入」占位，不显示假数据。 |
| FR-7 | 降级横幅：连接成功但 `availability.status != ready`、健康 `status != ok` 或存在不可用能力时，显示原因列表。 |
| FR-8 | 持久化：URL、token、hostId、hostName 存 `SharedPreferences(MODE_PRIVATE)`；启动时若存在则自动连接。 |
| FR-9 | 断网/失败：首次连接失败留在连接页并显示错误；自动重连失败进入「主机不可达」视图，提供重试与更换主机；不崩溃。 |
| FR-10 | 断开连接：清除本地保存的连接信息（URL、token、hostId、hostName），回到连接页。 |

## 4. 非功能需求（NFR）

| 编号 | 需求 |
| --- | --- |
| NFR-1 | 不伪造数据：占位区明确写未接入；能力不可用显示 `unavailable` 与原因码。 |
| NFR-2 | token 不写入日志、不进入崩溃信息、不进入仓库。 |
| NFR-3 | 明文流量只允许本机回环（network security config + 代码校验双保险）。 |
| NFR-4 | 连接超时 5s、读超时 15s；失败信息包含 HTTP 状态码与错误码。 |
| NFR-5 | 无宿主/断网首次启动不崩溃；空 URL、空 token 有表单提示。 |
| NFR-6 | 单 APK；minSdk 26；不依赖 WebView。 |
| NFR-7 | 代码可通过 `:app:testDebugUnitTest` 与 `:app:assembleDebug`（CI 验证）。 |

## 5. 验收项（AC）

| 编号 | Given / When / Then | 证据 |
| --- | --- | --- |
| AC-1 | Given 已安装 APK，When 冷启动且无保存连接，Then 显示连接页、无崩溃 | 真机截图 / 冷启动记录 |
| AC-2 | Given 输入非法地址（如 `http://192.168.1.5:3080`），When 点连接，Then 表单提示远程必须 https，不发请求 | 单元测试 `HostUrlTest` |
| AC-3 | Given 假宿主（`contract-v1/lib/mock-host.mjs`），When 用 `fake-read-token` 连接，Then 显示 Fake Phone、dsh 0.3.0-rc.4、适配层 1.0.0、契约 1.0、健康 ok | 真机截图 + 契约测试 |
| AC-4 | Given 错误 token，When 连接，Then 显示 401 UNAUTHENTICATED，不进入工作台 | 单元测试 `HostApiTest` + 真机 |
| AC-5 | Given 缺少版本头或错误主版本，Then 客户端映射为可读错误（400） | 单元测试 `HostApiTest` |
| AC-6 | Given 宿主不可达，When 自动重连，Then 显示主机不可达 + 重试/更换主机，不崩溃 | 真机断网演练 |
| AC-7 | Given 连接成功，Then 能力表中 `unavailable` 能力显示原因（如 approvals → NO_PROVIDER） | 真机截图 |
| AC-8 | Given 重启 App，Then 自动重连且不用重填 | 真机录屏/截图 |
| AC-9 | Given CI 推送，Then 契约测试 21/21 通过、单测通过、产出 app-debug APK | Actions 运行记录 |

## 6. 范围外（v0.1 明确不做）

- 配对码 → token 流程、token 刷新；收件箱 / 任务 / 审批 / 派活 / 记忆 / 桌宠 / vibecoding / GitHub 的任何业务读写。
- 自带运行时、首启下载、前台服务、通知。
- 签名正式发布（未配置 Secrets 时用 debug 签名）、更新提示、应用内更新。
- 深色/浅色切换之外的视觉打磨、多语言（仅中文）。

## 7. 追溯

FR/NFR → 实现位置见 `docs/plan-v0.1.md`；验收记录见 `docs/acceptance-v0.1.md`。
