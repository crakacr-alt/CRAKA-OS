#!/bin/bash
set -euo pipefail

dir="$HOME/.local/share/craka-ai"
mkdir -p "$dir"
cd "$dir"

fetch() {
    local url="$1" digest="$2" name="$3"
    if test -f "$name" && printf '%s  %s\n' "$digest" "$name" | sha256sum --status -c -; then
        return
    fi
    if ! curl --fail --location --retry 2 --connect-timeout 15 --continue-at - --output "$name.part" "$url"; then
        curl --fail --location --retry 2 --connect-timeout 15 --output "$name.part" "$url"
    fi
    if ! printf '%s  %s\n' "$digest" "$name.part" | sha256sum --status -c -; then
        unlink "$name.part"
        return 1
    fi
    mv -f "$name.part" "$name"
}

fetch 'https://github.com/ggml-org/llama.cpp/releases/download/b12969/llama-b12969-bin-ubuntu-arm64.tar.gz' \
    'fb1c8c29ffc6c9caa23ada6b3c0263179e74f49a79f6332195ac2c9a6e159a0a' 'llama.tar.gz'
if ! test -x llama-b12969/llama-server; then
    tar -xf llama.tar.gz
    test -x llama-b12969/llama-server
fi

if test -f model-1.ready && test -f model.gguf; then
    exit 0
fi

fetch 'https://huggingface.co/ggml-org/Qwen3.5-0.8B-GGUF/resolve/1c0b5292de5ccd62235595d1557c0d70d46c3d9d/Qwen3.5-0.8B-Q4_0.gguf' \
    '57d1997790d1744fba5b40a7317df71ea5e2acee28c47e78f0cce39c0703f8cf' 'qwen3.5-0.8b.gguf'
