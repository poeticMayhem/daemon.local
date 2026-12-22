#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
REV="$(tr -d '\r\n' < third_party/llama.cpp.rev)"
ARC="$PWD/third_party/llama.cpp-${REV}.tar.gz"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
NDK="${ANDROID_NDK_HOME:-${SDK}/ndk/28.2.13676358}"
CMAKE="${CMAKE:-cmake}"
NINJA="${NINJA:-ninja}"
ABI="${OFFLLM_ABI:-arm64-v8a}"
case "$ABI" in arm64-v8a|x86_64) ;; *) echo "Unsupported ABI: $ABI" >&2; exit 1;; esac
[[ -f "$NDK/build/cmake/android.toolchain.cmake" ]] || { echo "Install NDK 28.2.13676358 or set ANDROID_NDK_HOME." >&2; exit 1; }
bash scripts/ensure-engine.sh
ENGINE="$PWD/build/upstream/llama.cpp-$REV"
if [[ ! -f "$ENGINE/CMakeLists.txt" ]]; then mkdir -p build/upstream; tar -xzf "$ARC" -C build/upstream; fi
"$CMAKE" -S app/src/main/cpp -B "build/engine-$ABI" -GNinja -DCMAKE_MAKE_PROGRAM="$(command -v "$NINJA")" \
    -DCMAKE_BUILD_TYPE=Release -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI="$ABI" -DANDROID_PLATFORM=android-26 -DANDROID_STL=c++_static -DENGINE_SOURCE="$ENGINE" \
    -DOFFLLM_ARM_ARCH="${OFFLLM_ARM_ARCH:-}"
"$CMAKE" --build "build/engine-$ABI" --target offllm --parallel "${OFFLLM_JOBS:-4}"
mkdir -p "app/build/offllm-libs/$ABI"
cp "build/engine-$ABI/liboffllm.so" "app/build/offllm-libs/$ABI/"
for STRIP in "$NDK"/toolchains/llvm/prebuilt/*/bin/llvm-strip; do
    if [[ -x "$STRIP" ]]; then "$STRIP" --strip-unneeded "app/build/offllm-libs/$ABI/liboffllm.so"; break; fi
done
./gradlew :app:assembleDebug :app:testDebugUnitTest "$@"
echo "Test APK: app/build/outputs/apk/debug/app-debug.apk"
