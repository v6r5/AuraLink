# 验收 v0.11.3 外部应用入口

> 2026-12-22 · 依据 SPEC-v0.11.3 + ADR 0009。

| AC | 验收项 | 证据 | 结果 |
| --- | --- | --- | --- |
| AC-1 | 四态文案正确 | `ParkAppsTest.状态文案区分四态` | 通过 |
| AC-2 | 下载白名单只放行 github releases https | `ParkAppsTest.下载白名单只放行 github releases 的 https` | 通过 |
| AC-3 | SHA-256 长度不对一律不匹配 | `ParkAppsTest.sha256 长度不对一律不匹配` | 通过 |
| AC-4 | 存储预检要求 ≥2×体积 | `ParkAppsTest.存储预检要求可用空间至少两倍体积` | 通过 |
| AC-5 | ABI 按设备顺序取首个可用，不支持报 UNSUPPORTED_ABI | `ParkAppsTest.ABI 选择按设备顺序取首个可用` | 通过 |
| AC-6 | 清单解析拒绝缺字段/非法 JSON，成功保留元数据 | `ParkAppsTest.清单解析拒绝缺字段与非法 JSON`、`清单解析成功时保留 abi 元数据` | 通过 |
| AC-7 | 体积格式化对 0 与非 0 都给可读结果 | `ParkAppsTest.体积格式化对 0 与非 0 都给可读结果` | 通过 |
| AC-8 | 全量单测与构建 | JVM 161/161、`assembleDebug` BUILD SUCCESSFUL | 通过 |

**未覆盖（如实标注）**：清单缺失时「未配置清单」UI、真实 GitHub 下载、系统安装器回执、真机安装——本容器无 Shizuku 且未放真实清单，属真机验收，未取证。
