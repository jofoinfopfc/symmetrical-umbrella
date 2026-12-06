# Reliability patch: verification record

These are source changes, not a successful APK build or an endurance result. `changes.patch` uses unified diffs against the supplied archive, relative to the project root. See `BUILD-FIRST.md` for the build and `ACCEPTANCE.md` for release gates.

| Defect | Files / methods changed | How checked; remaining gate |
|---|---|---|
| D1: budget abort | Pool.Writer.append/put, Media.reclaim/run/segment, Engine.reclaim/pressure, Metrics.checkpoint, Config.validate | Reviewed allocation-site retry (preserves packet offset), READY ownership and spill/drop path. CoreTests.budgetPressure exercises no consumer, retry failure and split append. UNVERIFIED on JVM/device. `spoolMB=0` disables new spills. |
| D2: reconnect admission | Engine.remember/restore, Media.run/stage/endTrial, Capacity.fresh | Admission timestamp is monotonic, slot/config scoped and memory-only. CoreTests checks expiry and, if generated, first eligible key PTS on the AVC fixture. Real end-to-end gap <=5 s UNVERIFIED; includes GOP and connection setup. |
| D3: stop-all reload | Engine.supervise/sources/uploads/reclaim/lostSeconds | Reviewed config snapshot, preservation of unchanged instances and uploader access to retired ones, native retry before revision commit. UNVERIFIED: offline reload/frame continuity. |
| D4: admission limit | Capacity.slots, Engine.maxCams/supervise/status | Added slot-count boundary tests for decimal GB and GiB. UNVERIFIED on device. |
| D5: cap policy | Media.run/sample, Capacity.high, Engine.supervise | Tests added for strict 115% threshold. Reviewed 60 s TS byte counter, three high samples, immediate dimensions check, 30 min blocked-slot timer and conditional muxer flags. Probe timing and actual ffmpeg flags UNVERIFIED. |
| D6: vault recovery | Vault.reset/wrapped/fileKey/get, Cloud constructor/accept, Engine.supervise/uploads/status, admin.html | Reviewed reset scope, 0600 chmod and UI warning. A private-file key is weaker than a hardware-backed key. Provider failures, Android 5 lock-screen changes and relink UNVERIFIED. |
| D7: Wi-Fi power | Engine.onCreate/onDestroy, AndroidManifest.xml | XML parsed. HIGH_PERF exists throughout minSdk range; deliberately not switched to API 29 LOW_LATENCY, which is not a screen-off replacement. Lock acquisition/effect/release on OEM devices UNVERIFIED. |
| D8: stuck clip | Engine.attempt/uploads/store/status, Cloud.transfer/rotate | Reviewed retry and ownership paths for collision, 409, size mismatch; original plus two suffixes. Disk quarantine survives restart, RAM-only quarantine does not. UNVERIFIED against Graph. |
| D9: retention | Capacity.retention, Config defaults, Cloud.rotate/erase/upload, Engine.status | Added numeric retention tests, reviewed managed-name filters, minKeep, global oldest-first ordering and permanent-first fallback. Real quota deltas/propagation UNVERIFIED; warning is a measured shortfall, not proof of its cause. |
| D10: JPEG freshness | Media.segment/clearLive, Engine.requestSnapshot/snapshots, Web.route, admin.html | Reviewed FIFO deduplicated requests, timestamp of source segment (not decode time), status gating and stale timer. `X-Snapshot-Age` is ms; -1 means no image. JS syntax checked. Live freshness/fairness UNVERIFIED. |
| D11: viewer/login contention | Web.login/route/stream, Box.password/login/valid, admin.html | Reviewed separate login serialization, bounded expiring sessions, logout isolation and unchanged POST/private-peer checks. Inline JS syntax checked with Node. Four-device and 20-tile behaviour UNVERIFIED. |
| D12: boot intents | AndroidManifest.xml, existing Boot.onReceive | Parsed receiver actions from XML, including both QuickBoot actions. OEM broadcast delivery UNVERIFIED. |

## Build evidence / limits

- Original Gradle, native build scripts, web preparation and hosted build workflow retained. No dependency added. Script syntax was checked; this does not execute a build.
- `bash tests/run.sh` could not start Java compilation: `javac` unavailable. JVM tests, Android compilation, ABI linking, APK install, actual ffmpeg ingest/decode, Microsoft authorization and all device acceptance steps are **UNVERIFIED**. Build on the hosted runner or a provisioned machine before attempting installation.
- No APK, downloaded FFmpeg sources, compiled native binaries, Maven cache, generated media, signing key, tokens or camera URLs are included. The first build needs Internet access.
