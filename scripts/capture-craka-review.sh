#!/usr/bin/env bash
set -euo pipefail
serial=${1:?Usage: bash scripts/capture-craka-review.sh SERIAL OUTPUT_DIRECTORY}
out=${2:?Specify a new output directory}
pkg=io.craka.os.community.preview
adb=(adb -s "$serial")
[[ ! -e "$out" ]] || { echo "Choose a new output directory." >&2; exit 2; }
"${adb[@]}" shell pm path "$pkg" | grep -q '^package:'
"${adb[@]}" shell pm list instrumentation | grep -F "$pkg.test/dev.omalauncher.review.ScreenCaptureInstrumentation"
echo "Use a fresh isolated test profile with no private data. This only captures screens; it never installs, clears or uninstalls anything."
read -r -p "Type CAPTURE to continue: " confirmation
[[ "$confirmation" == CAPTURE ]] || exit 2
mkdir -p "$out"
"${adb[@]}" shell am instrument -w -e accept_test_device yes "$pkg.test/dev.omalauncher.review.ScreenCaptureInstrumentation" | tee "$out/run.txt"
"${adb[@]}" exec-out run-as "$pkg" cat cache/craka-screen-review/manifest.tsv > "$out/manifest.tsv"
while IFS=$'\t' read -r name visible file status; do
    [[ "$file" =~ ^[0-9][0-9]_[a-z_]+\.png$ ]] || continue
    "${adb[@]}" exec-out run-as "$pkg" cat "cache/craka-screen-review/$file" > "$out/$file"
done < "$out/manifest.tsv"
echo "Review manifest and screenshots before sharing. Capture additional subpages manually with adb exec-out screencap -p."
