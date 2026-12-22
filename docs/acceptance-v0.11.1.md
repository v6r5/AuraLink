# Acceptance v0.11.1（多线路候选：一主机多地址 + 探测择优）

> 2026-12-22 · 本地（容器）验证；真机界面/迁移验收前一律写「未验证」，不伪造。
> 依据：`docs/SPEC-v0.11.1.md`（AC-1…AC-10）、`docs/adr/0007-host-line-candidates.md`。

## 1. 环境与版本

| 项 | 值 |
| --- | --- |
| 版本 | `0.11.1-debug`（versionCode 14） |
| 构建 | JDK 17 / Android SDK 35 / Gradle 8.9 / Kotlin 2.0.21，aapt2 走 qemu-x86_64 包装 |
| APK | `app/build/outputs/apk/debug/app-debug.apk`，10,545,881 B，sha256 `bd9e582dda790f3d30efe6758769e68821097d9098f45715cc9d4308796b19c0` |

## 2. 验收对照

| AC | 状态 | 证据 |
| --- | --- | --- |
| AC-1 地址归一化（远程明文 http 拒绝、回环 http / https 去尾斜杠） | 通过 | `HostLinesTest` 11 条中的「远程明文 http 一律拒绝」「回环 http 与任意 https 接受并去掉尾斜杠」「rejectsPlainRemoteHttp 只对远程明文 http 为真」 |
| AC-2 线路类型推断（loopback/lan/tunnel/direct） | 通过 | `HostLinesTest.类型按地址推断`（127.0.0.1 / 192.168.* / 10.* / 172.16–31 / ts.net / 100.64–127 / 公网） |
| AC-3 探测顺序与冷却（priority → 最近成功 → 最久未试；冷却排最后且不剔除；`invalid` 不探测） | 通过 | `HostLinesTest` 三条（priority 与最近成功排序、invalid 不参与、冷却进尾并在冷却结束后回位、`candidates` 跳过已试且全部试过回退按序） |
| AC-4 状态映射（业务码优先于 HTTP 码，`HOST_MISMATCH` 不判 ok）与 `needsReason` | 通过 | `HostLinesTest.探测结果映射为线路状态` |
| AC-5 同主机同地址线路 id 稳定、不产生第二行 | 通过（逻辑） | `HostLinesTest.同一主机同一地址的线路 id 稳定且与主机无关`、`首选线路 id 由 hostId 决定，可重复回填`；`host_lines(host_id,url)` 唯一索引（真机落库待验） |
| AC-6 `/meta` 失败分类（404/405/410 → not_adapter；401/403 → unauthorized；网络 → unreachable；其它保留错误码） | 通过 | `HostProbeTest` 4 条（404 类、401/403、网络失败、契约/协议错误） |
| AC-7 主机身份校验（已记录 `serverHostId` 时必须一致；首次连接不否决） | 通过 | `HostProbeTest.已记录 hostId 时必须一致` + `probeCandidates` 在 `save()` 之前返回失败（不写数据） |
| AC-8 断连文案与换线提示（逐条列原因、非静默） | 通过 | `HostProbeTest.断连文案逐条列出已尝试线路`、`换线路提示只在有失败线路时出现` |
| AC-9 同源键（换线路换源重建内置 WebView） | 通过 | `HostUrlTest.originKeepsSchemeHostAndEffectivePort`（http:3080 / https:443 / 显式 8443 / 被拒地址仍可算键） |
| AC-10 构建与全量测试不回归 | 通过 | 见 §3 |

## 3. 构建与测试日志（本轮实跑）

| 命令 | 结果 |
| --- | --- |
| `node --test contract-v1/tests/contract.test.mjs` | **24/24 pass**（fail 0） |
| `node --test adapters/auralink-host-adapter/test/*.test.mjs` | **35/35 pass**（fail 0） |
| `(cd backend && node --test test/*.test.mjs)` | **66/66 pass**（fail 0） |
| `tools/build-android-local.sh :app:testDebugUnitTest :app:assembleDebug` | **BUILD SUCCESSFUL**（41 tasks，全部 up-to-date；`--rerun-tasks` 全量重跑亦成功） |
| `gradle :app:assembleRelease`（R8 + lintVitalRelease） | **BUILD SUCCESSFUL**（1m 19s） |

JVM 单测 **136/136（13 个测试类，failures 0）**：

| 测试类 | 条数 |
| --- | --- |
| EventFeedTest | 7 |
| HealthProbeTest | 4 |
| HostApiTest | 24 |
| **HostLinesTest（新增）** | **11** |
| **HostProbeTest（新增）** | **7** |
| HostUrlTest（含新增 origin 1 条） | 5 |
| ReadOnlyEndpointTest | 3 |
| ReadOnlyProjectionTest | 6 |
| TokenCipherTest | 5 |
| PetDomainTest | 10 |
| FeatureRegistryTest | 17 |
| RouteTest | 29 |
| TaskFiltersTest | 8 |
| **合计** | **136** |

## 4. 宿主侧冒烟（`dev-mock-host`，非假数据）

`node tools/dev-mock-host.mjs 3999` 后实测（curl）：

- `GET /host-adapter/v1/meta` + Bearer + `X-Contract-Version: 1.0` → **200**，`availability=ready`，能力表 ready；
- `GET /meta` 不带 token → **401**（与 `HostProbe.classify` 把 401 判为 `unauthorized` 一致）；
- 非适配层路径 → **404**（与 404 → `not_adapter` 判据一致）；
- 不带 `X-Contract-Version` 的请求 → **400 VALIDATION_FAILED**（契约要求，App 侧所有请求都带该头）。

## 5. 未验证 / 已知边界（需真机）

- `SQLiteOpenHelper.onUpgrade` v2→v3 的真实执行路径（`host_lines` 建表、`active_line_id` 回填、历史远程明文 http 标 `invalid`）：JVM 无 SQLite 运行时，仅代码走查，需真机覆盖安装验证（SPEC AC-6）。
- 多线路端到端：首选线路不可达 → 自动换下一条 → 顶部「已切换线路」提示；全部失败 → 断连卡片逐条原因（需真机 + 可控网络）。
- Compose 布局：窄/中/宽屏下 `/connect` 线路列表、「我的」线路表、断连卡片排版（无法在 JVM 断言）。
- 内置 WebView 同源重建（`key(HostUrl.origin())`）的可视行为需真机确认。

## 6. 复跑命令

```bash
tools/build-android-local.sh :app:testDebugUnitTest :app:assembleDebug
node --test contract-v1/tests/contract.test.mjs
node --test adapters/auralink-host-adapter/test/*.test.mjs
(cd backend && npm test)
node tools/dev-mock-host.mjs 3999 --approvals --memory --pet   # 真机 App 填 http://127.0.0.1:3999 + fake-read-token
```

## 7. 说明

- 本版**未新增依赖**、未改契约、未动适配层协议面（`HostProbe` / `HostLines` 均为纯 Kotlin）。
- 线路状态（`last_status` / `last_reason` / `last_ok_at`）只来自真实探测写入；加载中/不可用状态不显示成「空列表/成功」。