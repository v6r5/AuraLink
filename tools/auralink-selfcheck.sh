#!/bin/bash
# DSH 日常自检（只读，不改任何文件）
# 用途：确认「dsh 已就绪 + 拿到新链接 + 没有会炸的 patch」。
# 适用：App 内 proot 容器（$HOME/.dsh）。远程宿主请改用 /host-adapter/v1 的 /health。
set -uo pipefail

D="${DSH_HOME:-$HOME/.dsh}"
PATCH="$D/profiles/web/cordis.patch.yml"

echo "===== DSH 自检 ====="
echo "时间: $(date)"
echo

echo "【1. 资源】"
(free -m 2>/dev/null || free 2>/dev/null || echo "free 不可用")
df -h "$D" 2>/dev/null || df -h .
echo

echo "【2. 关键目录】"
if [ -d "$D" ]; then
    echo "✓ $D 存在"
    ls -ld "$D/profiles/web/" 2>/dev/null || echo "⚠ 没有 profiles/web"
else
    echo "✗ $D 不存在"
fi
echo

echo "【3. 最新 dsh web 地址】"
LINK=$(grep -rhoE "(dsh web:[^ ]*|http://(127\.0\.0\.1|localhost):[0-9]+[^ ]*)" "$D/logs/" 2>/dev/null | tail -n 1)
LINK=${LINK#dsh web:}
if [ -n "${LINK:-}" ]; then
    echo "✅ 最新链接: $LINK"
else
    echo "⚠ 日志里没有落链接（App 可能只打印在终端）—— 用下面的端口探活判断服务是否在跑"
fi
echo

echo "【3b. 端口探活（默认 3080）】"
PORT="${DSH_PORT:-3080}"
if command -v node >/dev/null 2>&1; then
    node -e "
const http=require('http');
const port=Number(process.env.DSH_PORT||3080);
const req=http.request({host:'127.0.0.1',port,path:'/',method:'GET',timeout:1500},res=>{
  console.log('✅ '+port+' 可达（HTTP '+res.statusCode+'）');process.exit(0);
});
req.on('error',e=>{console.log('❌ '+port+' 不可达: '+e.code);process.exit(0)});
req.on('timeout',()=>{console.log('⚠ '+port+' 超时');req.destroy();process.exit(0)});
req.end();
"
elif command -v curl >/dev/null 2>&1; then
    curl -s -o /dev/null -m 3 "http://127.0.0.1:$PORT/" && echo "✅ $PORT 可达" || echo "❌ $PORT 不可达"
else
    echo "（无 node/curl，跳过探活）"
fi
echo

echo "【4. 最新启动日志（尾部 120 行）】"
LOGFILE=$(ls -t "$D/logs"/startup-*.log 2>/dev/null | head -n 1)
if [ -n "${LOGFILE:-}" ] && [ -f "$LOGFILE" ]; then
    echo "日志: $LOGFILE"
    tail -n 120 "$LOGFILE"
else
    echo "没有 startup-*.log（也可能日志在别处）"
fi
echo

echo "【5. 高危文件 cordis.patch.yml】"
if [ -f "$PATCH" ]; then
    echo "⚠ 存在 cordis.patch.yml —— 该文件顶层必须是数组，写错直接启动失败"
    echo "----- 内容预览 -----"
    head -n 40 "$PATCH"
    echo "--------------------"
else
    echo "✓ 不存在 cordis.patch.yml，风险低"
fi
echo

echo "===== 自检结束 ====="
echo "提示：优先用 App 内置页面打开新链接；不要手动 npx 拉起第二实例。"
