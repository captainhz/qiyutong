#!/bin/bash
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
root="$(cd "$here/.." && pwd)"

java_bin=""
if [[ -x "$root/.tools/jdk/Contents/Home/bin/java" ]]; then
  java_bin="$root/.tools/jdk/Contents/Home/bin/java"
elif [[ -n "${JAVA_HOME:-}" && -x "$JAVA_HOME/bin/java" ]]; then
  java_bin="$JAVA_HOME/bin/java"
elif java_path=$(/usr/libexec/java_home -v '11+' 2>/dev/null); then
  java_bin="$java_path/bin/java"
else
  printf '请先安装 Java 11 或更高版本。\n'
  exit 1
fi

if [[ -x "$root/.tools/android-sdk/platform-tools/adb" ]]; then
  adb_bin="$root/.tools/android-sdk/platform-tools/adb"
elif adb_path="$(command -v adb)"; then
  adb_bin="$adb_path"
else
  printf '请安装 Android Platform Tools，并将 adb 加入 PATH。\n'
  exit 1
fi

jar="$here/Qiyutong-Key-Setup.jar"
if [[ ! -f "$jar" ]]; then jar="$root/app/build/mac-setup/Qiyutong-Key-Setup.jar"; fi
exec "$java_bin" -jar "$jar" "$adb_bin"
