# Acceptance v0.4（多主机 + 本地留痕）
+
+> 2026-12-22 · 对应 SPEC v0.4。真机项未验证前一律写「未验证」。
+
+| AC | 状态 | 证据 |
+| --- | --- | --- |
+| AC-1 连接成功后进入主机列表并标记当前 | 代码实现；真机未验证 | `HostStore.save` → `upsertHost` + `setActiveHost`；`MineTab` 用 `isCurrent = host.baseUrl == connection.hostUrl` |
+| AC-2 切换主机后重拉 `/meta` | 代码实现；真机未验证 | `AuraLinkViewModel.switchHost` → 载入 url/token → `connect(restoring=false)` |
+| AC-3 审计不含 token | 代码审查 | `store.audit("connect", "${hostName} · ${dshVersion}")`、失败时只传错误文案 |
+| AC-4 旧连接自动迁移 | 代码实现；真机未验证 | `HostStore.migrateLegacy()`（库为空才迁移） |
+| AC-5 编译 / 单测 / APK | 通过 | JVM 23/23、契约 21/21、适配层 24/24；`assembleDebug` BUILD SUCCESSFUL；APK `0.4.0-debug` 10,169,007 B sha256 `878216c5c6951e1e5b3d3029105a2249c3303ef8726f1268a46e481b56a42945` |
+| AC-6 断网写队列不假装成功 | 基础已建；UI 未接 | `outbox` 表 + 指数退避 + 仅 pending 重试；UI 尚未使用（G-42 余下部分） |
+
+## 本地验证证据（2026-12-22）
+
+- 构建：`tools/build-android-local.sh :app:assembleDebug` → BUILD SUCCESSFUL（8 tasks executed）
+- 测试：JVM 23/23（HostApiTest 19 + HostUrlTest 4）、契约 21/21、适配层 24/24
+- APK：`/sdcard/dsh/dist/aura-link-0.4.0-debug.apk`，versionCode 4 / versionName `0.4.0-debug`
+- 真机：Shizuku 未启动、手机控制白名单为空 → 未安装验证
