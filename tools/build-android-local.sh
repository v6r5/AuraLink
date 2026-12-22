#!/usr/bin/env bash
# 在手机容器里本地跑 Gradle（CI 仍是正式分发渠道）。
#
# 前提：/root/toolchain 已装 JDK 17、Android SDK 35、Gradle 8.9，
#       aapt2 由 qemu-x86_64 + x86_64 sysroot 包装（/root/toolchain/aapt2-qemu/aapt2）。
#
# 用法：
#   tools/build-android-local.sh :app:assembleDebug
#       原地构建（默认）：源就在本仓库，产物在 app/build/outputs/apk/。
#
#   tools/build-android-local.sh --src /sdcard/dsh/AuraLink :app:assembleDebug
#       源在共享存储（容器重置不丢），先同步到容器内构建缓存再构建；
#       产物自动回拷到 --out（默认 /sdcard/dsh/dist）并写 .sha256。
#
# 选项：
#   --src DIR   源码目录（默认：本仓库根）
#   --out DIR   产物目录（仅在给了 --src 时生效；默认 /sdcard/dsh/dist）
#   --keep      保留上次的构建目录（默认每次同步前清掉 build 输出以外内容不动）
#   --no-copy   不回拷产物
#
# 环境变量：DSH_ANDROID_TOOLCHAIN / DSH_BUILD_ROOT / JAVA_HOME / ANDROID_HOME /
#           GRADLE_USER_HOME / GRADLE_BIN（均可覆盖）
set -euo pipefail

usage() {
    sed -n '2,22p' "$0" | sed 's/^# \{0,1\}//'
}

SRC_DIR=""
OUT_DIR="${DSH_OUT_DIR:-/sdcard/dsh/dist}"
COPY_OUT=1

while [ $# -gt 0 ]; do
    case "$1" in
        --src) SRC_DIR="$2"; shift 2 ;;
        --src=*) SRC_DIR="${1#*=}"; shift ;;
        --out) OUT_DIR="$2"; shift 2 ;;
        --out=*) OUT_DIR="${1#*=}"; shift ;;
        --keep) KEEP=1; shift ;;
        --no-copy) COPY_OUT=0; shift ;;
        -h|--help) usage; exit 0 ;;
        *) break ;;
    esac
done

