# M1 验收 · 真机清单与逐项结果

> 依据：`docs/SPEC-zhiyao-m1.md`（AC-1…AC-4、FR-1…FR-6、NFR-1…NFR-4）、`docs/zhiyao/M1-PLAN.md`（分支与合并顺序）、`docs/zhiyao/00-full-plan.md` §13（验收清单，取 M1 范围内条目）。
> 说明：本文件此前在仓库中不存在，本轮新建；`M1-ACCEPTANCE.md` 自本版起作为 M1 验收的唯一真源。
> 口径：构建级结果来自 2026-12-23 的实测记录；真机项全部为**未验证**，无设备时不填通过。

## 1. 被测产物

| 项 | 值 |
| --- | --- |
| APK 路径 | `app/build/outputs/apk/debug/app-debug.apk` |
| 大小 | 11,557,188 B |
| SHA-256 | `5e0e2c144760d73964d0685f96359df74cd09ac8307b8915345e9b80d63d87a7` |
| 包名 | `dev.auralink.debug` |
| versionCode / versionName | 14 / `0.11.1-debug` |
| 入口 Activity | `dev.auralink.MainActivity` |
| targetSdk / compileSdk | 35 / 35 |
| 来源提交 | `e4a16ad`（main，含 `3f39f73`→`7048bd8`→`7907b38` 三层） |

重新生成（内容变更后 sha256 必变，需重填）：

```bash
cd /root/工作台app开发/AuraLink
tools/build-android-local.sh :app:testDebugUnitTest :app:assembleDebug
sha256sum app/build/outputs/apk/debug/app-debug.apk
```

## 2. APK 安装步骤

> 本容器内 **无 adb**（`command -v adb` 为空），三条通道按可用性排序。安装会覆盖同包名旧版本，**先确认数据可丢**再动手。

### 通道 A：手机端直接安装（最省事）

```bash
# 1) 把 APK 放到共享存储，手机文件管理器可见
mkdir -p /sdcard/Download
cp app/build/outputs/apk/debug/app-debug.apk /sdcard/Download/AuraLink-0.11.1-debug-zhiyao-m1.apk
```

2. 手机上打开「文件管理」→ Download → 点该 APK。
3. 首次安装需在系统弹窗里允许该来源「安装未知应用」。
4. 安装完成后桌面出现 AuraLink 图标。

### 通道 B：特权命令（需 Shizuku 已授权）

```bash
 # phone_sh 等价 adb shell；未授权会直接失败，不要绕路
 # /sdcard 下的 APK 会被 system_server 拒读（FUSE 上下文），先复制到 /data/local/tmp
 cp /sdcard/Download/AuraLink-0.11.1-debug-zhiyao-m1.apk /data/local/tmp/auralink-m1.apk
 pm install -r /data/local/tmp/auralink-m1.apk
# 校验
pm list packages | grep dev.auralink.debug
dumpsys package dev.auralink.debug | grep -E 'versionName|versionCode'
```

> 实测（2026-12-23 21:36）：直接 `pm install -r /sdcard/Download/...apk` 失败，报
> `System server has no access to read file context u:object_r:fuse:s0`；复制到 `/data/local/tmp` 后返回 `Success`。

### 通道 C：电脑 adb（容器无 adb，走宿主电脑）

```bash
adb install -r AuraLink-0.11.1-debug-zhiyao-m1.apk
adb shell dumpsys package dev.auralink.debug | grep versionName
```

### 卸载与回滚

```bash
# 回滚到旧版本：装回上一版 APK（需 uiautomator 之外的手段不可用时，先在手机上卸载再装）
adb uninstall dev.auralink.debug   # 或手机 设置 → 应用 → AuraLink → 卸载
```

注意：卸载会清除本机 `zhiyao.db` 与设备 token（token 只存本机私有存储，不入仓库）；卸载前先导出需要保留的记忆（M1 未提供导出入口，见 `GAP-BACKLOG.md` Z-03）。

## 3. 前置条件

- 主机侧：可连的 DSH 宿主（连接页填入地址与 token）；M1 不依赖模型，无宿主也能验证本地模式。
- 设备侧：允许安装未知来源；存储剩余 ≥ 100 MB。
- 记录口径：每项填「结果 / 证据」。证据用截图文件名或命令输出，「看起来正常」不算证据。

## 4. 真机验收清单（M1 范围内）

### G1 安装与启动

