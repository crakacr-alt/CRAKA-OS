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

if [[ ${1:-} == --engine-only ]]; then
    exit 0
fi

fetch 'https://huggingface.co/Qwen/Qwen2.5-Coder-1.5B-Instruct-GGUF/resolve/f86cb2c1fa58255f8052cc32aeede1b7482d4361/qwen2.5-coder-1.5b-instruct-q4_k_m.gguf' \
    'cc324af070c2ecbfd324a30884d2f951a7ff756aba85cb811a6ec436933bb046' 'model.gguf'
touch model-1.ready
