# 第三方依赖与许可清单

> 新增依赖必须登记；不引入 AGPL 代码。

| 依赖 | 版本 | 许可 | 用途 |
| --- | --- | --- | --- |
| Kotlin / kotlinx-coroutines | 2.0.21 / 1.9.0 | Apache-2.0 | 语言与协程 |
| AndroidX（compose、activity、lifecycle、core） | BOM 2024.10.01 等 | Apache-2.0 | 原生界面与生命周期 |
| OkHttp | 4.12.0 | Apache-2.0 | HTTP 客户端 |
| org.json (仅测试) | 20240303 | Public Domain | JVM 单测 JSON |
| JUnit (仅测试) | 4.13.2 | EPL-1.0 | 单元测试 |
| MockWebServer (仅测试) | 4.12.0 | Apache-2.0 | 网络单测 |

## 参考项目

- tdsh（MIT）：只借鉴容器装配与自检习惯，本仓库暂未复用其代码。
- dsh-Go（AGPL-3.0）：只读其公开架构文档，不引用代码。
- dshbox（GPL-3.0）：仅公开参照，不引用代码。
