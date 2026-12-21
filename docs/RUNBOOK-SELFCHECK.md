# 排障手册：DSH 自检与兜底链

> 2026-12-21 · 适用：**App 托管的 proot 实例**（`$HOME/.dsh`）。远程宿主不适用本文，改看 `GET /health`、`GET /maintenance`。
> 原则：**优先 App 图形操作**（停止/启动/深度修复），尽量不手动 `npx` 拉起；多实例会互相打架、token 会乱。

## 一、正常状态确认（每次用之前 30 秒）

1. 打开 App 看终端输出：启动末尾有「✅ dsh 已重新就绪」+ 新链接，且没有红色 Error 阻塞。
2. 用 **App 内置页面**打开（比外部浏览器少一类认证失败）。
3. 聊天、侧边栏、插件页面是否能正常打开。
4. 工作区固定放 `/sdcard/dsh`——容器重置时这里不丢。

## 二、出问题按顺序走（成功就停）

### 一句话阶梯

| 情况 | 动作 |
| --- | --- |
| 日常 | App 启停 + 内置网页；工作区放 `/sdcard/dsh` |
| 小异常 | 跑自检脚本（`tools/auralink-selfcheck.sh`），按提示隔离错误 patch |
| 插件顽固 | 把插件目录改名备份来屏蔽（不是删除） |
| 环境乱了 | 深度修复 → 清 App 数据 → 重装 |
| 边界 | 内核 bug、安卓权限、网络问题**不在**这套本地修复范围内 |

### 第 1 步：刷新 / 重进网页
- 关掉旧标签，用**本次刚打印的新链接**；旧 token 重启后必然失效。
- 外部浏览器报 `authentication required` 属高频情况，优先 App 内置页面。

### 第 2 步：App 内标准重启
1. 点「停止 DSH」，等日志确认真的停了
2. 点「启动 DSH」
3. 用新链接测试

### 第 3 步：深度修复
- 触发【深度修复】：备份会话、校正权限、检查 rootfs / Node / 钩子 / 内核 / profile 配置
- 用修复后打印的新链接测试
- 看日志有没有「修好 X 项」；出现「修不动」再往下

### 第 4 步：判断是不是插件问题
服务能起来，但插件面板打不开 / 持续报某个插件错：
1. 看启动日志，确认是哪个插件阻塞
2. 方案 A（能进面板）：网页里禁用该插件
3. 方案 B（面板打不开）：终端兜底——**用正确的 patch 格式，或把插件目录改名**，不要乱写 `cordis.patch.yml`

### 第 5 步：端口 / 多实例异常（`EADDRINUSE`）
- **不要**再执行 `npx @deepseek-ai/dsh web` 手动启动
- 回 App「停止 + 启动」，App 托管实例才是正规入口
- 这个 proot 里 `ps` 看不到外部托管的进程，命令行也杀不掉；反复占用就走深度修复重置托管环境

### 第 6 步：配置损坏兜底
- `cordis.patch.yml` 顶层必须是**数组**，写错直接启动失败；不确定就先隔离它（改名，别删）
- 想保留会话：只清理出错的 patch / 插件配置
- 全部重置（谨慎）：动 `.dsh` 之前**先确认备份已生成**
- 深度修复本身会做配置快照，优先依赖它的恢复机制

### 第 7 步：资源层面
- 内存爆满：关掉手机其他重负载 App，再重启 DSH
- 磁盘满：清 `/sdcard`、日志、缓存

## 三、什么时候直接看日志

```bash
ls /root/.dsh/logs                      # 启动诊断日志
tail -n 150 /root/.dsh/logs/<文件名>     # 尾部
grep "dsh web:" /root/.dsh/logs -r      # 找链接
```

或用仓库自带脚本（只读）：

```bash
bash tools/auralink-selfcheck.sh
```

需要「隔离可疑 patch」时用（**只改名存档，不删除**）：

```bash
bash tools/auralink-selfcheck-clean-patch.sh
```

## 四、避坑清单

1. ❌ 不要频繁 `npx @deepseek-ai/dsh web` 手动拉起 —— 极易多实例冲突
2. ❌ 不要把项目/工作区放在 `.dsh/profiles` 下 —— 修复脚本会扫描并改动
3. ❌ 不要随手写 `cordis.patch.yml` —— 格式特殊，写错直接开不起来
4. ✅ 重要会话与代码优先依赖 App 自动备份（`/sdcard/.dsh-phone/backup`）
5. ✅ 要屏蔽出问题的插件，**先改名（`.bak`）而不是删除**，便于回滚

## 五、终端也搞不定时的兜底链（从轻到重）

| 现象 | 判断 | 动作 |
| --- | --- | --- |
| 命令能跑，但改配置/禁用插件不生效，重启又变回原样 | App 的健康快照/配置覆盖把改动冲回去了 | 关自动快照恢复（若有）→ 深度修复完成后**立刻**写 patch 再重启；或绕开 patch：把插件目录改名 |
| 终端命令本身报错、文件异常 | 容器层面损坏 | 深度修复；仍失败 → 清 App 数据（⚠️ 清空容器与本地会话；`/sdcard/dsh` 与 `/sdcard/.dsh-phone/backup` 一般还在） |
| 连终端都打不开 | App 层面故障 | 卸载重装（重装前确认工作区在 `/sdcard/dsh`、备份在 `/sdcard/.dsh-phone/backup`） |
| 重装后同一个故障 | 内核/插件本身 bug（预发布版有可能） | 等版本更新，或换 profile / 换插件组合 |

### 工程恢复（容器被重置后）

```bash
# 一步恢复（旧目录会自动改名备份）
tools/sync-shared.sh pull
# 恢复后先校验再构建
tools/sync-shared.sh diff
tools/build-android-local.sh :app:testDebugUnitTest :app:assembleDebug
```

工程长期躺在 `/sdcard/dsh/aura-link`；`/root` 与 `/workspace` 都属于容器私有盘，重建即丢。

### 快速判定口诀

- 命令改了立刻被还原 → **快照覆盖** → 尝试改名插件目录
- 命令跑不通、文件异常 → **深度修复** → 不行就清 App 数据
- 深度修复也报错、终端打不开 → **重装 App**
- 重装之后依然同一故障 → **内核/插件自身问题**，等更新

## 六、与其它文档的关系

- 本文是**故障排查**（出事时看）。
- [DEPLOYMENT-GUIDE.md](DEPLOYMENT-GUIDE.md) 是**正常流程**（装、配对、保活）。
- [UPGRADE-GUIDE.md](UPGRADE-GUIDE.md) 是**升级与回滚**。
- [MAINTENANCE-CHECKLIST.md](MAINTENANCE-CHECKLIST.md) 是**每月照做**。
- [GAP-BACKLOG.md](GAP-BACKLOG.md) 里 G-10（看门狗）、G-11（日志轮转与告警）正是要把本文的手工流程自动化。
