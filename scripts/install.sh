#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
if [ "$#" -gt 1 ]; then echo "Usage: $0 [verified-debug.apk]" >&2; exit 2; fi
if [ "$#" -eq 0 ]; then
    bash gradlew :app:assembleDebug
    set -- app/build/outputs/apk/debug/app-debug.apk
fi
python3 scripts/check-apk.py "$1"
adb install -r "$1"
adb shell am start -n com.odrtsp.admin/.Setup
