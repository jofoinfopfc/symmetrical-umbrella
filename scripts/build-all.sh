#!/usr/bin/env bash
# Builds in the same way locally and on GitHub's Linux runner.
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ANDROID_HOME:=${ANDROID_SDK_ROOT:?Set ANDROID_HOME to your Android SDK}}"
export ANDROID_HOME ANDROID_NDK_HOME="${ANDROID_NDK_HOME:-$ANDROID_HOME/ndk/26.3.11579264}"
for tool in java javac git make node python3; do command -v "$tool" >/dev/null || { echo "Missing $tool" >&2; exit 1; }; done
bash tests/run.sh
node tests/camera-ui.test.js
# The custom bootstrap is used only until the official binary wrapper is generated.
if [[ ! -s gradle/wrapper/gradle-wrapper.jar ]]; then
 for tool in curl unzip; do command -v "$tool" >/dev/null || { echo "Missing $tool" >&2; exit 1; }; done
 bash gradlew wrapper --gradle-version 8.7 --distribution-type bin --gradle-distribution-sha256-sum 544c35d6bd849ae8a5ed0bcea39ba677dc40f49df7d1835561582da2009b961d
fi
# Prepare first so even a clean Gradle invocation sees both ABI folders at configuration.
bash gradlew --no-daemon :app:checkMediaInputs
bash gradlew --no-daemon :app:assembleDebug :app:assembleRelease
mkdir -p dist
apk=app/build/outputs/apk/debug/app-debug.apk
"$ANDROID_HOME/build-tools/34.0.0/apksigner" verify --min-sdk-version 21 --verbose "$apk"
python3 scripts/check-apk.py "$apk"
cp "$apk" dist/OneDriveRtspAdmin-debug.apk
release=app/build/outputs/apk/release/app-release-unsigned.apk
python3 scripts/check-apk.py "$release"
cp "$release" dist/OneDriveRtspAdmin-release-unsigned.apk
python3 scripts/bundle.py
