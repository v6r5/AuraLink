# AGENTS.md — aura-link

给在这个仓库里干活的 AI 与协作者的规则。

## 项目是什么

DSH 客户端 Android App（原生 Compose）。最终目标：可视化工作台、记忆引擎、桌宠世界、vibecoding、SDD 规范驱动开发、GitHub 管理。
当前版本 v0.1.0：只做「能装能连」。

## 不可违背（详见 docs/constitution.md）

1. **不伪造数据**：缺能力就显示不可用与原因，不用空列表 / 0 / 假数据冒充成功。
2. **状态只来自事件**：桌宠/记忆/成长不按时间假装发生。
3. **写操作必须幂等 + 二次确认**；只增台账、不覆盖历史。
4. **密钥只留宿主**：APP 不保存模型/GitHub 密钥；设备 token 只存本机私有存储、不进日志、不进仓库。
5. **契约版本规则**：APP 1.x ↔ 契约 major 1 ↔ 适配层插件 1.y.z；只做加法，不硬编码 minor。
6. **D7**：不内嵌 WebView 承载界面；DSH Web UI 最多系统浏览器外开。
7. **只经 GitHub 分发**；代码不许抄 AGPL 项目（dsh-Go 只学架构）。
8. **远程强制 TLS**；明文 http 只允许本机回环地址。

## 工作方式（SDD）

- 每个功能先有 `docs/SPEC-*.md` 的 FR/NFR/AC，再有 `plan`、`tasks`，最后代码与验收证据。
- 改行为 = 先改规格；改架构 = 先写 ADR。
- 每个验收项要能落到可复现证据（CI 运行链接 / 测试输出 / 真机截图）。
- 完成一个版本，更新 `docs/acceptance-*.md` 与 `CHANGELOG.md`。

## 目录约定

- `app/src/main/java/dev/auralink/data/`：网络与存储（无 Android UI 依赖的部分尽量可单测）
- `app/src/main/java/dev/auralink/ui/`：Compose 界面与 ViewModel
- `adapters/auralink-host-adapter/`：宿主侧 DSH 插件（`/meta` + `/health`），不依赖第三方包
- `contract-v1/`：契约真源副本 + 契约测试，**不要手改契约 JSON**（改契约走版本流程）
- `docs/`：规格、决定、验收、ADR

## 命令

```bash
# 契约测试（只需 Node ≥ 22）
node --test contract-v1/tests/contract.test.mjs
node --test adapters/auralink-host-adapter/test/*.test.mjs

# 正式构建走 CI（GitHub Actions）；
# 本地容器也有工具链（/root/toolchain + qemu aapt2），可跑：
tools/build-android-local.sh :app:testDebugUnitTest :app:assembleDebug
```

本容器已装 JDK 17 / Android SDK 35 / Gradle 8.9 到 `/root/toolchain`，aapt2 通过 qemu-user 运行（仅 arm64 需要）。
本地构建只用于自查；合入仍以 Actions 结果为准。改完推到 `main` 看 Actions。

## 禁止项

- 不要在 `/root/.dsh` 里删改会话或 profile。
- 不要把 token / keystore / 密码写进仓库或聊天记录。
- 不要为了让测试通过而伪造宿主响应；测试用 `contract-v1` 的假宿主。
- 不要引入 AGPL 代码；新增依赖先看许可并登记到 `docs/licenses.md`。
- 不要绕过 `X-Contract-Version` / `Authorization` 头。
