#!/bin/bash
# Cross-compile minimal, audio-only ffprobe.exe for Windows x64 (mingw-w64).
# Output: ./out/ffprobe.exe
# Copy them into src/main/resources/rhythmc_maker/native/windows-x86_64/
set -e

HERE="$(cd "$(dirname "$0")" && pwd)"
WORK="${HERE}/.build"
mkdir -p "${WORK}"
cd "${WORK}"

FFVER=6.1.1

echo "== FFmpeg source =="
[ -f "ffmpeg-${FFVER}.tar.xz" ] || wget -q --show-progress "https://ffmpeg.org/releases/ffmpeg-${FFVER}.tar.xz"
[ -d "ffmpeg-${FFVER}" ] || tar xf "ffmpeg-${FFVER}.tar.xz"

cd "ffmpeg-${FFVER}"
echo "== configure =="
./configure \
  --prefix="${HERE}/out" \
  --cross-prefix=x86_64-w64-mingw32- \
  --target-os=mingw32 --arch=x86_64 --enable-cross-compile --host-cc=gcc \
  --pkg-config=pkg-config --disable-autodetect \
  --disable-everything --enable-small --disable-network --disable-doc \
  --enable-avdevice --enable-indev=lavfi --disable-postproc \
  --disable-programs --enable-ffprobe --disable-ffmpeg \
  --enable-protocol=file,pipe \
  --enable-demuxer=lavfi,mov,mp3,flac,ogg,wav,aac,matroska \
  --enable-decoder=mp3,mp3float,flac,vorbis,opus,aac,alac,pcm_s16le,pcm_s24le,pcm_s32le,pcm_u8,pcm_f32le,pcm_f64le \
  --enable-parser=mpegaudio,flac,vorbis,opus,aac \
  --enable-filter=movie,amovie,aresample,asetrate,asetnsamples,anull,anullsink,abuffer,abuffersink,highpass,bandpass,aspectralstats,volume,aformat,format,copy,afifo \
  --extra-cflags="-O2" \
  --extra-ldflags="-static -static-libgcc"

echo "== make =="
make -j"$(nproc)"

mkdir -p "${HERE}/out"
cp -f ffprobe.exe "${HERE}/out/"
ls -la "${HERE}/out/"
echo "DONE -> ${HERE}/out/"
