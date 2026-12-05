#!/usr/bin/env bash
#
# Met à jour la tablette depuis une GitHub Release (commande OTA `update`).
#
# Usage :
#   mise run ota            # dernière Release
#   mise run ota 0.3.3      # version précise (avec ou sans « v »)
#
# Variables (dans mise.local.toml, non versionné) :
#   KIOSK_URL     URL de l'API de la tablette, ex. http://192.168.1.42:8080
#   KIOSK_TOKEN   token HTTP (réglages de la tablette)
#   TABKIOSK_REPO dépôt GitHub (défaut TanguyBaudrin/tabkiosk)
#   OTA_FORCE=1   relancer même si la version est déjà installée
#
set -euo pipefail

REPO="${TABKIOSK_REPO:-TanguyBaudrin/tabkiosk}"
: "${KIOSK_URL:?KIOSK_URL manquant : le définir dans mise.local.toml}"
: "${KIOSK_TOKEN:?KIOSK_TOKEN manquant : le définir dans mise.local.toml}"
KIOSK_URL="${KIOSK_URL%/}"

json() { python3 -c "import json,sys; d=json.load(sys.stdin); print(d.get('$1', ''))"; }
api() { curl -fsS --max-time 10 -H "X-Token: $KIOSK_TOKEN" "$@"; }

# 1. Version visée
WANTED="${1:-latest}"
if [[ "$WANTED" == "latest" ]]; then
  # Redirection de /releases/latest vers /releases/tag/vX.Y.Z : pas d'appel à l'API GitHub.
  TAG=$(curl -fsSI "https://github.com/$REPO/releases/latest" \
        | tr -d '\r' | sed -n 's|^[Ll]ocation: .*/releases/tag/||p')
  [[ -n "$TAG" ]] || { echo "Aucune Release trouvée sur $REPO" >&2; exit 1; }
else
  TAG="v${WANTED#v}"
fi
VERSION="${TAG#v}"
APK_URL="https://github.com/$REPO/releases/download/$TAG/tabkiosk-$VERSION.apk"

SHA=$(curl -fsSL --max-time 20 "$APK_URL.sha256" | cut -d' ' -f1) \
  || { echo "Release $TAG introuvable ou sans tabkiosk-$VERSION.apk.sha256" >&2; exit 1; }
[[ "$SHA" =~ ^[0-9a-f]{64}$ ]] || { echo "Empreinte invalide : $SHA" >&2; exit 1; }

# 2. Version installée
STATE=$(api "$KIOSK_URL/api/state") \
  || { echo "Tablette injoignable ($KIOSK_URL) ou token refusé" >&2; exit 1; }
CURRENT=$(json version <<< "$STATE")
echo "Tablette : $CURRENT → Release : $VERSION"
if [[ "$CURRENT" == "$VERSION" && "${OTA_FORCE:-0}" != "1" ]]; then
  echo "Déjà à jour (OTA_FORCE=1 pour relancer)."
  exit 0
fi

# 3. Lancement
BODY=$(printf '{"cmd":"update","url":"%s","sha256":"%s"}' "$APK_URL" "$SHA")
api -H "Content-Type: application/json" -d "$BODY" "$KIOSK_URL/api/command" > /dev/null \
  || { echo "Commande refusée : voir $KIOSK_URL/api/logs" >&2; exit 1; }
echo "Téléchargement lancé ($APK_URL)"

# 4. Suivi : étapes OTA, puis redémarrage de l'app (API momentanément muette).
LAST=""
for _ in $(seq 1 60); do
  sleep 3
  STATE=$(api "$KIOSK_URL/api/state" 2>/dev/null) || { [[ "$LAST" == "redémarrage" ]] || echo "… redémarrage de l'app"; LAST="redémarrage"; continue; }
  NOW=$(json version <<< "$STATE")
  STEP=$(json update <<< "$STATE")
  if [[ "$NOW" == "$VERSION" && ( "$NOW" != "$CURRENT" || "$STEP" == "installed" ) ]]; then
    echo "Installée : $NOW"
    exit 0
  fi
  if [[ "$STEP" != "$LAST" && -n "$STEP" ]]; then echo "… $STEP"; LAST="$STEP"; fi
  if [[ "$STEP" == "failed" ]]; then
    echo "Échec : $(json lastError <<< "$STATE")" >&2
    exit 1
  fi
done
echo "Pas de confirmation après 3 min : vérifier $KIOSK_URL/api/state et /api/logs" >&2
exit 1
