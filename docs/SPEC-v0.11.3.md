# SPEC-v0.11.3 外部应用入口（引导安装）

> 状态：已实现（代码随 v0.11.3 未发版构建一并验证）。ADR：`docs/adr/0009-external-apk-guide-install.md`。

## 1. 背景与边界

为指定外部应用（`com.hentaipark.hentai_park`）提供「发现→下载→校验→交系统安装器」的引导入口。**只做引导**：不打包、不静默安装、不读对方数据、不注入任何凭据。发布清单 `assets/park-release.json` **不内置**：无真实发布信息时显示「未配置清单」，不伪造 URL。

## 2. 功能需求

- FR-1 状态四态：未安装 / 已安装(版本+大小) / 下载中(%) / 安装中 / 失败(code)。
- FR-2 安装流程顺序固定：**白名单→空间预检(≥2×APK)→下载(边写边算 SHA-256)→摘要校验→交系统安装器**；任一步失败删临时文件并回细分错误码。
- FR-3 未知来源未授权：先弹系统「安装未知应用」授权页，授权后返回重试。
- FR-4 打开/卸载：打开用 `getLaunchIntentForPackage`；卸载只发 `ACTION_DELETE` 交系统卸载器，且二次确认。
- FR-5 状态只来自真实 `PackageManager` 探测，不乐观标记已安装。

## 3. 非功能 / 安全

- NFR-1 下载地址白名单：仅 `https://github.com/.../releases/download/...`。
- NFR-2 摘要：`sha256` 长度必须 64 且不等；不通过即删文件报 `CHECKSUM_MISMATCH`。
- NFR-3 FileProvider 仅暴露 `cache/park/`，临时读权限交系统安装器；`allowBackup=false` 不变。
- NFR-4 纯逻辑层 `ParkApps.kt` 不 import `android.*`，可 JVM 单测。

## 4. 验收映射

见 `docs/acceptance-v0.11.3.md`。
