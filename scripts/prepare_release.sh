#!/usr/bin/env bash
set -euo pipefail

version="${1:?missing release version}"
node scripts/bump_version.mjs "$version"
mkdir -p dist
./gradlew :app:testDebugUnitTest :app:assembleDebug -PonlyAbi=arm64-v8a
cp app/build/outputs/apk/debug/*arm64-v8a*.apk "dist/OrbisCam-v$version-debug-arm64.apk"

if [[ -n "${KEYSTORE_PATH:-}" ]]; then
    export ORG_GRADLE_PROJECT_keystorePath="$KEYSTORE_PATH"
    export ORG_GRADLE_PROJECT_keystorePassword="$KEYSTORE_PASSWORD"
    export ORG_GRADLE_PROJECT_keyAlias="$KEY_ALIAS"
    export ORG_GRADLE_PROJECT_keyPassword="$KEY_PASSWORD"
    ./gradlew :app:assembleRelease -PonlyAbi=arm64-v8a
    cp app/build/outputs/apk/release/*arm64-v8a*.apk "dist/OrbisCam-v$version-release-arm64.apk"
fi
