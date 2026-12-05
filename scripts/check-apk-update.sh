#!/usr/bin/env bash
set -euo pipefail
export LC_ALL=C

old=${1:?usage: check-apk-update.sh installed-base.apk candidate.apk}
new=${2:?usage: check-apk-update.sh installed-base.apk candidate.apk}

fail() { printf '%s\n' "$*" >&2; exit 1; }

identity() {
  local data package code
  data=$("${AAPT:-aapt}" dump badging "$1") || return 1
  package=$(sed -n "s/^package: name='\([^']*\)'.*/\1/p" <<< "$data")
  code=$(sed -n "s/^package: .*versionCode='\([0-9]*\)'.*/\1/p" <<< "$data")
  [[ "$package" =~ ^[a-zA-Z0-9_.]+$ && "$code" =~ ^[0-9]{1,10}$ ]] || return 1
  printf '%s %s\n' "$package" "$code"
}

certificates() {
  local output digests digest
  output=$("${APKSIGNER:-apksigner}" verify --print-certs "$1") || return 1
  digests=$(sed -n 's/^Signer #[0-9][0-9]* certificate SHA-256 digest: //p' <<< "$output")
  [[ -n "$digests" ]] || return 1
  while IFS= read -r digest; do
    [[ "$digest" =~ ^[a-fA-F0-9]{64}$ ]] || return 1
  done <<< "$digests"
  printf '%s\n' "$digests" | tr '[:upper:]' '[:lower:]' | sort -u
}

[[ -f "$old" && -f "$new" ]] || fail "Both APK files must exist."
old_identity=$(identity "$old") || fail "Could not read installed APK identity."
new_identity=$(identity "$new") || fail "Could not read candidate APK identity."
read -r old_package old_code <<< "$old_identity"
read -r new_package new_code <<< "$new_identity"
[[ "$old_package" == "$new_package" ]] || fail "Application IDs differ; refusing update."
(( 10#$new_code >= 10#$old_code )) || fail "Candidate versionCode is lower; refusing downgrade."
old_certs=$(certificates "$old") || fail "Installed APK signature verification failed."
new_certs=$(certificates "$new") || fail "Candidate APK signature verification failed."
[[ "$old_certs" == "$new_certs" ]] || fail "Signing certificate differs; do not uninstall or replace the existing app."
printf 'Package: %s\nVersion code: %s -> %s\nMatching signing certificate SHA-256:\n%s\n' "$new_package" "$old_code" "$new_code" "$new_certs"
printf 'Preflight passed; this does not establish device compatibility or data migration safety.\n'
