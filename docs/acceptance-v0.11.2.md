# Acceptance v0.11.2（模型 / 线路 / 用量只读投影）

> 2026-12-23 · 本地容器验证。真机界面未验，如实标注。

## 1. 命令与结果（本轮实跑）

| 命令 | 结果 |
| --- | --- |
| `tools/build-android-local.sh :app:testDebugUnitTest :app:assembleDebug` | **BUILD SUCCESSFUL in 13s** |
| JVM 单测 | **153/153，failures=0**（含 `ModelsProjectionTest` 5 条） |
| `node --test contract-v1/tests/contract.test.mjs` | **24/24 pass** |
| `node --test contract-v1/tests/manifest.test.mjs` | **15/15 pass** |
| `node --test adapters/auralink-host-adapter/test/*.test.mjs` | **41/41 pass**（35 既有 + `models.test.mjs` 6 条） |
| `(cd backend && node --test test/*.test.mjs)` | **66/66 pass** |

## 2. AC 对照

| AC | 状态 | 证据 |
| --- | --- | --- |
| AC-1 未注入 provider → 三端点 503 + meta unavailable | 通过 | `models.test.mjs`「未注入 provider：三个新端点 503 NO_PROVIDER，能力表标不可用」 |
| AC-2 注入后归一化 + 能力 ready | 通过 | `models.test.mjs`「注入后：/providers 与 /models 返回归一化 items，能力表 ready」 |
| AC-3 usage 只回给到的字段；全空 502 | 通过 | `models.test.mjs`「注入后：/usage 只回宿主给到的字段，不全给就判非法」 |
| AC-4 GET 缺 scope → 400 SCOPE_NOT_DECLARED | 通过 | `models.test.mjs`「model-selection：GET 缺 scope → 400 SCOPE_NOT_DECLARED」 |
| AC-5 PUT 缺键/缺版本被拦；成功可重放 | 通过 | `models.test.mjs`「model-selection：PUT 缺幂等键/expectedVersion 被拦，正常写入可重放」（断言 `calls === 1` 且 `idempotency-replayed: true`） |
| AC-6 VERSION_CONFLICT → 409 | 通过 | `models.test.mjs`「model-selection：provider 报 VERSION_CONFLICT → 409 CONFLICT」 |
| AC-7 App 解析边界 | 通过 | `ModelsProjectionTest` 5 条（无 name 丢弃 / 无 id 不当作模型 / usage 缺字段 null / selection 字段 / 空 items 空列表） |
| AC-8 不回归 | 通过 | 见 §1 |
| AC-9 真机展示 | **未验证** | 需真机；容器无法模拟屏宽 |

## 3. 未验证 / 已知边界

- 真机渲染：「我的」→「模型与用量」卡片的实际排版、窄屏滚动。
- `PUT /model-selection` 的 App 写入口未实现（需宿主声明 scope）；适配层侧已完整实现并有测试。
- `usage` 字段级 `partial` 未做逐字段提示（当前要求三端点全成功）。

## 4. 复跑命令

```bash
tools/build-android-local.sh :app:testDebugUnitTest :app:assembleDebug
node --test contract-v1/tests/contract.test.mjs
node --test contract-v1/tests/manifest.test.mjs
node --test adapters/auralink-host-adapter/test/*.test.mjs
(cd backend && node --test test/*.test.mjs)
```
