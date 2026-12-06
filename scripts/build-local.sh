#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# Bundled tools are optional and intentionally not redistributed in the source archive.
if [[ -z "${JAVA_HOME:-}" && -d "$ROOT/.tools/jdk/Contents/Home" ]]; then
  export JAVA_HOME="$ROOT/.tools/jdk/Contents/Home"
fi
if [[ -n "${JAVA_HOME:-}" ]]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
if [[ -z "${ANDROID_HOME:-}" && -d "$ROOT/.tools/android-sdk" ]]; then
  export ANDROID_HOME="$ROOT/.tools/android-sdk"
fi
export ANDROID_USER_HOME="${ANDROID_USER_HOME:-$ROOT/.tools/android-user}"
export GRADLE_USER_HOME="${GRADLE_USER_HOME:-$ROOT/.tools/gradle-home}"
mkdir -p "$ANDROID_USER_HOME" "$GRADLE_USER_HOME"
if [[ -x "$ROOT/.tools/gradle-8.9/bin/gradle" ]]; then
  GRADLE="$ROOT/.tools/gradle-8.9/bin/gradle"
else
  GRADLE="$ROOT/gradlew"
fi
if [[ $# -eq 0 ]]; then set -- testDebugUnitTest lintDebug assembleDebug; fi
exec "$GRADLE" -p "$ROOT" --no-daemon "$@"
