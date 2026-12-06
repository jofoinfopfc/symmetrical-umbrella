#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."; mkdir -p .build/web app/src/main/assets
command -v npm >/dev/null || { echo 'Install Node.js (with npm) to prepare the local HLS player.' >&2; exit 1; }
# npm verifies tarball integrity against registry metadata. No JS dependencies at runtime.
(cd .build/web && npm pack hls.js@1.5.17 --ignore-scripts --silent)
for part in 'dist/hls.min.js:hls.min.js' 'LICENSE:hls-LICENSE.txt'; do
 IFS=: read -r source dest <<< "$part"
 tar -xOf .build/web/hls.js-1.5.17.tgz "package/$source" > "app/src/main/assets/$dest.tmp"
 test -s "app/src/main/assets/$dest.tmp"
 mv "app/src/main/assets/$dest.tmp" "app/src/main/assets/$dest"
done
