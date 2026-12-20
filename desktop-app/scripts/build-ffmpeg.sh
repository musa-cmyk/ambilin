#!/usr/bin/env bash
# Builds Ambilin's slim FFmpeg for Windows (x64) on Ubuntu with MinGW: only the parts Ambilin uses,
# plus LAME (MP3) and Schannel (HTTPS, built into Windows). Result: ~4 MB instead of ~100 MB.
# Usage: scripts/build-ffmpeg.sh <output-dir>
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
OUT="$(mkdir -p "${1:?output dir}" && cd "$1" && pwd)"
FF_VER=7.1.1
LAME_VER=3.100
HOST=x86_64-w64-mingw32
WORK="$(mktemp -d)"
PREFIX="$WORK/prefix"
JOBS="$(nproc)"

sudo apt-get update -qq
sudo apt-get install -y -qq mingw-w64 nasm pkg-config make curl xz-utils >/dev/null

cd "$WORK"
curl -fsSL -o lame.tar.gz "https://downloads.sourceforge.net/project/lame/lame/$LAME_VER/lame-$LAME_VER.tar.gz"
tar xzf lame.tar.gz
cd "lame-$LAME_VER"
./configure -q --host="$HOST" --prefix="$PREFIX" --enable-static --disable-shared \
  --disable-frontend --disable-decoder --disable-gtktest --enable-nasm
make -s -j"$JOBS"
make -s install

cd "$WORK"
curl -fsSL -o ffmpeg.tar.xz "https://ffmpeg.org/releases/ffmpeg-$FF_VER.tar.xz"
tar xJf ffmpeg.tar.xz
cd "ffmpeg-$FF_VER"
# shellcheck source=ffmpeg-components.sh
source "$HERE/ffmpeg-components.sh"
./configure --prefix="$PREFIX" --arch=x86_64 --target-os=mingw32 --cross-prefix="$HOST-" --enable-cross-compile \
  --pkg-config=pkg-config --pkg-config-flags=--static \
  --extra-cflags="-I$PREFIX/include" --extra-ldflags="-L$PREFIX/lib -static -static-libgcc" \
  "${FF_COMPONENTS[@]}" \
  --enable-w32threads --enable-schannel --enable-libmp3lame --enable-encoder=libmp3lame \
  | tail -n 25
make -j"$JOBS" ffmpeg
"$HOST-strip" ffmpeg.exe
cp ffmpeg.exe "$OUT/"
cp COPYING.LGPLv2.1 "$OUT/FFMPEG-LICENSE.txt"
ls -la "$OUT"
