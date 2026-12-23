# 知遥缺口台账

编号用 `Z-NN`，与宿主侧 [GAP-BACKLOG](../../GAP-BACKLOG.md) 的 `G-NN` 分属两个域，不复用编号。
只追加新号，不改旧号。

| 编号 | 缺口 | 现状 | 解除条件 |
| --- | --- | --- | --- |
| Z-01 | 真实模型调用与流式输出 | 未实现；对话走本地规则型回复，界面标注「本地模式（未接模型）」 | 有模型接入方案与宿主密钥通道后实现并复验 |
| Z-02 | 真机安装与交互验收 | 未验证；仅构建级验证（APK 可产出） | 在可用设备上安装并走一遍对话→候选→确认→删除 |
| Z-03 | 关系时间线、任务星图、项目海域、产物仓库、安全中心、备份迁移 | 未实现（M1.7–M1.13） | 按 00-full-plan 顺序进入 M2 前逐项立 SPEC |
| Z-04 | PR 评审流程 | 无 PR 写权限，改动以 fast-forward 直接合入 `main`，无 PR 记录 | 凭据具备 PR 权限后补走 PR |
| Z-08 | 今日任务无截止时间字段 | M1.8 今日同行只能按宿主 `TaskSummary.status` 过滤未结束项、按 `updatedAt` 倒序，无法按截止日筛选 | 契约新增任务截止时间字段后补筛选 |
| Z-07 | 对话气泡未暴露无障碍文本 | 已修：气泡加 `Modifier.semantics { contentDescription = "我：/知遥：" + 正文 }`（`cfa7826`，分支 `fix/zhiyao-integration-v2`）；单测 254 通过、构建成功，真机 `uiautomator` 树复验未做 | 真机复跑 D8、D11 能在树中取到消息文本即关闭 |
| Z-06 | 设备 token 安全存储不可用 | 根因已定位：`vault.seal 失败：InvalidAlgorithmParameterException: Caller-provided IV not permitted` —— Keystore 密钥要求随机 IV，而 `TokenCipher.encrypt` 自带 IV。已修：加密改由底层生成 IV 并随密文保存（`fix/token-iv`，密文格式 `enc:v1:` 不变）；单测 254 通过、构建成功 | 真机连接一次 → 库内 `hosts.token` 前缀 `enc:v1:` 即关闭 |
| Z-05 | 旧分支清理 | `feature/zhiyao-m1-data`/`-ui`/`-register`/`feature/zhiyao-m1` 与三条 clean 分支并存 | 确认历史无需追溯后删除旧分支（需 owner 授权） |
| Z-09 | 主线无任务看板 | `docs/zhiyao/TASK-BOARD.md` 只存在于 `docs/zhiyao-rules-v2` 分支，主线无看板，`RULES.md` 第 8 条无据可依 | doc 分支看板合入主线，或在主线重建看板 |
| Z-10 | 需求台账、任务树与 CHANGELOG 回填滞后 | `REQUIREMENTS-LEDGER.md`、`APP-TEAM-TASK-TREE.md` 在仓库外（工作区根），仓库内无对应文件；`CHANGELOG.md` 此前停在增量16 | 明确归属后迁入仓库，按里程碑回填 |
