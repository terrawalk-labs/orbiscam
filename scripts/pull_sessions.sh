#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DEST="${1:-$ROOT/../unical-walk/data/captures}"
APP_ID="${2:-theclumsypirate.com.photosphere.github.debug}"
REMOTE_BASE="/sdcard/Android/data/${APP_ID}/files"

adb get-state >/dev/null
mkdir -p "$DEST"
stage="$(mktemp -d "$DEST/.pull.XXXXXXXX")"
trap 'rm -rf -- "$stage"' EXIT
found=0
for folder in orbiscam_sessions orbiscam_calib; do
    if ! adb shell test -d "$REMOTE_BASE/$folder"; then
        echo "Cartella assente o non accessibile: $folder" >&2
        continue
    fi
    adb pull "$REMOTE_BASE/$folder" "$stage/"
    target="$DEST"
    if [[ "$folder" == orbiscam_calib ]]; then
        target="$DEST/.orbiscam_calib"
    fi
    mkdir -p "$target"
    cp -a "$stage/$folder/." "$target/"
    found=1
done
(( found )) || exit 1
echo "Acquisizioni scaricate in $DEST"