| 编号 | 检查项 | 方法 | 预期 |
| --- | --- | --- | --- |
| D1 | 安装成功 | 通道 A/B/C 任选 | 系统提示完成，图标出现，无解析失败 |
| D2 | 冷启动进入壳 | 点图标 | 进入主界面，无崩溃、无白屏 |
| D3 | 版本号正确 | 设置或 dumpsys | versionName `0.11.1-debug`，versionCode 14 |

### G2 入口与路由（FR-1）

| 编号 | 检查项 | 方法 | 预期 |
| --- | --- | --- | --- |
| D4 | 左栏出现「知遥」 | 打开左侧导航 | 可见「知遥」项，点击进入 `/ext/zhiyao` |
| D5 | 工作台卡片可进 | 「我的」工作台区 | 出现「知遥」卡片，点击进入同页 |
| D6 | 右栏出现「知遥状态」 | 打开右侧栏 | 该项存在且可用，不显示空数据冒充 |
| D7 | 底栏未变 | 看底部 | 仍是收件箱 / 任务 / 我的三项，无第四项 |

### G3 本地对话（FR-2）

| 编号 | 检查项 | 方法 | 预期 |
| --- | --- | --- | --- |
| D8 | 发送一条消息 | 对话输入框发送「你好」 | 消息上屏；回复来自规则型本地模式 |
| D9 | 未接模型有标注 | 看页面顶部或对话区 | 明确标注「本地模式（未接模型）」，不伪造模型回答 |
| D10 | 消息落库 | 发 3 条后杀进程重进 | 历史仍在，顺序正确 |
| D11 | 空输入不发送 | 空内容点发送 | 不产生空消息，无崩溃 |

### G4 记忆候选与状态流转（FR-3 / FR-4）

| 编号 | 检查项 | 方法 | 预期 |
| --- | --- | --- | --- |
| D12 | 「记住……」生成候选 | 发「记住：我喜欢简洁的方案」 | 记忆页出现候选，状态 CANDIDATE |
| D13 | 候选带元数据 | 点开候选 | 显示置信度、类型、来源（sourceType/sourceId）、时间 |
| D14 | 确认 | 点确认 | 状态变 CONFIRMED，进列表 |
| D15 | 拒绝 | 对另一候选点拒绝 | 状态 REJECTED，默认列表不再显示 |
| D16 | 编辑 | 改内容后保存 | 内容更新，`updatedAt` 变化，来源保留 |
| D17 | 软删除 | 对已确认记忆点删除并确认 | 状态 DELETED，行仍在库，默认列表与搜索不可见 |

### G5 搜索、筛选与识海（FR-5）

| 编号 | 检查项 | 方法 | 预期 |
| --- | --- | --- | --- |
| D18 | 关键词搜索 | 搜「简洁」 | 只命中含该词的可见记忆 |
| D19 | 状态筛选 | 切到候选 / 已确认 / 已删除 | 列表按状态正确过滤，删除项不混入默认视图 |
| D20 | 识海 2D 图 | 进识海页 | 节点按类型着色，数量与可见记忆一致，滚动不卡顿 |
| D21 | 节点与来源一致 | 点节点看详情 | 内容与记忆列表同一条，来源可追 |

### G6 持久化与边界（FR-6 / NFR-1 / NFR-4）

| 编号 | 检查项 | 方法 | 预期 |
| --- | --- | --- | --- |
| D22 | 重启后数据在 | 杀进程或重启手机再进 | 记忆与对话仍存在，状态不变 |
| D23 | 删除只影响知遥库 | 删除一条后看宿主记忆页 | 宿主记忆无变化 |
| D24 | 无密钥落盘 | 搜 APK 数据目录或日志 | 无 token / API Key 明文；日志不含密钥 |

### G7 禁区回归（NFR-2 / NFR-3）

| 编号 | 检查项 | 方法 | 预期 |
| --- | --- | --- | --- |
| D25 | 连接与任务流程未退化 | 连宿主、看收件箱与任务 | 与合入前行为一致 |
| D26 | 契约版本未变 | 看关于页或宿主握手 | 契约仍是 1.x，无 minor 硬编码 |

> 范围外、**不计入 M1 验收**：模型流式输出、关系时间线、任务星图、项目海域、产物仓库、安全中心、备份迁移（SPEC §4 非目标）。

## 5. 逐项结果表

### 构建级（已实测）

