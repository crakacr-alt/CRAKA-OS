#!/usr/bin/env bash
set -euo pipefail
root=$(cd "$(dirname "$0")/.." && pwd)
tmp=$(mktemp -d)
trap 'rm -rf -- "$tmp"' EXIT
cat > "$tmp/aapt" <<'MOCK'
#!/usr/bin/env bash
read -r package code cert < "$3"
printf "package: name='%s' versionCode='%s' versionName='test'\n" "$package" "$code"
MOCK
cat > "$tmp/apksigner" <<'MOCK'
#!/usr/bin/env bash
read -r package code cert < "$3"
[[ "$cert" != invalid ]] || exit 1
printf 'Signer #1 certificate SHA-256 digest: %s\n' "$cert"
MOCK
chmod +x "$tmp/aapt" "$tmp/apksigner"
export AAPT="$tmp/aapt" APKSIGNER="$tmp/apksigner"
a=$(printf '%064d' 1)
b=$(printf '%064d' 2)
printf 'io.craka.os.community 9 %s\n' "$a" > "$tmp/old.apk"
probe() {
  local expected=$1 actual
  shift
  printf '%s %s %s\n' "$@" > "$tmp/new.apk"
  if bash "$root/scripts/check-apk-update.sh" "$tmp/old.apk" "$tmp/new.apk" > "$tmp/result" 2>&1; then
    actual=pass
  else
    actual=fail
  fi
  [[ "$actual" == "$expected" ]] || { cat "$tmp/result"; exit 1; }
}
probe pass io.craka.os.community 10 "$a"
probe pass io.craka.os.community 9 "$a"
probe fail io.craka.os.personal 10 "$a"
probe fail io.craka.os.community 8 "$a"
probe fail io.craka.os.community 10 "$b"
probe fail io.craka.os.community 10 invalid
probe fail io.craka.os.community invalid "$a"
echo "7 APK update preflight mock cases passed."
