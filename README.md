# OneDrive RTSP Admin — engineering source delivery

**Status:** partial implementation, not a tested APK. Read `COVERAGE.md` before deployment. The archive contains Java sources, build recipes and tests, not a previously compiled P1, a signed APK, or native executables. The supplied local hls.js player is included. No camera URL, account ID or password is preconfigured. Never deploy on a public interface for initial testing.

See **BUILD-FIRST.md** for the hosted build or `bash scripts/build-all.sh` for the integrated local build.

## Build from a clean checkout

Follow [BUILD-FIRST.md](BUILD-FIRST.md) for prerequisites, Android Studio and hosted build instructions. For a full local build, run `bash scripts/build-all.sh`; for a debug APK only, run `bash gradlew :app:assembleDebug`. Gradle prepares missing native media inputs on Linux/macOS before merging native libraries or assets. Use the CI-prepared project for Windows Android Studio. The source launcher bootstraps Gradle 8.7; `build-all.sh` generates the official wrapper in the prepared project.

The app targets ARM devices, not an x86 emulator. FFmpeg is an executable named `libffmpeg.so`, with FFmpeg libraries linked statically and Android's system libc linked dynamically. Run it from Android's extracted `nativeLibraryDir`. Keep the exact native sources, licenses, configure flags and build scripts with any redistributed build; also retain the hls.js license. TLS for RTSPS is **not** compiled; such URLs fail validation rather than downgrading.

## On the box

1. Launch RTSP Admin, set a local password of at least 10 characters, and start the service. The app initially has four **disabled** camera slots. The local password reset invalidates existing sessions. Do not give untrusted people device access.
2. Read the IP on the device. Browse to `http://<box-ip>:8080/login`. HTTP is **not encrypted**. The 12-hour cookie authenticates requests; JavaScript uses `X-Admin-Request: 1` and a matching Origin on POST. Raw API clients must supply that Origin too. Response `X-Token` can be used instead of a cookie. No CORS. Don't expose this service with port forwarding. The public-IP toggle is not a substitute for TLS.
3. Under **Add or edit a camera**, choose a slot, paste its RTSP sub-stream URL, check **Enabled**, and select **Save camera**. A blank URL preserves the secret in that same slot. Recorder status reports the FFmpeg blocker separately from OneDrive upload status. The **Advanced configuration** JSON editor and redacted export are still available; full URLs are intentionally absent from exports, including query parameters. Do not reorder slots during import.
4. In Android battery optimization settings exempt the app if allowed. On Xiaomi/Huawei/Oppo enable autostart and disable aggressive battery restrictions; on Samsung check sleeping-app lists. Settings vary by firmware. Boot/start and alarm recovery are best effort, not a 60-second availability guarantee. **Force-stop is not process death**: relaunch manually after force-stop. Alarm delivery in Doze may be deferred. Test actual OEM behavior. Do not force-stop as a watchdog test.

## Personal OneDrive registration

Microsoft Entra → App registrations → New registration → **Personal Microsoft accounts only**. Copy the Application (client) ID (not a tenant ID or secret). Authentication → Advanced settings → **Allow public client flows: Yes**. API permissions → Microsoft Graph → delegated `Files.ReadWrite`, `User.Read`, `offline_access`. No client secret should be provisioned on a public client. Enter `clientId` in config or set `entraClientId` in Gradle properties before building. Select **Request device code**. Open the Microsoft verification URI shown on your trusted PC, enter the code, inspect the requested permissions and account, consent, and wait for `LINKED`. Codes expire; the app reissues them while waiting. Only enter a code you requested yourself. `REAUTH_REQUIRED` means obtain a new code. Don't use an account containing important footage for initial retention tests. This app can permanently delete files under its managed camera folders.

OAuth uses the consumers v2 endpoints; refresh tokens and preauthenticated upload URLs are stored encrypted. A failed key unwrap invalidates saved cloud credentials. If the wrapper cannot be regenerated, a mode-0600 app-private key file is used and the admin UI warns about the reduced protection. The config file contains RTSP credentials in app-private storage; backup is disabled. Web sign-out closes the admin session, not the OneDrive authorization. For full decommissioning revoke Microsoft consent and clear local app data. Changing the client ID invalidates stored authorization.

