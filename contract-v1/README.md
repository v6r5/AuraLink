# 宿主适配契约 v1（副本）

本目录是 `host-adapter-contract.v1.json`、契约测试与假宿主的仓库内副本，供 CI 与客户端实现对齐。

- 契约版本：1.0（frozen 2026-12-21）
- 测试：`node --test contract-v1/tests/contract.test.mjs`（21 条）
- **不要直接手改 JSON**；改契约必须走版本规则（见 `docs/constitution.md` §四）。
- 原 `codeOfRecord` 指向的 `/sdcard/dsh/host-adapter-api-contract.md` 目前缺失，待恢复；本目录的 JSON 为当前可执行真源。
