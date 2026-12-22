# Acceptance v0.10（安全收口）

> 2026-12-22 · 真机 Keystore 迁移未验证前写「未验证」。

| AC | 状态 | 证据 |
| --- | --- | --- |
| AC-1 TokenCipher 加解密/随机 IV/错误密钥/篡改 | 通过 | `TokenCipherTest` 5 条（roundtrip、中文/空串、随机 IV、错误密钥/篡改/非密文、明文不误判） |
| AC-2 磁盘无明文 token + 旧数据自动迁移 + Keystore 降级提示 | 代码实现；真机迁移未验证 | `TokenCipher.kt`、`TokenVault.kt`、`HostStore.kt`（`sealForStorage/openStored/migrateLegacy/migratePlaintextTokens`）、`LocalDb.updateHostToken`、`UiState.tokenVaultDegraded` + HomeScreen 警告 |
| AC-3 权限与隐私说明 | 代码实现；真机界面未验证 | `ConnectScreen` 文案、`HomeScreen` MineTab「权限与隐私」卡片 |
| AC-4 依赖扫描配置 | 通过 | `.github/dependabot.yml`：github-actions / backend npm / adapter npm / gradle 四个生态 |
| AC-5 构建与测试 | 通过 | `--rerun-tasks` BUILD SUCCESSFUL 42s（41 任务）；JVM 44/44（EventFeed 7 + HostApi 24 + HealthProbe 4 + HostUrl 4 + TokenCipher 5）、契约 22/22、适配层 31/31、后端 39/39；APK 0.10.0-debug（10,283,679 B，sha256 `a070bd74…019f`） |

## 未验证

- 真机 Android Keystore 实际加密/解密与升级迁移（0.9→0.10 覆盖安装后旧 token 是否自动迁移、连接是否保持）
- Keystore 不可用设备的降级提示（需特殊环境模拟）
- Dependabot 首次扫描结果（需推到 GitHub 后等待）
