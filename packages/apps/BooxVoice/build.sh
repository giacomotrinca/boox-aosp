#!/usr/bin/env bash
# Fetches whisper.cpp and its models, and builds the native part of the app into out/apk.
# Then: tools/app-apk.sh BooxVoice
set -euo pipefail
cd "$(dirname "$0")"
COMMIT=c331e9c # whisper.cpp
: "${NDK:?set NDK to the folder of an Android NDK, r27 or later}"
mkdir -p out/apk/lib/arm64-v8a out/apk/assets
if [ ! -d out/whisper.cpp ]; then
  git clone -q https://github.com/ggml-org/whisper.cpp out/whisper.cpp
  git -C out/whisper.cpp checkout -q $COMMIT
fi
W=$PWD/out/whisper.cpp
if [ ! -f out/apk/assets/small.bin ]; then # 8 bits: here it is twice as fast as the 5-bit models
  cmake -S "$W" -B out/host -G Ninja -DCMAKE_BUILD_TYPE=Release -DBUILD_SHARED_LIBS=OFF > /dev/null
  ninja -C out/host whisper-quantize | tail -1
  for m in base small; do
    curl -fL -o out/$m.bin https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-$m.bin
    out/host/bin/whisper-quantize out/$m.bin out/apk/assets/$m.bin q8_0 > /dev/null
    rm out/$m.bin
  done
  curl -fL -o out/apk/assets/speech.bin \
    https://huggingface.co/ggml-org/whisper-vad/resolve/main/ggml-silero-v5.1.2.bin
fi
cmake -S jni -B out/arm64 -G Ninja -DWHISPER_SRC="$W" -DCMAKE_BUILD_TYPE=Release \
  -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-30 > /dev/null
ninja -C out/arm64 booxvoice | tail -1
cp out/arm64/libbooxvoice.so out/apk/lib/arm64-v8a/
ls -l out/apk/*/* out/apk/lib/arm64-v8a
