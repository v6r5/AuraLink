# ADR 0010 · 记忆写入路径（MEM-004/006/007 前置设计）

- 状态：Proposed（待用户确认后实现）
- 日期：2026-12-23
- 关联：`docs/GAP-vs-page-spec.md`（MEM-004/006/007 D 类）、`docs/CONTRACT-MINOR-PROPOSAL-v1.1.md`

## 背景

规格要求记忆可编辑/合并/导入/生命周期策略（MEM-004/006/007）。但记忆是**多源共享的主数据**（dsh-prime-memory / dsh-memory 等下游），App 不建第二库。写路径风险高：误改/误删不可逆、跨实例冲突、密钥与正文易泄露。故先立 ADR，获批后才写代码。

## 决策

1. **只经宿主写**：App 不直接改下游存储；新增适配层端点，宿主负责落库与审计。App 不做本地乐观改。
2. **端点（契约 minor，只增）**：
   - `PUT /memories/{id}`：body `{content, type?, tags?, expectedVersion}` + `Idempotency-Key`；版本不匹配→409 `VERSION_CONFLICT`（返回远端版本供合并）。
   - `POST /memories/{id}/merge`：body `{absorbIds[], expectedVersion}`，合并后原条目退场可恢复。
   - `POST /memories/import`：body `{records[], scope}`，幂等键 + 逐条去重键，返回 written/skipped。
   - `GET/PUT /memory-policies`：生命周期策略（只读先、写后置）。
3. **安全**：写操作需 `write` 作用域 token；二次确认；`expectedVersion` 乐观锁；全部写落宿主审计链；正文/凭据不入日志与诊断包；删除/合并软删可恢复。
4. **降级**：无 memory 写 provider → 503 `CAPABILITY_UNAVAILABLE` + `reason:NO_PROVIDER`；App 编辑入口置灰并注明原因，不本地假成功。
5. **离线**：写请求可入 outbox，幂等键重放；冲突不自动覆盖，UI 提示「远端已变，选择合并/覆盖/取消」。

## 影响与回退

- 契约新增 4 组端点（minor），需二次签核后才并入基线（同 v1.1 流程）。
- App 侧新增编辑/导入/策略页与 VM 写方法，均在能力门禁后。
- 回退：端点未启用即 503，App 入口置灰；软删可恢复；契约 minor 只增，可回退到旧行为。

## 待用户确认

- 是否批准按上述设计实现记忆写（含 4 组新端点）？
- 合并冲突默认策略：**默认不覆盖、由用户选择**（推荐）。
- 是否允许 App 端直接触发删除（软删），还是仅标记建议删除交宿主？
