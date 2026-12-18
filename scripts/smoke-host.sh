#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
[[ $# == 1 ]] || { echo "Usage: scripts/smoke-host.sh /path/to/chat.gguf" >&2; exit 2; }
: "${JAVA_HOME:?Set JAVA_HOME to JDK 17 or newer}"
MODEL="$(realpath "$1")"
REV="$(tr -d '\r\n' < third_party/llama.cpp.rev)"
bash scripts/ensure-engine.sh
ENGINE="$PWD/build/upstream/llama.cpp-$REV"
if [[ ! -f "$ENGINE/CMakeLists.txt" ]]; then mkdir -p build/upstream; tar -xzf "third_party/llama.cpp-$REV.tar.gz" -C build/upstream; fi
OS="$(uname -s | tr '[:upper:]' '[:lower:]')"
CXXFLAGS="${CXXFLAGS:-} -I$JAVA_HOME/include -I$JAVA_HOME/include/$OS" cmake -S app/src/main/cpp -B build/smoke-native -GNinja -DENGINE_SOURCE="$ENGINE" -DCMAKE_BUILD_TYPE=Release
cmake --build build/smoke-native --target offllm --parallel "${OFFLLM_JOBS:-4}"
mkdir -p build/smoke-java
javac -d build/smoke-java scripts/smoke/*.java
java -Djava.library.path="$PWD/build/smoke-native" -cp build/smoke-java app.offllm.ChatSmoke "$MODEL"
