# 安装与本地构建

> AuraLink v0.3 · 契约 `/host-adapter/v1` 1.0 · 2026-12-21
> 本页只覆盖「构建 → 装到手机 → 连宿主」。规格见 [SPEC-v0.3.md](SPEC-v0.3.md)，架构与完整文件树见 [ARCHITECTURE.md](ARCHITECTURE.md)。

## 1. 环境要求

| 组件 | 版本 | 用途 |
| --- | --- | --- |
| JDK | 17（构建必需） | Gradle / AGP |
| Android SDK | platforms;android-35、build-tools;35.0.0 | compileSdk / target 35 |
| Gradle | 8.9 | 仓库**不含** wrapper；CI 由 setup-gradle 注入，本地用 `/root/toolchain` 的 8.9 |
| Node | ≥ 22（当前 v24.22.3） | 契约测试、适配层测试 |
| adb | 可选 | 命令行装 APK |

本容器已装好工具链（`/root/toolchain`），可用下面的命令自检（直接复制执行）：

```bash
export JAVA_HOME=/root/toolchain/jdk-17.0.21.1+2
export ANDROID_HOME=/root/toolchain/android-sdk
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"

java -version                                              # openjdk 17.0.21.1
sdkmanager --version                                       # 12.0
/root/toolchain/gradle/gradle-8.9/bin/gradle --version | head -5   # Gradle 8.9
node --version                                             # v24.22.3
```

只用 CI 构建时，本机只需 Node ≥ 22 跑测试；JDK / SDK / Gradle 由工作流自动准备。

## 2. 拿到代码

仓库根目录为 `AuraLink/`，当前工作副本在 `/root/工作台app开发/AuraLink`。
目录职责：`app/` 原生 Compose 界面与契约客户端；`adapters/auralink-host-adapter/` 宿主侧 Node 插件；`contract-v1/` 契约、假宿主与测试；`docs/` 规格与运维文档；`tools/` 构建与推送脚本；`templates/sdd/` SDD 模板；`.github/workflows/` CI 与 Release。完整文件树见 [ARCHITECTURE.md](ARCHITECTURE.md) §4，此处不重复。

## 3. 本地构建

以下命令都在仓库根目录执行：

```bash
cd /root/工作台app开发/AuraLink
```

**契约测试**（22 条，只需 Node）：

```bash
node --test contract-v1/tests/contract.test.mjs
```

**适配层测试**（30 条）：

```bash
node --test adapters/auralink-host-adapter/test/*.test.mjs
```

**JVM 单测 + debug APK**：

```bash
tools/build-android-local.sh :app:testDebugUnitTest :app:assembleDebug
```

脚本自动使用 `/root/toolchain` 的 JDK 17 + Android SDK 35 + Gradle 8.9；在 arm64 上会注入
`-Pandroid.aapt2FromMavenOverride=/root/toolchain/aapt2-qemu/aapt2`（qemu 跑 x86_64 aapt2）。
可用环境变量覆盖：`DSH_ANDROID_TOOLCHAIN` / `JAVA_HOME` / `ANDROID_HOME` / `GRADLE_USER_HOME` / `GRADLE_BIN`。

产物与版本核对：

```bash
ls -l app/build/outputs/apk/debug/app-debug.apk
/root/toolchain/aapt2-qemu/aapt2 dump badging app/build/outputs/apk/debug/app-debug.apk | head -3
# package: name='dev.auralink.debug' versionCode='3' versionName='0.3.0-debug' ...
```

x86_64 主机不需要 qemu 包装，直接用 SDK build-tools 35.0.0 里的 `aapt2` 即可。

## 3.5 从共享存储构建（工程丢了也能救）

容器 `/root` 会在「深度修复 / 容器重建 / 清 App 数据」后重置，所以工程镜像在 `/sdcard/dsh/AuraLink`（共享存储，不会丢）。

```bash
# 直接把共享存储上的源码拿去构建：先同步到容器内构建缓存，产物回拷 /sdcard/dsh/dist
tools/build-android-local.sh --src /sdcard/dsh/AuraLink --out /sdcard/dsh/dist :app:assembleDebug

# 备份 / 恢复 / 校验
tools/sync-shared.sh push     # 容器工程 → 共享存储
tools/sync-shared.sh pull     # 共享存储 → 容器工程（旧目录自动改名 .bak-<时间戳>）
tools/sync-shared.sh diff     # 逐文件哈希比较（只读）
```

`--src` 模式下脚本会：清空旧源码（保留 build/ 增量缓存）→ 同步 → 构建 → 用 `aapt2` 读版本号命名产物 → 写 `.sha256`。

## 4. CI 构建与发布

本仓库当前工作流文件是 `.github/workflows/ci.yml` 与 `.github/workflows/release.yml`。

