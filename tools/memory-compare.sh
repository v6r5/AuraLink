#!/usr/bin/env bash
# 内存对比：默认预设 vs 「功能全部开启」预设
# 口径：同一设备/同一构建类型(debug) 分两次测量。
# 注意：Android App 侧当前【无 app 预设容器】（见 docs/PROPOSAL-app-presets-all-on.md，待批）。
#       故 App 侧只能测得「默认」基线；「全部开启」需预设获批后才可 App 内切换，暂标 NOT_APPLICABLE。
# 复跑前置：adb 连上真机/模拟器；tools/build-android-local.sh :app:assembleDebug 已产 APK。
set -u
PKG="dev.auralink.debug"
APK="app/build/outputs/apk/debug/app-debug.apk"
ACT="dev.auralink.MainActivity"

have_adb() { command -v adb >/dev/null 2>&1 && [ "$(adb get-state 2>/dev/null)" = "device" ]; }

measure_android() {
  local tag="$1"
  if ! have_adb; then echo "[SKIP] Android($tag)：无 adb 设备/模拟器，无法实测（待验）"; return; fi
  adb shell am force-stop "$PKG" >/dev/null 2>&1 || true
  adb shell am start -n "$PKG/$ACT" >/dev/null 2>&1 || true
  sleep 5
  echo "[Android/$tag] $(date -u +%FT%TZ)"
  adb shell dumpsys meminfo "$PKG" | grep -E "TOTAL PSS|TOTAL:" || echo "[WARN] 未取到 meminfo"
}

echo "== 内存对比 $(date -u +%FT%TZ) =="
echo "设备: $(have_adb && adb shell getprop ro.product.model || echo NONE) ; 构建: debug"
measure_android "默认预设"
echo "[NOT_APPLICABLE] Android「功能全部开启」预设：App 无预设容器，待 docs/PROPOSAL-app-presets-all-on.md 获批后实现方可测。"

# 后端(可选，Node)：features 全开 vs 默认——两配置实例分别启动各测 RSS。
# 复跑（示例，需后端可独立启动）：
#   cp auralink-config.json /tmp/def.json ; cp auralink-config.all-on.json /tmp/on.json
#   AURALINK_CONFIG=/tmp/def.json node backend/src/server.mjs & sleep 3; ps -o rss= -p $! ; kill $!
#   AURALINK_CONFIG=/tmp/on.json  node backend/src/server.mjs & sleep 3; ps -o rss= -p $! ; kill $!
echo "[INFO] 后端 RSS 测量命令见脚本注释（features 为纯布尔，启动态差异预期极小，实测为准）。"
