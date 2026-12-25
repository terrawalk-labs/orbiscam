#!/usr/bin/env bash
set -euo pipefail

DEST="${1:-../unical-walk/data/captures}"
APP_ID="${2:-theclumsypirate.com.photosphere.github.debug}"
REMOTE_BASE="/sdcard/Android/data/${APP_ID}/files"

mkdir -p "$DEST"
echo ">>> Scarico sessioni e calibrazioni da ${REMOTE_BASE} -> ${DEST}"
adb pull "${REMOTE_BASE}/orbiscam_sessions" "$DEST/" || echo "Nessuna sessione in orbiscam_sessions"
adb pull "${REMOTE_BASE}/orbiscam_calib" "$DEST/" || echo "Nessuna calibrazione in orbiscam_calib"
echo ">>> Completato."
