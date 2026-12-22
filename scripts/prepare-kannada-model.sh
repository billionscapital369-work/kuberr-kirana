#!/usr/bin/env bash
set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
model_dir="$repo_root/app/src/main/assets/kannada-indicconformer"
mkdir -p "$model_dir"

ensure_pinned_file() {
    local path="$1"
    local expected_bytes="$2"
    local expected_sha256="$3"
    local url="$4"
    local label="$5"
    local actual_bytes=""
    local actual_sha256=""
    local temporary_path="$path.download-part"

    if [[ -f "$path" ]]; then
        actual_sha256="$(sha256sum "$path" | cut -d ' ' -f 1)"
        actual_bytes="$(wc -c < "$path")"
        if [[ "$actual_sha256" == "$expected_sha256" && ( "$expected_bytes" -eq 0 || "$actual_bytes" -eq "$expected_bytes" ) ]]; then
            echo "$label already matches its pinned checksum."
            return
        fi
    fi

    rm -f "$temporary_path"
    curl -fL --retry 3 --connect-timeout 15 --max-time 300 "$url" -o "$temporary_path"
    actual_sha256="$(sha256sum "$temporary_path" | cut -d ' ' -f 1)"
    actual_bytes="$(wc -c < "$temporary_path")"
    if [[ "$actual_sha256" != "$expected_sha256" || ( "$expected_bytes" -ne 0 && "$actual_bytes" -ne "$expected_bytes" ) ]]; then
        rm -f "$temporary_path"
        echo "$label did not match the pinned byte count and SHA-256." >&2
        echo "Expected: ${expected_bytes:-size not pinned} bytes / $expected_sha256" >&2
        echo "Actual:   $actual_bytes bytes / $actual_sha256" >&2
        exit 1
    fi
    mv "$temporary_path" "$path"
    echo "$label verified: $actual_bytes bytes / $actual_sha256"
}

revision="6afe42b0c7f9697031e933bec1e63f29e58e167b"
base_url="https://huggingface.co/mobilebytesensei/betterflow-indicconformer-ctc/resolve/$revision/kn"

ensure_pinned_file \
    "$model_dir/model.int8.onnx" \
    140337395 \
    "16d950f36cfdb01eecc827dfa7b153562fff7e0aa4a81f6fe3011fa061a352d2" \
    "$base_url/model.int8.onnx" \
    "Kannada ONNX model"

ensure_pinned_file \
    "$model_dir/tokens.txt" \
    67605 \
    "ee60967630213f31951817ac8b402b92ec18cce80718a24a49b388e56672dfb2" \
    "$base_url/tokens.txt" \
    "Kannada tokenizer"

# Compact Indian English Vosk model. The archive SHA-256 is pinned; the model
# is unpacked into app-private storage on first use and then works fully offline.
english_asset="$repo_root/app/src/main/assets/vosk-model-small-en-in-0.4.zip"
mkdir -p "$(dirname "$english_asset")"
ensure_pinned_file \
    "$english_asset" \
    0 \
    "20663dcac4d5cb783a579c54d98339344a688e4ec6e1b4a4b059fd1235454cc7" \
    "https://huggingface.co/localstack/vosk-models/resolve/main/vosk-model-small-en-in-0.4.zip" \
    "Indian English Vosk model archive"
