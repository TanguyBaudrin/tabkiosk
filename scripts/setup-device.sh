#!/usr/bin/env bash
#
# Prépare une tablette fraîchement réinitialisée (aucun compte Google) :
#   - device owner (mode kiosque dur)
#   - réglages d'écran et d'animations
#
# À lancer une seule fois. Le device owner est irréversible sans reset usine.
set -euo pipefail
cd "$(dirname "$0")/.."

ADB=(mise exec -- adb)
PKG="com.tanguy.tabkiosk"
ADMIN="$PKG/.admin.KioskDeviceAdmin"

echo "== Appareils connectés =="
"${ADB[@]}" devices

echo
echo "== Comptes présents (doit être vide) =="
"${ADB[@]}" shell dumpsys account | grep -E "Account \{|accounts:" || true

echo
echo "== Installation de l'APK =="
"${ADB[@]}" install -r app/build/outputs/apk/release/app-release.apk

echo
echo "== Device owner =="
"${ADB[@]}" shell dpm set-device-owner "$ADMIN" || {
  echo "Échec : la tablette doit être réinitialisée et sans compte configuré."
  exit 1
}

echo
echo "== Réglages système =="
"${ADB[@]}" shell settings put global stay_on_while_plugged_in 3
"${ADB[@]}" shell settings put system screen_off_timeout 2147483647
"${ADB[@]}" shell settings put global window_animation_scale 0
"${ADB[@]}" shell settings put global transition_animation_scale 0
"${ADB[@]}" shell settings put global animator_duration_scale 0

echo
echo "Terminé. Ouvre TabKiosk, puis renseigne l'URL et le broker MQTT."
