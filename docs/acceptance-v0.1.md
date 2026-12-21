# Acceptance v0.1

> 每项必须附可复现证据；未完成写「未验证」，不得写「应该可以」。

| AC | 状态 | 证据 |
| --- | --- | --- |
| AC-1 冷启动连接页 | APK 已产出，真机待验 | `app-debug.apk`（sha256 `e0bddce3…a725`）；真机截图待补 |
| AC-2 非法地址拒绝 | 本地单测通过（待 CI 复跑） | HostUrlTest 4/4（2026-12-21 本地 JUnitCore） |
| AC-3 连接假宿主显示主机信息 | 解析层单测通过 + 真机待补 | HostApiTest；`tools/dev-mock-host.mjs` 已备 |
| AC-4 错误 token 映射 401 | 本地单测通过（待 CI 复跑） | HostApiTest |
| AC-5 版本头错误映射 | 本地单测通过（待 CI 复跑） | HostApiTest |
| AC-6 主机不可达不崩 | 待真机 | 断网演练记录待补 |
| AC-7 不可用能力显示原因 | 待真机 | 截图待补 |
| AC-8 重启自动重连 | 待真机 | 截图待补 |
| AC-9 CI 全绿 + APK | 未运行（仓库未推） | Actions 运行链接待补 |

## 本地验证证据（2026-12-21）

- `gradle :app:compileDebugKotlin -x :app:processDebugResources` → BUILD SUCCESSFUL（修掉 `HostMeta/HostHealth` 缺 `availability` 的 5 处编译错误后）
- JVM 单测经 Gradle 复跑：13/13 通过（HostUrlTest 4 + HostApiTest 9）
- 契约测试 21/21 通过；适配层测试 10/10 通过
- APK 产物：本地已产出 `app/build/outputs/apk/debug/app-debug.apk`（10,070,645 字节，SHA-256 `e0bddce324a4d059dcca573cb4861a824c6345863716154e9447c208c471a725`）
  - 包名 `dev.auralink.debug`，versionName `0.1.0-debug`，minSdk 26 / targetSdk 35，debug 签名（APK Signature Scheme v2 校验通过）
  - 构建方式：`tools/build-android-local.sh :app:assembleDebug`；aapt2 用 qemu-x86_64 + x86_64 sysroot 执行
  - 已复制到 `/sdcard/dsh/dist/aura-link-0.1.0-debug.apk`（附 `.sha256`），待真机安装
- Release 产物：本地已产出 `app/build/outputs/apk/release/app-release.apk`（6,924,635 字节，SHA-256 `8894c9f73b5acff8d2957d00d20f4fdf94a6185ccff58dd5d1537b7ace5d77ef`），**debug 证书签名**（`CN=Android Debug`），仅供内测；副本 `/sdcard/dsh/dist/aura-link-0.1.0-release-debugsigned.apk`
- 真机安装未完成：`phone_sh` 不可用（Shizuku 未启动）、白名单为空

## G4 判据对照

「无宿主/断网首启不崩」：AC-1 + AC-6。证据形式：两次冷启动录屏（APK 已产出，待真机安装后补）。