## Choose the camera stream

In the camera's own admin UI explicitly enable a low-rate secondary stream. Start at H.264, 640×360, 10–15 fps, keyframes every 2 seconds and ~220 kbps video to leave room for audio and TS overhead. Typical vendor **hints**, not identity tests: Hikvision Video → Sub-Stream and `/Streaming/Channels/102`; Dahua Encode → Sub Stream and `subtype=1`; Reolink `_sub`; Tapo `/stream2` (usually `/stream1` is main). No main fallback. A low-bitrate main stream cannot be distinguished from a sub-stream by measuring bytes alone: the operator must choose the actual lowest sub-stream. If no sub-stream exists leave the camera disabled. A 512 kbps encoder setting can exceed the 512 kbps TS cap after audio/container overhead.

Camera status changes from MEASURING to RECORDING only after the initial 60-second sample and a keyframe. Test bad resolution and excess bitrate separately. Over-cap stops capture unless explicitly allowed. A blocked slot probes again after 30 minutes; a recently measured slot can resume at a keyframe after a reconnect. Live/snapshot/VOD read the pooled recorder output; decoding a JPEG does not open RTSP. Audio may require a **sequential** restart to select copy after learning the input codec. The initial conservative mode encodes to AAC. `-loglevel info` is deliberate: at `error` FFmpeg normally does not emit the required stream descriptions. Recorder stderr is parsed and discarded, never returned verbatim. URL credentials may still be visible to privileged process inspectors on the box.

## WAN access and name resolution

No inbound connection through cellular CGNAT should be assumed. Prefer VPN access to the LAN, with a supported VPN endpoint on the **router** or another maintained host. Do not assume current WireGuard/Tailscale Android clients install on Android 5; confirm the specific client's minimum OS, update path and OEM VPN support before choosing an on-box client. The 100.64/10 range alone does not prove VPN encryption. Use private RTSP over the protected camera network; hostname substitution is optional for virtual-host cameras. This distribution has no RTSPS support.

## Capacity and data loss

Using decimal SI rates, **4 × 256 kbps = 1.024 Mbps = 11.0592 GB/day**, or 7.3728 GB for a 16-hour closed interval. At exactly 1 Mbps these round to the often quoted 10.8 GB/day and 7.2 GB. Four ten-minute clips at 256 kbps total **76.8 MB (73.2 MiB)** before pool headroom. A free 5 GB lasts ~10.85 h at 4×256 or ~5.43 h at 4×512, ignoring other items and overhead. The planner uses measured TS rates, including audio, not the camera label. Require 2× upload headroom. `freeQuotaHours` is time to fill currently free bytes, not the age of your oldest clip; rotation can extend operating time but not stored history. `maxTotalMB` applies **per camera**. Keep fewer hours, reduce bitrate, increase cloud capacity, or reduce camera count when infeasible.

Continuous mode is `windows:""`, at all times including midnight. Window examples: `23:00-07:00` or `01:00-03:00,19:00-22:00`, endpoints half-open. Normal continuous recording uses no local clip files; disk writes for tokens/config/session metadata still occur. Pressure can spill even during a slow but successful upload. Set spoolMB to 0 to drop rather than spill new clips. Backpressure cannot make finite memory lossless. Unsealed and ready RAM clips are volatile; power failure can lose the **whole backlog**. Clip fsync and a rename do not turn RAM footage into a crash-proof journal. See limitations before a long run.

## Tests and source map

`tests/run.sh` uses a host JDK and exercises production Pool, Window and Ts code without Android dependencies. `tests/make-fixtures.sh` requires a desktop FFmpeg supporting libx264/libx265; generated clips are not included. `ACCEPTANCE.md` is a device procedure, not a pass report. `COVERAGE.md` maps required groups to source and missing behavior. The four phase labels identify source groups of **one integrated module**, not four verified build snapshots.
