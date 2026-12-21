# Tasks v0.1

完成后勾选；证据写进 `docs/acceptance-v0.1.md`。

- [x] T1 仓库骨架、AGENTS、constitution、DECISIONS
- [x] T2 契约 v1 副本 + 契约测试进仓（21 条）
- [x] T3 Gradle 工程：AGP 8.7.3 / Kotlin 2.0.21 / Compose / OkHttp
- [x] T4 `HostUrl` 校验 + `HostApi`（/meta、/health、外壳与错误解析）
- [x] T5 `HostStore` 持久化 + 断开清除
- [x] T6 `AuraLinkViewModel` 状态机（连接/自动重连/重试/换主机/切 Tab）
- [x] T7 连接页 + 工作台壳（三 Tab、能力表、降级横幅、不可达视图）
- [x] T8 单元测试（URL 校验、响应解析、鉴权/版本错误）
- [x] T9 CI：契约测试 + 单测 + assembleDebug + artifact
- [x] T10 Release workflow：tag 构建、签名（可选）、SHA256、GitHub Release
- [x] T11 Issue/PR 模板、SDD 模板
- [ ] T12 真机安装与 G4 证据（截图/录屏）—— APK 已产出；Shizuku 未启动/白名单为空，需用户手动安装
- [ ] T13 推送仓库并跑通第一条 CI —— 等用户建仓与 token
- [x] T14 宿主机适配层最小实现（`/meta`、`/health`、鉴权、版本协商、未实现端点 503）+ 单测 10 条
- [x] T15 本地编译与单元测试验证（compileDebugKotlin + 13 条 JVM 单测）
- [ ] T16 适配层安装进 profile 并联调真机（需用户同意 + 备份 profile）
- [x] T17 本机 APK 产出（debug + debug 证书签名的 release），产物与 SHA256 见 `docs/acceptance-v0.1.md`
