#!/usr/bin/env bash
set -euo pipefail

GRADLE_USER_HOME="${GRADLE_USER_HOME:-$PWD/.gradle}"
export GRADLE_USER_HOME
./gradlew assembleDebug --no-daemon --stacktrace
APK=$(find app/build/outputs/apk/debug -type f -name "*.apk" -print -quit)
test -n "$APK"
echo "Built $APK"
