#!/bin/bash
# DSH 自检 + 隔离可疑 patch（**不删除**，只改名存档）
# 与旧脚本的差别：宁可留下垃圾文件，也不 rm 用户的配置。
set -uo pipefail

D="${DSH_HOME:-$HOME/.dsh}"
PATCH="$D/profiles/web/cordis.patch.yml"

bash "$(dirname "$0")/auralink-selfcheck.sh" | sed -n '1,/【5\. 高危文件/p'
echo
echo "【5. cordis.patch.yml 校验】"

if [ ! -f "$PATCH" ]; then
    echo "✓ 不存在 cordis.patch.yml，无需处理"
    exit 0
fi

HEAD=$(head -n 1 "$PATCH" | tr -d '[:space:]')
if [[ "$HEAD" == -* ]]; then
    echo "✓ 首行是数组元素（- ...），保留不动"
    head -n 20 "$PATCH"
    exit 0
fi

STAMP=$(date +%Y%m%d-%H%M%S)
ASIDE="$PATCH.bad-$STAMP"
echo "❌ 首行不是数组元素，疑似格式错误"
echo "   不会删除，改名为：$ASIDE"
mv -- "$PATCH" "$ASIDE" && echo "✅ 已隔离（想恢复就把后缀去掉）"
echo
echo "操作后：回 App 停止 → 启动 DSH → 用新链接测试"
