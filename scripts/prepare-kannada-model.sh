#!/usr/bin/env bash
set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
model_path="$repo_root/app/src/main/assets/kannada-indicconformer/model.int8.onnx"
model_dir="$(dirname "$model_path")"
expected_bytes=140337395
expected_sha256=16d950f36cfdb01eecc827dfa7b153562fff7e0aa4a81f6fe3011fa061a352d2
model_url="https://huggingface.co/mobilebytesensei/betterflow-indicconformer-ctc/resolve/6afe42b0c7f9697031e933bec1e63f29e58e167b/kn/model.int8.onnx"

mkdir -p "$model_dir"
if [[ -f "$model_path" ]]; then
    actual_sha256="$(sha256sum "$model_path" | cut -d ' ' -f 1)"
    actual_bytes="$(wc -c < "$model_path")"
    if [[ "$actual_sha256" == "$expected_sha256" && "$actual_bytes" -eq "$expected_bytes" ]]; then
        exit 0
    fi
fi

temporary_path="$model_path.download-part"
trap 'rm -f "$temporary_path"' EXIT
curl -fL --retry 3 --connect-timeout 15 --max-time 300 "$model_url" -o "$temporary_path"
actual_sha256="$(sha256sum "$temporary_path" | cut -d ' ' -f 1)"
actual_bytes="$(wc -c < "$temporary_path")"
if [[ "$actual_sha256" != "$expected_sha256" || "$actual_bytes" -ne "$expected_bytes" ]]; then
    echo "Kannada model did not match the pinned byte count and SHA-256." >&2
    exit 1
fi
mv "$temporary_path" "$model_path"
trap - EXIT