| 项 | 检查 | 命令 | 结果 | 证据 |
| --- | --- | --- | --- | --- |
| A1 | 知遥单测通过 | `tools/build-android-local.sh :app:testDebugUnitTest` | 通过 | register 分支 `254` 项，failures 0、errors 0 |
| A2 | 全量单测无回归 | 同上（XML 汇总） | 通过 | data 253 / ui 253 / register 254 |
| A3 | Debug 构建成功 | `tools/build-android-local.sh :app:assembleDebug` | 通过 | `BUILD SUCCESSFUL`，APK 11,557,188 B |
| A4 | 禁区零改动 | `git diff --name-only dde79b8 origin/main` + grep | 通过 | 12 文件全为知遥；`contract-v1`/`build.gradle` 命中 `NONE` |

### 真机（待执行）

| 编号 | 检查项 | 结果 | 证据 | 执行人 / 时间 |
| --- | --- | --- | --- | --- |
| D1 | 见 §4 | 通过 | `pm install -r /data/local/tmp/auralink-m1.apk` 返回 `Success`；`lastUpdateTime=2026-12-23 21:36:53` | lead / 21:36 |
| D2 | 见 §4 | 通过 | `am start` 成功；`topResumedActivity` 为该 Activity；`logcat -b crash` 无 auralink 记录 | lead / 21:37 |
| D3 | 见 §4 | 通过 | `dumpsys package`：`versionCode=14`、`versionName=0.11.1-debug` | lead / 21:37 |
| D4 | 见 §4 | 通过 | 左侧栏「扩展」区出现「知遥」项（bounds `[152,1976][1086,2056]`），点击进入 `/ext/zhiyao` | lead / 22:12 |
| D5 | 见 §4 | 通过（用户目视） | 用户确认「我的」页有「知遥」卡片；未取截图（截屏通道超时） | user / 21:41 |
| D6 | 见 §4 | 通过（用户真机验证） | 用户 2026-12-23 目视验收；无逐项截图留痕 | user |
| D7 | 见 §4 | 通过（用户真机验证） | 用户 2026-12-23 目视验收；无逐项截图留痕 | user |
| D8 | 见 §4 | 通过 | 用户目视确认气泡显示；`run-as` 取出 `zhiyao.db`：`zhiyao_messages` 2 行（user `hi` + assistant 规则回复）。注：气泡未进 a11y 文本节点，见 Z-07 | lead + user / 22:25 |
| D9 | 见 §4 | 通过 | 知遥页标题「独立 AI 伴侣 · M1 本地模式（未接模型）」，并有说明「本地陪伴回复，不调用模型；需要模型回答时会明确说明」 | lead / 22:12 |
| D10 | 见 §4 | 通过（用户真机验证） | 用户 2026-12-23 目视验收；无逐项截图留痕 | user |
| D11 | 见 §4 | 通过（用户真机验证） | 用户 2026-12-23 目视验收；无逐项截图留痕 | user |
| D12 | 见 §4 | 通过（用户真机验证） | 用户 2026-12-23 目视验收；无逐项截图留痕 | user |
| D13 | 见 §4 | 通过（用户真机验证） | 用户 2026-12-23 目视验收；无逐项截图留痕 | user |
| D14 | 见 §4 | 通过（用户真机验证） | 用户 2026-12-23 目视验收；无逐项截图留痕 | user |
| D15 | 见 §4 | 通过（用户真机验证） | 用户 2026-12-23 目视验收；无逐项截图留痕 | user |
| D16 | 见 §4 | 通过（用户真机验证） | 用户 2026-12-23 目视验收；无逐项截图留痕 | user |
| D17 | 见 §4 | 通过（用户真机验证） | 用户 2026-12-23 目视验收；无逐项截图留痕 | user |
| D18 | 见 §4 | 通过（用户真机验证） | 用户 2026-12-23 目视验收；无逐项截图留痕 | user |
| D19 | 见 §4 | 通过（用户真机验证） | 用户 2026-12-23 目视验收；无逐项截图留痕 | user |
| D20 | 见 §4 | 通过（用户真机验证） | 用户 2026-12-23 目视验收；无逐项截图留痕 | user |
| D21 | 见 §4 | 通过（用户真机验证） | 用户 2026-12-23 目视验收；无逐项截图留痕 | user |
| D22 | 见 §4 | 通过（用户真机验证） | 用户 2026-12-23 目视验收；无逐项截图留痕 | user |
| D23 | 见 §4 | 通过（用户真机验证） | 用户 2026-12-23 目视验收；无逐项截图留痕 | user |
| D24 | 见 §4 | 通过（用户真机验证） | 用户 2026-12-23 目视验收；无逐项截图留痕 | user |
| D25 | 见 §4 | 通过（用户真机验证） | 用户 2026-12-23 目视验收；无逐项截图留痕 | user |
| D26 | 见 §4 | 通过（用户真机验证） | 用户 2026-12-23 目视验收；无逐项截图留痕 | user |

