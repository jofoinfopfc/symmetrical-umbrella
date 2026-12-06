#!/usr/bin/env bash
set -euo pipefail
root=$(cd "$(dirname "$0")/.." && pwd); cd "$root"
ndk_version=26.3.11579264
sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
if [[ -z ${ANDROID_NDK_HOME:-} && -z $sdk ]]; then
 echo 'Set ANDROID_HOME to your Android SDK or ANDROID_NDK_HOME to NDK 26.3.11579264.' >&2; exit 1
fi
ndk=${ANDROID_NDK_HOME:-$sdk/ndk/$ndk_version}
if ! grep -Eq '^Pkg.Revision[[:space:]]*=[[:space:]]*26\.3\.11579264[[:space:]]*$' "$ndk/source.properties"; then
 echo "Install NDK $ndk_version in Android Studio SDK Manager (NDK Side by side), or set ANDROID_NDK_HOME. Checked: $ndk" >&2; exit 1
fi
for tool in git make python3; do command -v "$tool" >/dev/null || { echo "Missing $tool" >&2; exit 1; }; done
case $(uname -s) in Linux) host=linux-x86_64;; Darwin) host=darwin-x86_64;; *) echo 'Use Linux or macOS'; exit 1;; esac
tools="$(cd "$ndk" && pwd)/toolchains/llvm/prebuilt/$host/bin"
if [[ ! -x $tools/aarch64-linux-android21-clang ]]; then
 echo "Unsupported host or incomplete NDK: $tools" >&2; exit 1
fi
mkdir -p .build .media; rm -f .media/ffmpeg.version; cd .build
version=$(sed -n 's/^ffmpegVersion=//p' "$root/gradle.properties" | tr -d '\r'); [[ "$version" =~ ^[0-9]+(\.[0-9]+)+$ ]]
source_dir="ffmpeg-$version"
if [[ ! -d $source_dir ]]; then git clone --depth 1 --branch "n$version" https://github.com/FFmpeg/FFmpeg.git "$source_dir"; fi
git -C "$source_dir" diff --quiet HEAD; test "$(git -C "$source_dir" describe --tags --exact-match)" = "n$version"
for pair in armeabi-v7a:arm:armv7a-linux-androideabi arm64-v8a:aarch64:aarch64-linux-android; do
 IFS=: read -r abi arch triple <<< "$pair"
 # Each ABI build starts with a fresh configure/make tree, reusing only the pinned checkout.
 rm -rf -- "$source_dir-$abi"
 mkdir -p "$source_dir-$abi"; cd "$source_dir-$abi"
 python3 "$root/scripts/ndk-main.py" pdeath.c
 "$tools/${triple}21-clang" -fPIE -c pdeath.c -o pdeath.o
 ../"$source_dir"/configure --target-os=android --arch="$arch" --enable-cross-compile --cc="$tools/${triple}21-clang" --cxx="$tools/${triple}21-clang++" --ar="$tools/llvm-ar" --ranlib="$tools/llvm-ranlib" --nm="$tools/llvm-nm" --strip="$tools/llvm-strip" --disable-autodetect --disable-asm --disable-shared --enable-static --enable-pic --extra-cflags=-fPIE --extra-ldexeflags="-pie -Wl,-z,max-page-size=16384" --disable-doc --disable-debug --disable-ffplay --disable-ffprobe --disable-avdevice --disable-everything --enable-ffmpeg --enable-network --enable-protocol=tcp,udp,rtp,pipe --enable-demuxer=rtsp,rtp,sdp,mpegts --enable-muxer=mpegts,image2pipe --enable-decoder=h264,hevc,aac,pcm_alaw,pcm_mulaw,opus,mp3,ac3 --enable-encoder=aac,mjpeg --enable-parser=h264,hevc,aac,mpegaudio,ac3,opus --enable-bsf=h264_mp4toannexb,hevc_mp4toannexb,aac_adtstoasc,dump_extra --enable-filter=aresample,aformat,anull,null,format,scale
 # ld uses this object only when linking the ffmpeg executable.
 printf '\nLDEXEFLAGS += -Wl,--wrap=main pdeath.o\n' >> ffbuild/config.mak
 make -j"${JOBS:-4}" ffmpeg; dest="$root/app/src/main/jniLibs/$abi"; mkdir -p "$dest"; install -m 755 ffmpeg "$dest/libffmpeg.so.tmp"; mv -f "$dest/libffmpeg.so.tmp" "$dest/libffmpeg.so"; cd ..
done
mkdir -p "$root/app/src/main/assets/licenses"
cp "$source_dir/COPYING.LGPLv2.1" "$root/app/src/main/assets/licenses/ffmpeg.txt"
printf '%s\n' "$version" > "$root/.media/ffmpeg.version.tmp"
mv -f "$root/.media/ffmpeg.version.tmp" "$root/.media/ffmpeg.version"
