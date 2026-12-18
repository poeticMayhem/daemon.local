#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
REV="$(tr -d '\r\n' < third_party/llama.cpp.rev)"
[[ "$REV" =~ ^[a-f0-9]{40}$ ]] || { echo "Invalid llama.cpp pin" >&2; exit 1; }
ARC="$PWD/third_party/llama.cpp-$REV.tar.gz"
verify_archive() {
    python3 - "$1" third_party/llama.cpp.sha256 <<'PY'
import hashlib, pathlib, sys
expected = pathlib.Path(sys.argv[2]).read_text().split()[0]
digest = hashlib.sha256()
with open(sys.argv[1], 'rb') as source:
    for block in iter(lambda: source.read(1024*1024), b''):
        digest.update(block)
if digest.hexdigest() != expected:
    raise SystemExit("llama.cpp archive checksum mismatch")
PY
}
if [[ ! -f "$ARC" ]]; then
    temp="$(mktemp "$ARC.tmp.XXXXXX")"
    trap 'rm -f -- "$temp"' EXIT
    curl -fLsS --retry 2 --connect-timeout 20 \
        "https://codeload.github.com/ggml-org/llama.cpp/tar.gz/$REV" -o "$temp"
    verify_archive "$temp"
    mv -- "$temp" "$ARC"
else
    verify_archive "$ARC"
fi
