#!/usr/bin/env bash
set -euo pipefail

serial=${1:?usage: craka-device-sample.sh SERIAL PACKAGE [samples] [interval_seconds]}
pkg=${2:?package ID required}
samples=${3:-10}
interval=${4:-5}
[[ "$pkg" =~ ^[A-Za-z0-9_.]+$ && "$samples" =~ ^[1-9][0-9]?$ && "$interval" =~ ^[1-9][0-9]?$ ]] || exit 2
adb=(adb -s "$serial")
"${adb[@]}" get-state >/dev/null
"${adb[@]}" shell pm path "$pkg" | grep -q '^package:' || { echo "Package not installed"; exit 1; }

printf 'package=%s samples=%s interval=%s\n' "$pkg" "$samples" "$interval"
"${adb[@]}" shell getprop ro.product.model
"${adb[@]}" shell getprop ro.build.version.release
"${adb[@]}" shell dumpsys package "$pkg" | grep -E 'versionCode=|versionName=' | head -n 2 || true

for ((i=1; i<=samples; i++)); do
    printf '\n=== sample %s / %s : %s ===\n' "$i" "$samples" "$(date -u +%FT%TZ)"
    "${adb[@]}" shell dumpsys meminfo "$pkg" | grep -E 'TOTAL PSS|TOTAL RSS|TOTAL SWAP PSS|^[[:space:]]*TOTAL[[:space:]]' || true
    "${adb[@]}" shell dumpsys cpuinfo | grep -F "$pkg" || true
    "${adb[@]}" shell dumpsys battery | grep -E '^[[:space:]]*(level|temperature|voltage|status|AC powered|USB powered|Wireless powered):' || true
    "${adb[@]}" shell dumpsys thermalservice | grep -E 'Thermal Status:|mStatus=' | head -n 12 || true
    "${adb[@]}" shell dumpsys gfxinfo "$pkg" | grep -E 'Total frames rendered|Janky frames|50th percentile|90th percentile|95th percentile|99th percentile' || true
    if ((i < samples)); then sleep "$interval"; fi
done
printf '\nGraphics statistics are cumulative, not interval FPS. Missing lines mean the metric was not available.\n'
