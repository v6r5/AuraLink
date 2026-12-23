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

- 已在 `feature/zhiyao-m1` 完成 A/B/C/D 的可编译纵切；单测与 assembleDebug 通过。
- PR 阻塞：本机无 `gh`/GitHub 凭据，远端为 `v6r5/AuraLink`，不能推送或开 PR。
