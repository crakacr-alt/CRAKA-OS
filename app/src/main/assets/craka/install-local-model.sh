#!/bin/bash
set -euo pipefail

case "${1:-}" in
    ""|--engine-only) ;;
    *) printf 'Unknown installer argument: %s\n' "$1" >&2; exit 2 ;;
esac

dir="$HOME/.local/share/craka-ai"
mkdir -p "$dir"
cd "$dir"

fetch() {
    local url="$1" digest="$2" name="$3"
    local partial="${4:-$name.part}"
    if test -f "$name" && printf '%s  %s\n' "$digest" "$name" | sha256sum --status -c -; then
        return
    fi
    if ! curl --fail --location --retry 2 --connect-timeout 15 --continue-at - --output "$partial" "$url"; then
        curl --fail --location --retry 2 --connect-timeout 15 --output "$partial" "$url"
    fi
    if ! printf '%s  %s\n' "$digest" "$partial" | sha256sum --status -c -; then
        unlink "$partial"
        return 1
    fi
    mv -fT -- "$partial" "$name"
}

engine=llama-b12969
engine_works() {
    local path="$PWD/$1"
    test -f "$path/llama-server" && test -x "$path/llama-server" &&
        LD_LIBRARY_PATH="$path" "$path/llama-server" --version
}

if ! engine_works "$engine" >/dev/null 2>&1; then
    staging="$(mktemp -d ".${engine}.staging.XXXXXX")"
    trap 'rm -rf -- "$staging"' EXIT
    fetch 'https://github.com/ggml-org/llama.cpp/releases/download/b12969/llama-b12969-bin-ubuntu-arm64.tar.gz' \
        'fb1c8c29ffc6c9caa23ada6b3c0263179e74f49a79f6332195ac2c9a6e159a0a' 'llama.tar.gz'
    tar -xf llama.tar.gz -C "$staging"
    engine_works "$staging/$engine"
    if test -e "$engine" || test -L "$engine"; then
        backup="$(mktemp -d ".${engine}.incomplete.XXXXXX")"
        mv -T -- "$engine" "$backup/$engine"
    fi
    mv -T -- "$staging/$engine" "$engine"
fi

if test "${1:-}" = --engine-only; then
    exit 0
fi

if test -f model-1.ready && test -f model.gguf; then
    exit 0
fi

fetch 'https://huggingface.co/ggml-org/Qwen3.5-0.8B-GGUF/resolve/1c0b5292de5ccd62235595d1557c0d70d46c3d9d/Qwen3.5-0.8B-Q4_0.gguf' \
    '57d1997790d1744fba5b40a7317df71ea5e2acee28c47e78f0cce39c0703f8cf' 'qwen3.5-0.8b.gguf' 'qwen3.5-0.8b.gguf.bootstrap.part'
