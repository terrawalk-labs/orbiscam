#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

SKIP_BUILD=0
BUILD_TYPE="debug"
ONLY_ABI="arm64-v8a"
SERIAL=""
INSTALL_ALL=0
LAUNCH=0

while [[ $# -gt 0 ]]; do
  case "$1" in
    --skip-build) SKIP_BUILD=1; shift ;;
    --release) BUILD_TYPE="release"; shift ;;
    --universal) ONLY_ABI=""; shift ;;
    --serial) SERIAL="${2:-}"; shift 2 ;;
    --all) INSTALL_ALL=1; shift ;;
    --launch) LAUNCH=1; shift ;;
    -h|--help)
      echo "Uso: ./scripts/install_phone.sh [opzioni]"
      echo "  --skip-build      Installa l'ultimo APK già compilato senza ricompilare"
      echo "  --release         Compila/installa la variante release (se firmata)"
      echo "  --universal       Compila tutte le ABI (default: solo arm64-v8a)"
      echo "  --serial <id>     Installa solo sul dispositivo ADB indicato"
      echo "  --all             Installa su tutti i telefoni collegati"
      echo "  --launch          Avvia OrbisCam dopo l'installazione"
      exit 0
      ;;
    *) echo "Opzione sconosciuta: $1"; exit 1 ;;
  esac
done

# Locate Android SDK automatically
if [[ -z "${ANDROID_HOME:-}" ]]; then
  for cand in "$HOME/Android/Sdk" "$HOME/Android/sdk" "/opt/android-sdk" "/usr/lib/android-sdk"; do
    if [[ -d "$cand" ]]; then
      export ANDROID_HOME="$cand"
      break
    fi
  done
fi
export ANDROID_SDK_ROOT="${ANDROID_HOME:-}"

ADB_BIN="$(command -v adb || true)"
if [[ -z "$ADB_BIN" && -n "${ANDROID_HOME:-}" && -x "$ANDROID_HOME/platform-tools/adb" ]]; then
  ADB_BIN="$ANDROID_HOME/platform-tools/adb"
fi
if [[ -z "$ADB_BIN" ]]; then
  echo "ERRORE: adb non trovato. Installa android-tools o imposta ANDROID_HOME."
  exit 1
fi

if [[ "$SKIP_BUILD" -eq 0 ]]; then
  TASK=":app:assembleDebug"
  [[ "$BUILD_TYPE" == "release" ]] && TASK=":app:assembleRelease"
  GRADLE_ARGS=("$TASK")
  [[ -n "$ONLY_ABI" ]] && GRADLE_ARGS+=("-PonlyAbi=$ONLY_ABI")
  echo ">>> Build OrbisCam (${GRADLE_ARGS[*]})..."
  ./gradlew "${GRADLE_ARGS[@]}"
fi

APK_DIR="app/build/outputs/apk/$BUILD_TYPE"
if [[ ! -d "$APK_DIR" ]]; then
  echo "ERRORE: cartella APK mancante ($APK_DIR). Lancia senza --skip-build."
  exit 1
fi

APK_FILE=""
if [[ -n "$ONLY_ABI" ]]; then
  APK_FILE="$(find "$APK_DIR" -maxdepth 1 -name "*${ONLY_ABI}*.apk" | sort | head -n 1 || true)"
fi
if [[ -z "$APK_FILE" ]]; then
  APK_FILE="$(find "$APK_DIR" -maxdepth 1 -name "*.apk" | sort | head -n 1 || true)"
fi
if [[ -z "$APK_FILE" ]]; then
  echo "ERRORE: nessun APK trovato in $APK_DIR."
  exit 1
fi
echo ">>> APK: $APK_FILE"

mapfile -t DEVICES < <("$ADB_BIN" devices | awk 'NR>1 && $2=="device" {print $1}')
if [[ "${#DEVICES[@]}" -eq 0 ]]; then
  echo "ERRORE: nessun telefono Android collegato (controlla Debug USB)."
  exit 1
fi

TARGETS=()
if [[ -n "$SERIAL" ]]; then
  TARGETS=("$SERIAL")
elif [[ "$INSTALL_ALL" -eq 1 ]]; then
  TARGETS=("${DEVICES[@]}")
else
  TARGETS=("${DEVICES[0]}")
fi

APP_ID="theclumsypirate.com.photosphere.github"
[[ "$BUILD_TYPE" == "debug" ]] && APP_ID="${APP_ID}.debug"

for dev in "${TARGETS[@]}"; do
  echo ">>> Installazione su $dev..."
  "$ADB_BIN" -s "$dev" install -r "$APK_FILE"
  if [[ "$LAUNCH" -eq 1 ]]; then
    "$ADB_BIN" -s "$dev" shell monkey -p "$APP_ID" -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1 || true
  fi
done

echo ">>> Fatto! OrbisCam installata su ${#TARGETS[@]} dispositivo/i."
