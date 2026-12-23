# 知遥 M1 任务依赖与并行计划

## 1. 依赖图

```text
M1-A 数据/规则层（串行）
  ├─ M1-B 对话 + 记忆页 + 识海（依赖 A）
  └─ M1-C 模块注册 + 扩展路由（依赖 B 的页面可编译）
         └─ M1-D 单测 + assembleDebug（依赖 B、C）
```

数据库、契约、路由、公共文件、模型调用串行；本轮不做模型调用。

## 2. 并行分支与文件范围

| 分支 | 任务 | 允许改动的文件 | 依赖 |
| --- | --- | --- | --- |
| `feature/zhiyao-m1-data` | M1-A 模型、抽取、仓库、SQLite | `app/src/main/java/dev/auralink/zhiyao/ZhiyaoModels.kt`、`ZhiyaoExtractor.kt`、`ZhiyaoCompanion.kt`、`ZhiyaoRepository.kt`、`ZhiyaoStore.kt`、`ZhiyaoConversationService.kt` | 无 |
| `feature/zhiyao-m1-ui` | M1-B 对话/记忆/识海页面 | `app/src/main/java/dev/auralink/ui/zhiyao/ZhiyaoScreen.kt` | M1-A |
| `feature/zhiyao-m1-register` | M1-C 模块注册与扩展分发 | `app/src/main/java/dev/auralink/ui/AppFeatures.kt`、`app/src/main/java/dev/auralink/ui/HomeScreen.kt`（仅新增 import 与 zhiyao 分支） | M1-B |
| `feature/zhiyao-m1-tests` | M1-D 测试与构建 | `app/src/test/java/dev/auralink/zhiyao/ZhiyaoM1Test.kt`、`app/src/test/java/dev/auralink/ui/PetDomainTest.kt`（仅同步注册表断言） | M1-B/C |

并发上限 2–3：M1-B 与 M1-C 可并行，但 M1-C 需要 M1-B 的 `ZhiyaoScreen` 才能编译，因此实际按 B → C 串行；数据层 A 先完成。

## 3. 测试与构建命令

```bash
cd /root/工作台app开发/AuraLink
tools/build-android-local.sh :app:testDebugUnitTest
tools/build-android-local.sh :app:assembleDebug
```

## 4. 合并顺序

1. M1-A 数据/规则层
2. M1-B 页面
3. M1-C 注册与分发
4. M1-D 测试与构建（随各分支一起验证，最终全量复跑）

每个分支单独 commit；未获 GitHub 写权限前不推送、不创建 PR，禁止带红合并。

## 5. 本轮落地状态

- 2026-12-23 以 `origin/main`（`dde79b8`）为基线重建三条 clean 分支，逐层 cherry-pick，逐支双绿后按 fast-forward 合入 `main`：`3f39f73` data → `7048bd8` ui → `7907b38` register，`main` 末位提交 `7907b38`。
- 验证（各分支合入前跑）：`:app:testDebugUnitTest` data 253 / ui 253 / register 254 项，failures 0、errors 0；`:app:assembleDebug` BUILD SUCCESSFUL，APK 11,557,188 B。合入后 `main` 与 `7907b38` tree 哈希一致，构建 UP-TO-DATE。
- 变更面：12 个文件（3 改 9 增），未触 `contract-v1/`、`build.gradle.kts`、版本号与底部导航。
- 未做：真机安装验证；真实模型调用与流式输出；M1.7–M1.13 模块。缺口登记见 [GAP-BACKLOG.md](GAP-BACKLOG.md)。
- 历史分支 `feature/zhiyao-m1-data`、`-ui`、`-register`、`feature/zhiyao-m1` 保留未删，仅作历史。
- 2026-12-24 增补：M1.7 `b7b7dfc`（关系数据层）、M1.8 `a8ca3a7`（今日同行）已合入 `main`；M1.9 `dd1d96b`（任务星图）在 `feature/zhiyao-m1.9-starmap`，门禁 `:app:testDebugUnitTest` 274 项 0 失败、`:app:assembleDebug` 成功，待授权后合入。
- 2026-12-24 增补：`docs/zhiyao/TASK-BOARD.md` 只在 `docs/zhiyao-rules-v2`，主线无看板（GAP Z-09）；需求台账与任务树在仓库外（GAP Z-10）。

