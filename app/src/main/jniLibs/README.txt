Android FFmpeg executables are generated here by :app:prepareNativeMedia.
For a manual build run bash scripts/build-ffmpeg.sh with Android NDK 26.3.11579264.
Both debug and release builds require these generated files:
  armeabi-v7a/libffmpeg.so
  arm64-v8a/libffmpeg.so
Do not use host FFmpeg binaries, JNI libraries, or placeholder files.
See BUILD-FIRST.md; there is no missing-FFmpeg bypass.
