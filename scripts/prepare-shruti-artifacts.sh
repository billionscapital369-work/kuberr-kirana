#!/usr/bin/env bash
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
model_dir="$root/app/src/main/assets/models"
needle_dir="$root/app/src/main/cpp/third_party/needle"
mkdir -p "$model_dir" "$needle_dir"

fetch_verify() {
    local path="$1" bytes="$2" sha="$3" url="$4" label="$5"
    local tmp="$path.download-part"
    rm -f "$tmp"
    curl -fL --retry 3 --connect-timeout 15 --max-time 300 "$url" -o "$tmp"
    local actual_bytes actual_sha
    actual_bytes="$(wc -c < "$tmp" | tr -d ' ')"
    actual_sha="$(sha256sum "$tmp" | cut -d ' ' -f 1)"
    if [[ "$actual_bytes" != "$bytes" || "$actual_sha" != "$sha" ]]; then
        rm -f "$tmp"
        echo "$label failed pinned size/SHA-256 verification." >&2
        echo "Expected: $bytes bytes / $sha" >&2
        echo "Actual:   $actual_bytes bytes / $actual_sha" >&2
        exit 1
    fi
    mv "$tmp" "$path"
    echo "VERIFIED $label: $actual_bytes bytes / $actual_sha"
}

fetch_verify \
    "$model_dir/shruti-kannada.cact" \
    29742447 \
    "492cdfdea934061edfefd14f2bd1e0255468adc8d0f0e3e9c2847cee69d5d5d8" \
    "https://huggingface.co/udgamlabs/shruti-kannada/resolve/be571b8edb6f565934c83277b4ee2c5d491a8f75/shruti-kannada.cact" \
    "Shruti Kannada model"

fetch_verify \
    "$needle_dir/libneedle.a" \
    2172494 \
    "4522a16eebaaf569ebacd0ac682712a8d91acc88a2a50a44fd65f332c8ebfdbb" \
    "https://huggingface.co/Cactus-Compute/needle3/resolve/80896a6582ec288abc3f39d0026e931975926c60/android-arm64/libneedle.a" \
    "Cactus Needle ARM64 static library"

test -s "$needle_dir/needle.h"
grep -q "needle_stream_transcribe_process" "$needle_dir/needle.h"
sha256sum "$needle_dir/needle.h"
echo "VERIFIED pinned Needle header API declaration"
