# @local/auralink-host-adapter

DSH 宿主侧插件：把 `/host-adapter/v1` 挂到 DSH webServer（`webServer.register`，`kind: prefix`，`auth: anonymous`，由适配层自己校验 Bearer token）。

实现范围见 `docs/DETAIL.md`；SDD 规格见仓库 `docs/SPEC-adapter-v0.1.md`、`docs/SPEC-adapter-v0.2.md`。

```bash
# 单元测试（只需 Node ≥ 22）
node --test adapters/auralink-host-adapter/test/*.test.mjs
```

安装：由 DSH 的插件管理安装此目录（本地目录安装会链接该目录）。安装前请先备份 profile；安装后需在插件配置里填入设备 token。