if [ $# -eq 0 ]; then
    echo "缺少 Gradle 任务，例如：tools/build-android-local.sh :app:assembleDebug" >&2
    exit 2
fi

SCRIPT_ROOT=$(cd "$(dirname "$0")/.." && pwd)

TOOLCHAIN=${DSH_ANDROID_TOOLCHAIN:-/root/toolchain}
export JAVA_HOME=${JAVA_HOME:-$TOOLCHAIN/jdk-17.0.21.1+2}
export ANDROID_HOME=${ANDROID_HOME:-$TOOLCHAIN/android-sdk}
export ANDROID_SDK_ROOT=$ANDROID_HOME
export GRADLE_USER_HOME=${GRADLE_USER_HOME:-$TOOLCHAIN/gradle-home}
GRADLE_BIN=${GRADLE_BIN:-$TOOLCHAIN/gradle/gradle-8.9/bin/gradle}
export PATH="$JAVA_HOME/bin:$PATH"

for required in "$JAVA_HOME/bin/java" "$ANDROID_HOME/platforms/android-35" "$GRADLE_BIN"; do
    if [ ! -e "$required" ]; then
        echo "缺少本地构建工具链：$required" >&2
        echo "（只用 CI 构建的话直接推到 main；本地工具链见 docs/INSTALL.md）" >&2
        exit 1
    fi
done

AAPT2_OVERRIDE=()
if [ "$(uname -m)" = "aarch64" ]; then
    AAPT2_WRAPPER="$TOOLCHAIN/aapt2-qemu/aapt2"
    if [ ! -x "$AAPT2_WRAPPER" ]; then
        echo "缺少 aapt2 wrapper：$AAPT2_WRAPPER（arm64 需要 qemu-x86_64-static + x86_64 sysroot）" >&2
        exit 1
    fi
    AAPT2_OVERRIDE=("-Pandroid.aapt2FromMavenOverride=$AAPT2_WRAPPER")
fi

# 源在共享存储时：同步到容器内构建缓存（/sdcard 上跑 Gradle 慢且易受 FUSE 影响）
if [ -n "$SRC_DIR" ]; then
    SRC_DIR=$(cd "$SRC_DIR" && pwd)
    if [ ! -f "$SRC_DIR/settings.gradle.kts" ]; then
        echo "不是 Gradle 工程（缺 settings.gradle.kts）：$SRC_DIR" >&2
        exit 1
    fi
    BUILD_ROOT=${DSH_BUILD_ROOT:-/root/.dsh-build/AuraLink}
    mkdir -p "$BUILD_ROOT"
    echo "== 同步源码 =="
    echo "   源  : $SRC_DIR"
    echo "   构建: $BUILD_ROOT"
    if [ "${KEEP:-0}" != "1" ]; then
        # 清掉旧源码（保留 build/ 以复用增量编译缓存）。
        # 不用 find -exec rm -rf：目标路径由变量拼出，显式遍历更可控，也便于审计。
        shopt -s dotglob nullglob
        for entry in "$BUILD_ROOT"/*; do
            case "$(basename "$entry")" in
                build|app|.gradle) ;;
                *) rm -rf -- "$entry" ;;
            esac
        done
        if [ -d "$BUILD_ROOT/app" ]; then
            for entry in "$BUILD_ROOT/app"/*; do
                case "$(basename "$entry")" in
                    build) ;;
                    *) rm -rf -- "$entry" ;;
                esac
            done
        fi
        shopt -u dotglob nullglob
    fi
    tar --exclude=.gradle --exclude=build --exclude=.kotlin --exclude=.cxx \
        -cf - -C "$SRC_DIR" . | tar -xf - -C "$BUILD_ROOT"
    REPO_ROOT=$BUILD_ROOT
else
    REPO_ROOT=$SCRIPT_ROOT
fi

echo "== 构建 =="
echo "   REPO_ROOT: $REPO_ROOT"

cd "$REPO_ROOT"
"$GRADLE_BIN" --no-daemon --console=plain "${AAPT2_OVERRIDE[@]}" "$@"

# 产物回拷（共享存储上的源，产物默认也放共享存储，方便直接装）
if [ -n "$SRC_DIR" ] && [ "$COPY_OUT" = "1" ]; then
    shopt -s nullglob
    apks=("$REPO_ROOT"/app/build/outputs/apk/*/*.apk)
    if [ ${#apks[@]} -eq 0 ]; then
        echo "没有找到 APK 产物（这次任务可能没有打包）" >&2
        exit 0
    fi
    mkdir -p "$OUT_DIR"
    AAPT2_BIN="$TOOLCHAIN/aapt2-qemu/aapt2"
    for apk in "${apks[@]}"; do
        version=""
        if [ -x "$AAPT2_BIN" ]; then
            version=$("$AAPT2_BIN" dump badging "$apk" 2>/dev/null \
                | sed -n "s/^package: .*versionName='\([^']*\)'.*/\1/p" | head -1)
        fi
        variant=$(basename "$(dirname "$apk")")
        # versionName 自带的 -debug 后缀不要重复拼接
        case "$version" in
            "") name="AuraLink-$variant.apk" ;;
            *-"$variant") name="AuraLink-$version.apk" ;;
            *) name="AuraLink-$version-$variant.apk" ;;
        esac
        cp -f "$apk" "$OUT_DIR/$name"
        (cd "$OUT_DIR" && sha256sum "$name" > "$name.sha256")
        echo "== 产物 =="
        echo "   $OUT_DIR/$name"
        echo "   $(sha256sum "$apk" | cut -d' ' -f1)"
    done
fi