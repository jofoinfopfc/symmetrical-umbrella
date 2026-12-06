# Build and install the camera fix

**This is the complete project source, not a compiled APK.** It does not include Android SDK/NDK tools or compiled FFmpeg binaries. The HLS player and its license are retained from `OneDriveRtspAdmin-fixed.zip`. The first build requires Internet access. The supplied project’s debug bypass and `-PskipFfmpegCheck` opt-out are removed. Do not use an old APK or bypass media preparation: the installed app needs a real, executable FFmpeg for its ABI.

## Easiest on Windows: build with GitHub Actions

1. Extract the ZIP and commit the **contents** of `OneDriveRtspAdmin/` to the root of a GitHub repository you control. Include `.github/workflows/android.yml`; don't commit credentials or an APK signing key.
2. Push, or use **Actions → Build APK and prepared project → Run workflow**.
3. Download the **OneDriveRtspAdmin-delivery** artifact after the job succeeds. Install `OneDriveRtspAdmin-debug.apk`. The artifact also has an unsigned release APK and `OneDriveRtspAdmin-prepared-project.zip` for Android Studio. The prepared ZIP includes the official Gradle wrapper, both ARM executables, and the local HLS player. Extract it in full, including `.media/ffmpeg.version`, and open the project root in Studio with JDK 17 and Android SDK platform 34.

## Linux x86-64 or macOS: build locally

Install JDK 17, Android SDK platform 34, build-tools 34.0.0, NDK (Side by side) **26.3.11579264**, Git, Make, Python 3, Node.js/npm, tar, curl, unzip and a standard Unix shell/toolset. On Apple Silicon the NDK host tools may need Rosetta. Use a Linux filesystem if building under WSL2.

```sh
export ANDROID_HOME=/path/to/Android/Sdk
bash scripts/build-all.sh
```

The full build runs host checks, builds both APK variants, checks both APKs for native ARM/ARM64 FFmpeg and player files, verifies the debug signature, and writes `dist/`. For a direct debug build use `bash gradlew :app:assembleDebug`. Gradle now prepares both ABIs and the HLS player automatically when inputs are missing. The full build is recommended for first-time installs. To rebuild native inputs manually, run `bash scripts/build-ffmpeg.sh` with `ANDROID_HOME` set. Set `ANDROID_NDK_HOME` only to override the default side-by-side NDK path. If the preparation step fails, fix the **first** error in `:app:prepareNativeMedia` or `:app:prepareWebMedia`, then rerun the build.

## Upgrade and add your first camera

1. `adb install -r dist/OneDriveRtspAdmin-debug.apk` (or give `adb` the path to the downloaded APK). An in-place upgrade requires the **same signing key** as the already installed `com.odrtsp.admin`. GitHub CI debug keys are normally different from local debug keys and can change between runs. If Android rejects the signature, build/sign with the original key; uninstalling deletes local settings, credentials, and spool footage. A redacted export does not include camera URLs.
2. Open **RTSP Admin** on the box, set a local password if needed, and reload the admin page on a trusted LAN or VPN. Check that **Recorder & capacity** shows `"ffmpeg": "OK"`. If `ffmpeg` stays unavailable, confirm the page header says **Installed app version: 0.1.2** (reload the page after installing) and that the APK passed `python3 scripts/check-apk.py path/to.apk`.
3. In **Add or edit a camera**, select a slot, paste its actual `rtsp://` sub-stream URL, leave **Enabled** checked, and click **Save camera**. On a later edit, leaving the URL blank preserves the stored URL. The recorder reconciles within its next supervisor cycle (normally within 15 seconds), then measures for about 60 seconds and waits for a keyframe. The camera must be reachable **from the Android box**, not only from your browser.
4. `NOT_LINKED` refers to OneDrive uploads, not camera configuration or local start. Link OneDrive separately. Don't post your RTSP URLs, passwords or account codes when sharing errors.

**Verification:** Camera-form JavaScript tests and shell/static checks were run in the authoring sandbox. The Android SDK/NDK/JDK and a device were not available there, so no APK or device results are claimed. CI or your local Android build must still succeed; see `ACCEPTANCE.md` for device checks.
