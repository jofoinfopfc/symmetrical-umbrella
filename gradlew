#!/usr/bin/env sh
set -eu
base=${GRADLE_USER_HOME:-$HOME/.gradle}/odrtsp-bootstrap
mkdir -p "$base"
if [ ! -x "$base/gradle-8.7/bin/gradle" ]; then
 t=$(mktemp -d); trap 'rm -rf "$t"' EXIT
 u=https://services.gradle.org/distributions/gradle-8.7-bin.zip
 curl -fLsS "$u" -o "$t/gradle.zip"
 echo "544c35d6bd849ae8a5ed0bcea39ba677dc40f49df7d1835561582da2009b961d  $t/gradle.zip" > "$t/check"
 if command -v sha256sum >/dev/null; then sha256sum -c "$t/check"; else shasum -a 256 -c "$t/check"; fi
 unzip -qo "$t/gradle.zip" -d "$base"; rm -rf "$t"
fi
exec "$base/gradle-8.7/bin/gradle" -p "$(cd "$(dirname "$0")" && pwd)" "$@"
