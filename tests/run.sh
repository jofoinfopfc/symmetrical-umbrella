#!/bin/sh
set -eu
cd "$(dirname "$0")/.."; d=$(mktemp -d); trap 'rm -rf "$d"' EXIT; s=app/src/main/java/com/odrtsp/admin; javac -d "$d" "$s/Policy.java" "$s/Capacity.java" "$s/Pool.java" "$s/Ts.java" "$s/Psi.java" "$s/PesClock.java" "$s/Window.java" tests/CoreTests.java
printf '%s\n' 'package com.odrtsp.admin; final class BuildConfig { static final String CLIENT_ID = ""; }' > "$d/BuildConfig.java"
javac -cp "$d" -d "$d" "$d/BuildConfig.java" "$s/Config.java" tests/ConfigTests.java
java -cp "$d" com.odrtsp.admin.ConfigTests
set --
if [ -f tests/fixtures/avc-silent.ts ]; then set -- tests/fixtures/avc-silent.ts; fi
java -cp "$d" com.odrtsp.admin.CoreTests "$@"