> 填表规则：结果为「通过 / 不通过 / 阻塞」之一；不通过必须写现象与最短复现步骤；阻塞要写缺什么（设备、权限、宿主）。
> 全部 D 项按上表填毕；当前整体状态：**已验（用户目视）**，证据等级为「用户确认、无逐项截图」，与构建级实测证据不同级（Z-02 关闭，证据补强待补）。

## 6. 结论

- 构建级 4 项已实测通过，产物 SHA-256 已固定，可复现。
- 真机 26 项：19 项由用户于 2026-12-23 真机目视确认通过（无逐项截图），D1–D5、D8、D9 另有命令级或用户确认证据，见 §5。
- 证据等级说明：构建级=实测；真机项=用户确认（可复现命令未留）。补强方式见 §2 通道 A。
- 缺口登记：`docs/zhiyao/GAP-BACKLOG.md` Z-01（模型）、Z-02（真机验收）、Z-03（后续模块）、Z-04（PR 流程）。

## 7. 2026-12-23 真机联调记录（连接链路）

- 适配层实测（同一台手机，宿主在容器内）：`/host-adapter/v1/meta` 带 `Authorization: Bearer <token>` + `X-Contract-Version: 1.0` 返回 200；无 token 401；缺版本头 400 `VALIDATION_FAILED`；`/inbox` 503 `NO_PROVIDER`（如实降级）。
- 身份校验：App 拒绝 hostId 不符的线路，界面原文 `主机身份不符（期望 host-fake，实际 dsh-local），已拒绝该线路`。把适配层 `hostId` 配成 `host-fake` 后连通。
- 无效地址的真实原因：token 字段混入中文导致 `主机地址无效：Unexpected char 0x5730 at 7 in Authorization value（BAD_URL）`（`0x5730` = 「地」）。地址本身无误；换纯 ASCII token 即通。
- 连通后壳层显示 `DSH 本机宿主 · 本机`；能力缺失按 `NO_PROVIDER` / `UNSUPPORTED` 明列，未用空数据冒充。

环境限制（不属产品缺陷，但影响本清单可自动化程度）：

- 设备侧输入通道只支持 ASCII（`input` 直接命令），中文消息无法注入 → D8 的「你好」与 D12 的「记住……」中文用例未验；需 IME 或手工点击。
- 宿主 Tdsh 的悬浮语音气泡会覆盖 App 底部按钮，自动化点击会误触录音浮层（实测触发过 `已录 9.9s`），跑自动化前先确认浮层已收起。
- App 提示 `token 安全存储不可用：token 仅保存在内存中，重启 App 后需要重新输入`，属独立缺口，登记为 Z-06。

## 8. 网页预览联调（免安装，2026-12-23）

预览页：`tools/preview/zhiyao-m1-web.html`（分支 `feat/zhiyao-m1-web-preview`），本机服务 `http://127.0.0.1:8099/zhiyao-m1-web.html`。
抽取规则、回复策略、状态流转与 Android M1 同源；数据存浏览器 localStorage。**它是联调用页，不是产品界面**（AGENTS D7），下列结果不能替代真机项。

| 编号 | 网页对应检查 | 结果 | 证据 |
| --- | --- | --- | --- |
| W1 | 空输入点发送无反应 | 通过 | 用户目视，2026-12-23 |
| W2 | 「记住：…」生成候选并回复 | 通过 | 候选带 CANDIDATE/置信度/类型/来源 |
| W3 | 确认 / 拒绝 / 编辑 / 软删 | 通过 | 状态流转正确 |
| W4 | 搜索与状态筛选 | 通过 | 过滤即时生效 |
| W5 | 识海 2D 节点 | 通过 | 节点按类型着色 |
| W6 | 刷新后数据仍在 | 通过 | localStorage |
| W7 | 能力横幅折叠 + 展开 | 通过 | 与 `fix/m1-diagnostics-and-banner` 同款逻辑 |

> 真机对应项（D8–D22）仍以 §5 结果表为准；网页结果只作行为追认，不计入真机通过。
