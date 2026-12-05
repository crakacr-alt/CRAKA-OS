#!/usr/bin/env bash
# Installs a release APK over the launcher on a phone (data kept) and cold-starts it many times,
# in several languages, failing on any crash, ANR or start that leaves no process.
#
# For before an upload to Play. Run it on a lived-in install: Linux, a coding agent Voice can
# talk to, and settings that aren't the defaults (a Voice speed, a picked theme, widgets); a
# crash at start may show only with a release build there (1.9.0 and 1.9.1). The APK must be
# signed with the key of the build that's there; nothing is uninstalled.
#
#   scripts/release-smoke.sh <adb serial> [apk, default the foss release build] [starts per language, default 10]
set -euo pipefail

serial=${1:?usage: release-smoke.sh <adb serial> [apk] [starts per language]}
apk=${2:-app/build/outputs/apk/foss/release/app-foss-release.apk}
starts=${3:-10}
[[ "$starts" =~ ^[1-9][0-9]*$ ]] || { echo "Starts per language must be a positive integer." >&2; exit 2; }
badging=$("${AAPT:-aapt}" dump badging "$apk")
pkg=$(sed -n "s/^package: name='\([^']*\)'.*/\1/p" <<< "$badging")
[[ "$pkg" =~ ^[a-zA-Z0-9_.]+$ ]] || { echo "No valid application ID found in $apk." >&2; exit 2; }
adb=(adb -s "$serial")
installed=$("${adb[@]}" shell pm path "$pkg" | tr -d '\r')
[[ "$installed" == package:* ]] || { echo "$pkg needs an existing install on $serial." >&2; exit 1; }
installed_base=$(sed -n 's/^package:\(.*\/base\.apk\)$/\1/p' <<< "$installed")
[[ -n "$installed_base" && "$installed_base" != *

before=$("${adb[@]}" shell cmd locale get-app-locales "$pkg" | sed -n 's/.*\[\(.*\)\].*/\1/p')
restore() { "${adb[@]}" shell cmd locale set-app-locales "$pkg" --locales "'$before'" >/dev/null; }
trap restore EXIT

"${adb[@]}" install -r "$apk" | tail -1
package_info=$("${adb[@]}" shell dumpsys package "$pkg")
grep -m1 versionName <<< "$package_info"
resolved=$("${adb[@]}" shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME -p "$pkg" | tr -d '\r')
component=${resolved##*$'\n'}
[[ "$component" == "$pkg/"* && "$component" =~ ^[a-zA-Z0-9_.$/]+$ ]] || { echo "No Home activity found in $pkg." >&2; exit 1; }
started=$("${adb[@]}" shell date +%s | tr -d '\r')
[[ "$started" =~ ^[0-9]+$ ]] || { echo "Could not read the device time." >&2; exit 1; }
dead=0
# The phone's own language, then ones Parakeet knows (pt, de) and ones it doesn't (ja, tr).
for locale in "$before" pt-BR de-DE ja-JP tr-TR; do
  "${adb[@]}" shell cmd locale set-app-locales "$pkg" --locales "'$locale'" >/dev/null
  for _ in $(seq "$starts"); do
    "${adb[@]}" shell am force-stop "$pkg"
    output=$("${adb[@]}" shell am start -W -a android.intent.action.MAIN -c android.intent.category.HOME -n "$component")
    grep -q '^Status: ok' <<< "$output" || { printf '%s\n' "$output" >&2; exit 1; }
    sleep 5
    [ -n "$("${adb[@]}" shell pidof "$pkg" | tr -d '\r')" ] || dead=$((dead + 1))
  done
  echo "${locale:-phone language}: $starts starts"
done

crashes=$("${adb[@]}" logcat -d -b crash -v epoch | awk -v after="$started" '$1 ~ /^[0-9]/ && $1 >= after')
events=$("${adb[@]}" logcat -d -b events -v epoch | awk -v after="$started" '$1 ~ /^[0-9]/ && $1 >= after && /am_anr *:/')
fatal=$(awk -v pkg="$pkg" 'index($0, "Process: " pkg ", PID:") || index($0, "Process: " pkg ":") { count++ } END { print count+0 }' <<< "$crashes")
anr=$(awk -v pkg="$pkg" 'index($0, "," pkg ",") || index($0, "," pkg ":") { count++ } END { print count+0 }' <<< "$events")
echo "crashes: $fatal, ANRs: $anr, starts without a process: $dead"
if [ "$fatal" != 0 ] || [ "$anr" != 0 ] || [ "$dead" != 0 ]; then
  exit 1
fi
\n'* ]] || { echo "Could not identify installed base APK." >&2; exit 1; }
tmp=$(mktemp -d)
trap 'rm -rf -- "$tmp"' EXIT
"${adb[@]}" pull "$installed_base" "$tmp/installed-base.apk" >/dev/null
bash "$(dirname "$0")/check-apk-update.sh" "$tmp/installed-base.apk" "$apk"
rm -rf -- "$tmp"
trap - EXIT

before=$("${adb[@]}" shell cmd locale get-app-locales "$pkg" | sed -n 's/.*\[\(.*\)\].*/\1/p')
restore() { "${adb[@]}" shell cmd locale set-app-locales "$pkg" --locales "'$before'" >/dev/null; }
trap restore EXIT

"${adb[@]}" install -r "$apk" | tail -1
package_info=$("${adb[@]}" shell dumpsys package "$pkg")
grep -m1 versionName <<< "$package_info"
resolved=$("${adb[@]}" shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME -p "$pkg" | tr -d '\r')
component=${resolved##*$'\n'}
[[ "$component" == "$pkg/"* && "$component" =~ ^[a-zA-Z0-9_.$/]+$ ]] || { echo "No Home activity found in $pkg." >&2; exit 1; }
started=$("${adb[@]}" shell date +%s | tr -d '\r')
[[ "$started" =~ ^[0-9]+$ ]] || { echo "Could not read the device time." >&2; exit 1; }
dead=0
# The phone's own language, then ones Parakeet knows (pt, de) and ones it doesn't (ja, tr).
for locale in "$before" pt-BR de-DE ja-JP tr-TR; do
  "${adb[@]}" shell cmd locale set-app-locales "$pkg" --locales "'$locale'" >/dev/null
  for _ in $(seq "$starts"); do
    "${adb[@]}" shell am force-stop "$pkg"
    output=$("${adb[@]}" shell am start -W -a android.intent.action.MAIN -c android.intent.category.HOME -n "$component")
    grep -q '^Status: ok' <<< "$output" || { printf '%s\n' "$output" >&2; exit 1; }
    sleep 5
    [ -n "$("${adb[@]}" shell pidof "$pkg" | tr -d '\r')" ] || dead=$((dead + 1))
  done
  echo "${locale:-phone language}: $starts starts"
done

crashes=$("${adb[@]}" logcat -d -b crash -v epoch | awk -v after="$started" '$1 ~ /^[0-9]/ && $1 >= after')
events=$("${adb[@]}" logcat -d -b events -v epoch | awk -v after="$started" '$1 ~ /^[0-9]/ && $1 >= after && /am_anr *:/')
fatal=$(awk -v pkg="$pkg" 'index($0, "Process: " pkg ", PID:") || index($0, "Process: " pkg ":") { count++ } END { print count+0 }' <<< "$crashes")
anr=$(awk -v pkg="$pkg" 'index($0, "," pkg ",") || index($0, "," pkg ":") { count++ } END { print count+0 }' <<< "$events")
echo "crashes: $fatal, ANRs: $anr, starts without a process: $dead"
if [ "$fatal" != 0 ] || [ "$anr" != 0 ] || [ "$dead" != 0 ]; then
  exit 1
fi
