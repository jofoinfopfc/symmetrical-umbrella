#!/usr/bin/env bash
# Run with desktop FFmpeg including libx264 and libx265 (not the copy-only Android build).
set -euo pipefail
cd "$(dirname "$0")"; mkdir -p fixtures
src=(-y -f lavfi -i 'testsrc2=size=320x180:rate=10'); audio=(-f lavfi -i 'sine=frequency=400:sample_rate=16000'); enc=(-c:v libx264 -g 20 -t 8)
ffmpeg "${src[@]}" "${audio[@]}" "${enc[@]}" -c:a aac -f mpegts fixtures/avc-aac.ts
ffmpeg "${src[@]}" "${enc[@]}" -an -f mpegts fixtures/avc-silent.ts
ffmpeg "${src[@]}" -c:v libx265 -g 20 -t 8 -an -f mpegts fixtures/hevc.ts
ffmpeg "${src[@]}" "${audio[@]}" "${enc[@]}" -c:a pcm_alaw fixtures/pcma-input.mkv
ffmpeg -y -i fixtures/pcma-input.mkv -c:v copy -c:a aac -ar 16000 -ac 1 -b:a 32k -f mpegts fixtures/pcma-after-aac.ts