- **push `main`**：`ci.yml` 的 `contract` job 用 Node 24 跑契约 + 适配层测试；`android` job 用 JDK 17 + SDK 35 + Gradle 8.9 跑 `:app:testDebugUnitTest`、`:app:assembleDebug`，上传 artifact `app-debug`（`app-debug.apk`，保留 30 天）和 `unit-test-reports`。
- **打 tag `v*`**：`release.yml` 从 tag 推导版本（去掉前缀 `v`，`versionCode` 取 run number），执行 `:app:assembleRelease`，生成 SHA256，创建 GitHub Release 并附 APK 与 `.sha256`。
- **Release 签名 Secrets**：`RELEASE_KEYSTORE_BASE64` / `RELEASE_KEYSTORE_PASSWORD` / `RELEASE_KEY_ALIAS` / `RELEASE_KEY_PASSWORD`。**未配置时回退 debug 签名，仅供内测**，正式分发前必须配齐。

## 5. 安装到手机

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

或把 APK 拷到手机（如 `/sdcard/Download/`），用文件管理器点开安装，首次需允许「未知来源」。

- 本容器内的 `adb` 不可用（platform-tools 是 x86_64，arm64 容器无法执行），请在电脑侧或手机侧 adb 执行；手机侧安装走文件管理器即可。
- debug 包 `applicationId = dev.auralink.debug`，与 release 包（`dev.auralink`）可共存，两者数据独立。

## 6. 连接宿主

1. **宿主侧装适配层**：在 DSH 的插件管理里按本地目录安装 `adapters/auralink-host-adapter`（安装后会链接该目录），装完启用；装前先备份 profile。它提供 `webServer` 前缀 `/host-adapter/v1`。
2. **发设备 token**：在插件配置（或 `cordis.patch.yml` 的 `config`）里填：

   ```yaml
   tokens:
     - token: "<至少 8 位的随机串，建议 32 位>"
       scope: write   # read 只能读；派活/停止/审批需要 write
   ```

   也可用环境变量：`DSH_HOST_ADAPTER_TOKEN=...`、`DSH_HOST_ADAPTER_SCOPE=write`（scope 默认 `read`）。**每条 token 少于 8 位会被忽略，效果等于 401。**
3. **App 里填地址**：本机 `http://127.0.0.1:3080`（仅 `127.0.0.1` / `localhost` / `::1` 允许明文 HTTP）；远程主机必须 `https://...`，App 的网络安全配置会拒绝远程明文。
4. **填设备 token**：App 每个请求带 `Authorization: Bearer <token>` 与 `X-Contract-Version: 1.0`。

## 7. 验证清单

1. **`/meta` 返回能力表**：连接页显示主机信息与 `capabilities`（inbox / tasks / dispatch / approvals 等），不可用项带原因码。

   ```bash
   curl -s -H "Authorization: Bearer $TOKEN" -H "X-Contract-Version: 1.0" \
     http://127.0.0.1:3080/host-adapter/v1/meta | head -c 400
   ```

2. **任务列表能出**：任务 Tab 能拉到 `/tasks` 的会话映射（有数据）；失败时明确报错而不是显示空数据。
3. **派活成功返回 taskId**：派活表单提交后返回 `201 {taskId}`，列表刷新出现新任务（无乐观更新）。
4. **停止任务**：任务详情执行「停止」，返回成功并刷新为已停止/取消；该动作需要 `write` 作用域。
5. **能力缺失时按钮置灰并显示原因码**：例如 `dispatch`/`approvals` 为 `unavailable` 时，对应按钮不可点，界面显示 `CAPABILITY_UNAVAILABLE · <reason>`。

## 8. 排障

| 现象 | 原因与处理 |
| --- | --- |
| `401 UNAUTHENTICATED` | token 错误、缺失或短于 8 位；检查插件配置 `tokens` / 环境变量与 App 里填的是否一致。 |
| `403 FORBIDDEN` | 用 `read` 作用域 token 做了写操作；换成 `scope: write` 的 token。 |
| `400 VERSION_UNSUPPORTED` | 契约主版本不匹配（App 固定发 `1.0`）；确认宿主适配层支持 major 1，或升级对应一侧。 |
| `503 CAPABILITY_UNAVAILABLE` | 宿主未实现该端点（当前适配层不提供 `/inbox`、审批等）；属预期降级，不是网络故障。 |
| 连不上 | 依次查端口（宿主是否监听 3080）、token（是否 401）、TLS（远程是否 https 且证书可信）。 |

## 9. 卸载与清数据影响

- **只清缓存**：不影响连接配置，重开 App 仍能自动重连。
- **清数据**：会清空本机私有数据 —— 连接配置已落地到 SQLite `auralink.db`（`app/src/main/java/dev/auralink/data/LocalDb.kt`，`DB_VERSION = 1`），四张表：`hosts`（主机地址 / token / hostId / last_status）、`audit`（审计流水）、`outbox`（断网写队列，幂等键唯一）、`meta`（`active_host_id`）；DDL 见 [DATA-MODEL.md](DATA-MODEL.md)。UI 偏好另存 SharedPreferences `ui_prefs`；旧版 `host_connection` 仅用于一次性迁移读取，不再写入。清数据后需重新填写地址与 token。
- **卸载**：同样清掉上述连接数据；宿主侧任务与会话历史不受影响，重新装并填回地址/token 即可。
- debug 与 release 是两个不同 applicationId，清一方不影响另一方。
