#!/usr/bin/env bash
#
# Petit client de l'API HTTP locale de TabKiosk.
#
# Usage :
#   kioskctl.sh <hôte[:port]> <token> state
#   kioskctl.sh <hôte[:port]> <token> show <url>
#   kioskctl.sh <hôte[:port]> <token> page <status|offline|screensaver|alert>
#   kioskctl.sh <hôte[:port]> <token> cmd '<json>'
#   kioskctl.sh <hôte[:port]> <token> shot [fichier.png]
#
set -euo pipefail

if [[ $# -lt 3 ]]; then
  sed -n '3,12p' "$0" | sed 's/^# \{0,1\}//'
  exit 1
fi

HOST="$1"; TOKEN="$2"; ACTION="$3"; shift 3
PORT="${HOST##*:}"
[[ "$PORT" == "$HOST" ]] && HOST="$HOST:8080"
BASE="http://$HOST"

case "$ACTION" in
  state)
    curl -fsS -H "X-Token: $TOKEN" "$BASE/api/state" | python3 -m json.tool
    ;;
  show)
    [[ $# -ge 1 ]] || { echo "URL manquante" >&2; exit 1; }
    curl -fsS -H "X-Token: $TOKEN" -G "$BASE/api/show" --data-urlencode "url=$1"
    echo
    ;;
  page)
    [[ $# -ge 1 ]] || { echo "Page manquante" >&2; exit 1; }
    curl -fsS -H "X-Token: $TOKEN" -H "Content-Type: application/json" \
      -d "{\"cmd\":\"showPage\",\"page\":\"$1\"}" "$BASE/api/command"
    echo
    ;;
  cmd)
    [[ $# -ge 1 ]] || { echo "JSON manquant" >&2; exit 1; }
    curl -fsS -H "X-Token: $TOKEN" -H "Content-Type: application/json" -d "$1" "$BASE/api/command"
    echo
    ;;
  shot)
    OUT="${1:-screenshot.png}"
    curl -fsS -H "X-Token: $TOKEN" "$BASE/api/screenshot" -o "$OUT"
    echo "Capture écrite dans $OUT"
    ;;
  *)
    echo "Action inconnue : $ACTION" >&2
    exit 1
    ;;
esac
