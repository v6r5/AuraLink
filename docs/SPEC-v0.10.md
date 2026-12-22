# SPEC v0.10 — 安全收口（Keystore token + 权限说明 + 依赖扫描）

> 状态：已实现 · 2026-12-22 · 对应 `docs/ROADMAP-overall.md` v0.10（G-24 / H-18 App 侧 / H-31 / H-22）

## 1. 目标

设备 token 不再明文落盘：迁移到 Android Keystore 提供的 AES-256-GCM 密钥加密保存；Keystore 不可用时降级内存态并显式提示；补齐权限与隐私说明；接入 Dependabot 依赖安全扫描。

## 2. 功能需求

| 编号 | 需求 |
| --- | --- |
| FR-1 | 新增 `TokenCipher`（纯 JVM 可测）：AES-256-GCM、随机 12B IV、128-bit tag；密文格式 `enc:v1:<Base64(IV||ciphertext+tag)>`；解密失败/密钥不对/篡改返回 null |
| FR-2 | 新增 `TokenVault`（Android Keystore）：密钥别名 `auralink_token_vault_v1`，AES-256-GCM，不要求生物/锁屏认证，密钥不可导出；`available` 在 Keystore 不可用时为 false |
| FR-3 | `HostStore` 改造：`save()` 加密后入库、返回明文供当前连接；`load()/hosts()/active()` 解密读取；空串回退内存；旧版 SQLite 明文 token 首次读取自动 `ALTER` 迁移为密文；旧版 SharedPreferences 明文迁移后从偏好中移除 `token` 键 |
| FR-4 | Keystore 不可用/加解密失败：磁盘不写明文（空串），token 仅保留在 `HostStore` 内存并置位 `tokenStorageDegraded`；UI 顶部警告「token 仅保存在内存中，重启 App 后需要重新输入」 |
| FR-5 | 权限与隐私说明：连接页说明 token 加密保存/仅 INTERNET 权限/不申请存储、通讯录、位置、悬浮窗；「我的 → 权限与隐私」逐项列出当前权限用途；`allowBackup=false` 保持关闭 |
| FR-6 | 依赖安全扫描：新增 `.github/dependabot.yml`，覆盖 github-actions、`/backend` npm、`/adapters/auralink-host-adapter` npm、根 gradle，每周检查、限 5 个 PR、标签 dependencies |
| FR-7 | 审计导出默认脱敏：导出文本只含时间/类型/host/trace/detail，不含 token；本地审计/连接页均不打印 token |

## 3. 实现要点

- `TokenCipher.kt`：`encrypt/decrypt/isSealed`；`java.util.Base64`（minSdk 26 可用），无新增依赖。
- `TokenVault.kt`：`KeyStore.getInstance("AndroidKeyStore")` + `KeyGenParameterSpec`（PURPOSE_ENCRYPT|DECRYPT、GCM、NO_PADDING、256 位、randomized IV）。
- `LocalDb.updateHostToken(id, token)`：只更新 token 列，供迁移/降级清盘使用。
- `HostStore`：`sealForStorage/openStored/migrateLegacy/migratePlaintextTokens`；`tokenStorageDegraded` 暴露给 UI。
- `UiState.tokenVaultDegraded` 由 `AuraLinkViewModel` 在初始化/连接成功后同步；`HomeScreen` 警告条展示。
- `ConnectScreen` 文案与版本号（v0.10）更新；`MineTab` 新增「权限与隐私」卡片。

## 4. 验收

| 编号 | 断言 | 证据 |
| --- | --- | --- |
| AC-1 | 加解密往返（含中文/空串）、随机 IV 不同密文、错误密钥/篡改/非密文返回 null | `TokenCipherTest` 5 条 |
| AC-2 | 磁盘不出现明文 token（代码审查 + 迁移清除旧偏好 token）；Keystore 不可用降级内存并提示 | `HostStore.kt` / `LocalDb.kt` 代码路径 + 构建；真机迁移待下次安装验证 |
| AC-3 | 权限与隐私说明可见（连接页 + 我的） | `ConnectScreen` / `HomeScreen` 文案 + 构建 |
| AC-4 | 依赖扫描配置存在 | `.github/dependabot.yml`（4 个生态） |
| AC-5 | 构建与测试 | `--rerun-tasks` BUILD SUCCESSFUL 42s；JVM 44/44（新增 TokenCipherTest 5）、契约 22/22、适配层 31/31、后端 39/39；APK 0.10.0-debug（10,283,679 B，sha256 `a070bd74…019f`） |

## 5. 范围外 / 未验证

- 真机 Keystore 运行与旧库迁移（需下次真机安装验证；JVM 单测覆盖 TokenCipher，不覆盖 AndroidKeyStore）
- Keystore 密钥轮换/备份导出（`allowBackup=false` 已禁止系统备份）
- 自动更新依赖（Dependabot 仅开 PR，合入由人工审核）
- 审计页字段增强（已在 v0.9 完成筛选/导出/脱敏，v0.10 不再扩大范围）
