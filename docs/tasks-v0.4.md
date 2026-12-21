# Tasks v0.4（多主机 + 本地留痕）

- [x] T1 SPEC-v0.4 / plan（FR-1…FR-6、AC-1…AC-5）
- [x] T2 `LocalDb`：`hosts` / `audit` / `outbox` / `meta` 四表 + 索引 + `prune()`（A22）
- [x] T3 `HostStore`：多主机 API（`hosts/activate/markSeen/audit`）+ 旧 SharedPreferences 迁移 + 候选写队列 API
- [x] T4 ViewModel：`UiState.hosts`、`switchHost(id)`、连接成功/失败写审计与状态
- [x] T5 UI：「我的」Tab 主机列表 + `HostRow`（当前标记 / 状态 / 切换）
- [x] T6 版本升到 0.4.0（versionCode 4），本地构建通过并产出 APK
- [ ] T7 真机验收 AC-1…AC-4（等 Shizuku/白名单或用户手动安装）
- [ ] T8 多主机自动切换（按网络标签）与通知分源（G-20 后半 / G-22）
- [ ] T9 Keystore 迁移（G-24）
