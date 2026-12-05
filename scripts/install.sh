#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

APK="app/build/outputs/apk/release/app-release.apk"

if [[ ! -f "$APK" ]]; then
  echo "APK absent, build en cours…"
  mise exec -- ./gradlew :app:assembleRelease
fi

mise exec -- adb install -r "$APK"
echo "Installé. Ouvre TabKiosk sur la tablette."
