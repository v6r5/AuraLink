# Acceptance v0.11（记忆只读投影 + 宠物域 P0）

> 2026-12-22 · 本地验证；真机界面验收前写「未验证」。

| AC | 状态 | 证据 |
| --- | --- | --- |
| AC-1 适配层与假宿主三端点接线 | 通过 | `node --test adapters/auralink-host-adapter/test/*.test.mjs` → **35/35**（新增 4 条：未注入三 provider 时 meta unavailable + 三端点 503 `NO_PROVIDER`；注入后 meta ready 且不可写 + 归一化投影；provider 抛错/非法数据 → 502 `UPSTREAM_UNAVAILABLE`；插件 `ctx.get` 接线）；`node --test contract-v1/tests/contract.test.mjs` → **24/24**（新增 2 条：默认假宿主 503 + meta unavailable；注入 memory/persona/emotion 后 200 且通过外壳校验）；`backend` **66/66** 未回归 |
| AC-2 App 三端点解析与降级映射 | 通过 | `ReadOnlyProjectionTest` 6 条（memory 摘要/条目/缺 items 与空列表区分/无文本丢弃；persona 可选字段；emotion 必须来自宿主、回退键）；`ReadOnlyEndpointTest` 3 条（请求路径 `/host-adapter/v1/{memory,persona,emotion}`、Bearer/契约版本/X-Trace-Id；503 `NO_PROVIDER` → `CAPABILITY_UNAVAILABLE` + reason；unavailable 外壳不再伪装成空数据） |
| AC-3 宠物域纯逻辑 | 通过 | `PetDomainTest` 10 条（6 情绪标签 + 未知原样；记忆导出「未提供/0 条」区分且含 scope/tags 且不含 token；皮肤清单默认可选、大肥鱼 `PENDING_DECISION` 不可选 + 署名/许可/来源、未知 id 回退；pet/memory 模块注册在 ME、`defaultSubPath=house`、`pageTitles`、左栏三个宠物子路径、右栏两块、工作台两卡；扩展路由解析与标题、未注册模块 404；空注册表不占位） |
| AC-4 构建与全量测试 | 通过 | `tools/build-android-local.sh :app:testDebugUnitTest :app:assembleDebug --rerun-tasks` → BUILD SUCCESSFUL 46s；JVM **117/117**（EventFeed 7 + HealthProbe 4 + HostApi 24 + HostUrl 4 + ReadOnlyEndpoint 3 + ReadOnlyProjection 6 + TokenCipher 5 + PetDomain 10 + FeatureRegistry 17 + Route 29 + TaskFilters 8）；契约 24/24、适配层 35/35、后端 66/66；APK 10,496,729 B，sha256 `07a3631e474be9cf393c5278b4468a4005aac618d97bbcc0f2e10b5f1a10acb4`（versionCode 13 / 0.11.0-debug） |
| AC-5 `dev-mock-host --memory --pet` 演示路径 | 通过 | 本机 3998 端口启动后实测：`GET /meta` → memory/persona/emotion 均 `ready`、approvals 仍 `unavailable ["NO_PROVIDER"]`；`GET /memory` → 200「演示记忆摘要：3 条（1 条宠物域）」含 global/pet/project 三条；`GET /persona` → 200 小蓝；`GET /emotion` → 200 `calm`/0.6/演示数据 |
| AC-6 真机界面验收 | **未验证** | 需安装 0.11.0 APK 后核对：宠物小屋化身与 6 情绪色、表达/设置的置灰原因码、皮肤单选与不可选原因、记忆页 kind 筛选与导出复制、我的页两张卡片、右栏两个摘要区块、明暗主题与窄屏抽屉（本机 Shizuku/白名单不可用，未自动安装） |

## 未验证 / 已知边界

- 真机 Android 运行时（Compose 渲染、剪贴板导出、SharedPreferences 名称/皮肤持久化）未在设备上跑过，仅 JVM 单测 + 编译验证。
- 适配层 `memory/persona/emotion` provider 只在假宿主与单测里注入；真实 DSH 宿主是否有对应 provider 需宿主侧注入（未接入本机 profile）。
- 写能力（互动、表达发送、宿主侧设置保存、记忆写入）契约 v1 未提供：界面一律置灰 `UNSUPPORTED`，属设计内行为，不计为缺陷。
- 大肥鱼皮肤素材（`deepseek-standard` / `deepseek-chibi`）只登记来源与许可（savanna0425/llm-pet，ZipZipPipe/上善，CC BY-NC-SA 4.0），`PENDING_DECISION` 未内置，需用户拍板打包方式。
- 记忆导出为「生成文本 + 复制到剪贴板」，未申请存储权限（沿用 v0.10 隐私口径）。

## 复跑命令

```bash
tools/build-android-local.sh :app:testDebugUnitTest :app:assembleDebug --rerun-tasks
node --test contract-v1/tests/contract.test.mjs
node --test adapters/auralink-host-adapter/test/*.test.mjs
(cd backend && npm test)
node tools/dev-mock-host.mjs 3998 --memory --pet   # 真机 App 填 http://127.0.0.1:3998 + fake-read-token
```