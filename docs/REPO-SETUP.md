# 仓库与协作方案（GitHub）

> 2026-12-21 · 把「GitHub 仓库方案」与**本仓库现状**对齐：哪些已经一致、哪些是另一个产品（DSHBox 口径）的东西、哪些需要你拍板改名。

## 1. 仓库名（待拍板，Q15）

| 候选 | 说明 | 现状 |
| --- | --- | --- |
| **`aura-link`（当前）** | 与工作目录、文档、包名一致 | ✅ 已在用；改名只动仓库名，不动 `applicationId dev.auralink` |
| `dsh-mobile-box`（你推荐） | 更强调"手机上的 DSH 盒子" | 需要同步改 README/文档引用（约 10 处），包名保持不变 |
| `dsh-android-probe` / `deepseek-harness-mobile` | 同上 | 同上 |

**默认**：先不改名；要改就一次性改 README/文档链接，避免半改造成死链。

## 2. 技术栈差异（必须明确）

你的方案写的是 **Flutter + 内嵌 proot 容器 + 三模式前端切换**；本仓库是 **Kotlin + Compose 原生壳，不内嵌容器、不内嵌 WebView（D7/A20）**。

| 项 | 你的方案 | 本仓库 | 结论 |
| --- | --- | --- | --- |
| App 语言 | Flutter（可选 Kotlin） | Kotlin 2.0.21 + Compose | 保持 Kotlin（A2），Flutter 需新 ADR |
| 容器 | 自带 proot rootfs | 不内嵌；连已有宿主 | 属 DSHBox（A20） |
| 前端切换 | 原生 DSH / 自定义 bundle / 独立 SPA | 纯原生 | 需拍板（Q1） |
| 插件目录 | `dsh-plugins/custom-ui-panel` | `adapters/auralink-host-adapter` | 我们的插件是**宿主侧契约实现**，不是 UI 面板 |

## 3. 目录对照

| 你的方案 | 本仓库 | 说明 |
| --- | --- | --- |
| `app/lib` + `app/android` | `app/src/main/java/dev/auralink` | 单模块 Android 工程，无 Flutter 层 |
| `app/assets/rootfs` | — | 不纳入（A20；大文件走 Release 附件也不做） |
| `app/assets/scripts` | `tools/` | 自检、构建、推送脚本 |
| `dsh-plugins/` | `adapters/auralink-host-adapter/` | 契约适配层（Node 插件） |
| `spa-frontend/` | — | 未纳入；若走 Q1-B/C 再建 |
| `scripts/` | `tools/` | `auralink-selfcheck.sh`、`auralink-selfcheck-clean-patch.sh` |
| `docs/ui`、`docs/screenshots` | `docs/`（UI-DESIGN、ARCHITECTURE） | 截图目录暂无，验收时补 |
| `.github/workflows/build-android.yml` | `.github/workflows/ci.yml` + `release.yml` | 已按职责拆分（CI 不发布、Release 打包上传） |

## 4. `.gitignore` 现状 vs 建议

已有：Gradle/build、`local.properties`、IDE、签名（`*.keystore`/`*.jks`）、`.env`、`secrets/`、`*.log`。

你的方案里还建议加（本仓库当前没有，确实该加）：

```
# 大镜像与本地私有配置（DSHBox 口径才会出现，先占位防误提交）
rootfs/
local.env
token.txt

# 打包产物
*.apk
*.aab
```

> 注：本仓库的 APK 直接产出在 `app/build/outputs/`（已被 `build/` 忽略）；`*.apk` 是给"有人把 APK 放仓库根目录"兜底。

## 5. README 模板对照

你的 README「Features」里 6 条有 4 条属 DSHBox（可视化启停、日志面板、插件管理、三模式切换）。本仓库 README 已按**原生控制台**写实：连接、能力表、只读投影、写路径、降级。**不要把做不到的功能写进 Features**——这是本仓库的文档纪律（constitution §三）。

## 6. 分支与发布

| 项 | 建议 | 现状 |
| --- | --- | --- |
| 分支 | `main`（稳定）+ `dev`（日常）+ `feat/*` | 目前本地单线，推到 GitHub 后启用 |
| 版本号 | `v0.x.x`，早期标 beta | `versionName` 跟着里程碑：0.3.0 → 0.4.0 |
| Tag | 打 `v0.4.0` 触发 Release | `.github/workflows/release.yml` 已按 tag 触发 |
| Release 附件 | APK + SHA256 | 已实现；`rootfs.tar.gz` 属 DSHBox，不做 |
| Issue 模板 | Bug / Feature 两类 | 已有 3 类：`bug_report`、`feature_request`、`decision`（多一个决策模板，用于 OPEN-QUESTIONS 的拍板记录） |

## 7. 版权与合规

- 本仓库**不打包 DSH 源码**，只调用其服务；App 代码是独立实现。
- 许可：本仓库暂未声明（Q6）；一旦公开建议 MIT，并保留"仅是 DSH 的移动端控制台"的定位声明。
- `docs/licenses.md` 维护第三方依赖与素材来源；引入 Gecko/DSHBox 相关内容前必须先做 GPL 评估（D9b）。

## 8. 首次推送清单（等你做）

1. 建空仓库（private，名字按 Q15）。
2. 细粒度 PAT → `/sdcard/dsh/.secrets/github-token`；`owner/repo` → `/sdcard/dsh/.secrets/github-repo`。
3. 回「推」→ `node tools/push-to-github.mjs "feat: v0.4 multi-host"`。
4. 看 Actions：`ci` 先跑契约与单测，再出 debug APK artifact。
5. 打 tag `v0.4.0` → `release` 工作流出包（未配签名 Secrets 时是 debug 签名，标注 `debugsigned`）。
