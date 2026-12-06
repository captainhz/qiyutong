#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ADB="${ADB:-$ROOT/.tools/android-sdk/platform-tools/adb}"
if [[ ! -x "$ADB" ]]; then ADB="$(command -v adb || true)"; fi
if [[ -z "$ADB" || ! -x "$ADB" ]]; then printf '请先安装 Android platform-tools，并将 adb 加入 PATH。\n' >&2; exit 1; fi
# adb itself honors ANDROID_SERIAL when multiple devices are attached.
printf '已连接设备（本脚本只读取信息，不安装、不刷机）\n'
"$ADB" devices -l
"$ADB" get-state
for prop in ro.product.manufacturer ro.product.model ro.build.version.release ro.build.version.sdk ro.product.cpu.abilist; do
  printf '%s: ' "$prop"
  "$ADB" shell getprop "$prop"
done
"$ADB" shell wm size
"$ADB" shell wm density
printf '\n请将以上系统/屏幕信息用于适配；不要提供 API Key。\n'
