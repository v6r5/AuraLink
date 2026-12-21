# Plan v0.1 — 实现方案

> 对应 SPEC v0.1。技术栈：Kotlin 2.0.21 + Compose（Material3）+ OkHttp 4.12 + org.json；无 WebView；无 DI 框架。

## 1. 模块划分

| 模块 | 文件 | 职责 |
| --- | --- | --- |
| 入口 | `MainActivity.kt` | 单 Activity、edge-to-edge、主题、按状态切换页面 |
| 状态 | `ui/AuraLinkViewModel.kt` | `StateFlow<UiState>`；连接/重试/断开/切 Tab；调用 `HostApi` 与 `HostStore` |
| 连接页 | `ui/ConnectScreen.kt` | URL、token、错误、加载态 |
| 工作台 | `ui/HomeScreen.kt` | 顶栏、三 Tab、主机卡片、能力表、降级横幅、不可达视图 |
| 主题 | `ui/Theme.kt` | 深浅色 Material3 配色 |
| 网络 | `data/HostApi.kt` | 请求头、外壳解析、错误映射；`HostUrl` 校验 |
| 存储 | `data/HostStore.kt` | SharedPreferences 保存/读取/清除 |
| 标签 | `data/CapabilityLabels.kt` | 能力 key → 中文名（来自契约 capabilities.label） |

## 2. 关键设计

1. **单页状态机**：`Screen.Connect` / `Screen.Home`；`Connection = Idle | Connecting | Connected | Unreachable`。连接成功同时写入存储；自动重连失败走 `Unreachable`（不丢已填 URL，token 留在输入框）。
2. **请求统一入口**：`HostApi.request()` 负责加头、HTTP 状态判断、JSON 解析、异常转 `Failure`；`parseEnvelope()` 做外壳校验；`parseMeta/parseHealth` 做 data 解析（internal，可单测）。
3. **失败语义**：`ApiResult.Failure(httpStatus, code, message, retryable, reason)`；网络异常映射为 `NETWORK`（httpStatus=null）。UI 的 `displayMessage()` 把 401/403/400/版本不匹配等映射成中文可读文案并保留错误码。
4. **明文限制**：`network_security_config.xml` 只对 `127.0.0.1`、`localhost` 放行明文；`HostUrl.check()` 在发请求前再校验一次。
5. **测试**：JVM 单测用 MockWebServer 覆盖成功、401、缺版本头、错误 schemaVersion、unavailable 但 data 非空；自写 `fakeEnvelope` 不依赖宿主。`testImplementation("org.json:json")` 让 JVM 侧有真实 org.json。

## 3. 依赖

Compose BOM 2024.10.01、activity-compose 1.9.3、lifecycle-viewmodel-compose 2.8.7、core-ktx 1.15.0、OkHttp 4.12.0、coroutines-android 1.9.0；测试：JUnit 4.13.2、MockWebServer 4.12.0、org.json 20240303。许可登记见 `docs/licenses.md`。

## 4. 风险与回滚

| 风险 | 处置 |
| --- | --- |
| CI 上 AGP/SDK 版本不匹配 | 固定 Gradle 8.9 + AGP 8.7.3 + compileSdk 35；setup-android 安装 platform/build-tools；失败则按日志调整 |
| 真机 Android 17 对明文/回环的限制 | 本机回环明文已验证为常规做法；失败时优先排查 network security config |
| token 存明文 prefs | v0.2 迁 Keystore；当前仅本机私有目录，不进日志/仓库 |
| 签名未配置 | Release 回退 debug 签名并在 Release 说明标注「内测包」 |

回滚：v0.1 无数据迁移与宿主写入，回滚 = 重新安装旧 APK / 回退提交。
