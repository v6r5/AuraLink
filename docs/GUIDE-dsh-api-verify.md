# dsh-api 真实调用验证指引（宿主加载插件路线）

## 背景（实测结论，2026-12-23）
- 本机 DSH：`/` + token → 303（换 cookie）；`/api/*` 一元端点 → 404（未注册）；`/api/remote.mux` WS → 101/OPEN（仅流式通道）。
- 因此 App 侧要打通 dsh-api，只能让**插件在宿主内**用 `ctx.remote` 转发（无需 token）。

## 步骤
1. 打开 Tdsh → 设置 → 插件（或 DSH profile 插件目录），安装本地插件目录：
   `~/工作台app开发/AuraLink/adapters/auralink-host-adapter`
   （该包 `package.json` 已声明 DSH 插件入口；无第三方依赖。）
2. 重载/重启 DSH（插件生效）。
3. 校验插件在位：`GET http://127.0.0.1:3080/host-adapter/v1/health` 返回 200 与 `{ok:true}`。
4. 列命名空间（免 token，反射 `ctx.remote`）：
   `GET /host-adapter/v1/dsh-api/namespaces`
   - 若 503 `NO_PROVIDER`：插件未加载或 `ctx.remote` 不可用 → 回到步骤 1/2。
5. 真实调用：App「我的 → DSH API（调试）」卡，填步骤 4 返回的某个 `namespace` / `methods[i]`，args 填 `{}`，点「调用」。
   - 成功：卡片显示结果 JSON（截断 2000 字）。此时才算 **dsh-api 已接通**。
   - 失败：卡片 `不可用：<原因>`；按原因排查（404 方法不存在 / 503 provider 缺失 / 502 上游错误）。

## 验收证据要求（按仓库 AGENTS.md）
- 记录一次成功调用的：时间、namespace/method、返回前 200 字、App 截图。
- 若失败，记录错误码与对应排查结论，不写「已接通」。

## 备注
- 该路线不需要任何 token；不要把我方 token 写入仓库或聊天。
- 若宿主不提供 `ctx.remote`（旧版 DSH），`/dsh-api/namespaces` 会稳定返回 503，不会伪造清单。
