#!/usr/bin/env bash
# 容器工程 ↔ 手机共享存储 的同步/恢复工具。
#
# 为什么需要：/root（容器 rootfs）在「深度修复 / 容器重建 / 清 App 数据」后会被重置，
# 而 /sdcard（共享存储）不会。把工程镜像到 /sdcard，才能一键恢复。
#
# 用法：
#   tools/sync-shared.sh push     容器工程 → 共享存储（备份）
#   tools/sync-shared.sh pull     共享存储 → 容器工程（恢复；旧的先改名为 .bak-时间戳）
#   tools/sync-shared.sh diff     逐文件哈希比较（只读）
#
# 选项：
#   --repo DIR     容器内工程目录（默认：本脚本所在仓库）
#   --shared DIR   共享存储镜像目录（默认 /sdcard/dsh/AuraLink）
#   --src DIR      push 时作为源覆盖 --repo
set -euo pipefail

EXCLUDES=(--exclude=.gradle --exclude=build --exclude=.kotlin --exclude=.cxx --exclude=.git)

SCRIPT_ROOT=$(cd "$(dirname "$0")/.." && pwd)
REPO="$SCRIPT_ROOT"
SHARED=/sdcard/dsh/AuraLink

ACTION="${1:-}"; shift || true
while [ $# -gt 0 ]; do
    case "$1" in
        --repo) REPO="$2"; shift 2 ;;
        --repo=*) REPO="${1#*=}"; shift ;;
        --shared) SHARED="$2"; shift 2 ;;
        --shared=*) SHARED="${1#*=}"; shift ;;
        --src) REPO="$2"; shift 2 ;;
        *) echo "未知参数：$1" >&2; exit 2 ;;
    esac
done

case "$ACTION" in
    push)
        [ -d "$REPO" ] || { echo "源不存在：$REPO" >&2; exit 1; }
        [ -f "$REPO/settings.gradle.kts" ] || { echo "不是工程目录：$REPO" >&2; exit 1; }
        mkdir -p "$SHARED"
        # 先清空镜像（避免残留旧文件），再整树复制。
        # 不用 find -exec rm -rf：目标由变量拼出，显式遍历更可控、便于审计。
        shopt -s dotglob nullglob
        for entry in "$SHARED"/*; do
            rm -rf -- "$entry"
        done
        shopt -u dotglob nullglob
        tar "${EXCLUDES[@]}" -cf - -C "$REPO" . | tar -xf - -C "$SHARED"
        echo "已推送：$REPO → $SHARED"
        echo "文件数：$(find "$SHARED" -type f | wc -l)"
        ;;
    pull)
        [ -d "$SHARED" ] || { echo "镜像不存在：$SHARED" >&2; exit 1; }
        [ -f "$SHARED/settings.gradle.kts" ] || { echo "镜像不是工程：$SHARED" >&2; exit 1; }
        if [ -d "$REPO" ] && [ "$(find "$REPO" -maxdepth 1 -type f | wc -l)" -gt 0 ]; then
            backup="${REPO%/}.bak-$(date +%Y%m%d-%H%M%S)"
            mv "$REPO" "$backup"
            echo "旧目录已改名为：$backup"
        fi
        mkdir -p "$REPO"
        tar -cf - -C "$SHARED" . | tar -xf - -C "$REPO"
        echo "已恢复：$SHARED → $REPO"
        echo "文件数：$(find "$REPO" -type f | wc -l)"
        ;;
    diff)
        [ -d "$REPO" ] && [ -d "$SHARED" ] || { echo "两边的目录都要存在" >&2; exit 1; }
        (cd "$REPO" && find . -path ./.git -prune -o -path ./.gradle -prune -o -path ./build -prune -o -path ./app/build -prune -o -path ./.kotlin -prune -o -type f -print0 \
            | xargs -0 sha256sum | sed 's|  \./|  |' | sort -k2) > /tmp/sync-a.sum
        (cd "$SHARED" && find . -type f -print0 | xargs -0 sha256sum | sed 's|  \./|  |' | sort -k2) > /tmp/sync-b.sum
        if diff -q /tmp/sync-a.sum /tmp/sync-b.sum >/dev/null; then
            echo "一致（$(wc -l < /tmp/sync-a.sum) 个文件）"
        else
            echo "有差异："
            diff /tmp/sync-a.sum /tmp/sync-b.sum | head -40
            exit 1
        fi
        ;;
    *)
        sed -n '2,20p' "$0" | sed 's/^# \{0,1\}//'
        exit 2
        ;;
esac