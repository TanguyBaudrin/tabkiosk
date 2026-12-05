# Piloter la tablette en HTTP

**Problème :** envoyer une URL ou une commande à la tablette depuis un script, Node-RED ou un autre
service, sans broker MQTT.

L'application embarque un petit serveur HTTP sur le port **8080** (configurable), accessible
uniquement sur le réseau local.

---

## 1. Récupérer l'adresse et le token

Sur la tablette : 5 taps en haut à gauche → PIN → la ligne d'état affiche
`HTTP : http://<ip>:8080`, et le champ **Token HTTP** contient le secret.

```bash
export KIOSK=http://192.168.1.42:8080
export TOKEN=le_token
```

## 2. Vérifier la connexion

```bash
curl -s "$KIOSK/health"
# {"ok":true}

curl -s -H "X-Token: $TOKEN" "$KIOSK/api/state" | python3 -m json.tool
```

## 3. Afficher une URL

```bash
curl -s -H "X-Token: $TOKEN" -G "$KIOSK/api/show" \
     --data-urlencode "url=https://example.com/dashboard"
```

## 4. Envoyer n'importe quelle commande

Le corps est le même JSON que pour MQTT (voir [Commandes](../reference/commandes.md)).

```bash
curl -s -H "X-Token: $TOKEN" -H "Content-Type: application/json" \
     -d '{"cmd":"brightness","value":120}' \
     "$KIOSK/api/command"

curl -s -H "X-Token: $TOKEN" -H "Content-Type: application/json" \
     -d '{"cmd":"screenOff"}' \
     "$KIOSK/api/command"
```

## 5. Utiliser le script fourni

```bash
scripts/kioskctl.sh 192.168.1.42:8080 "$TOKEN" state
scripts/kioskctl.sh 192.168.1.42:8080 "$TOKEN" show https://example.com
scripts/kioskctl.sh 192.168.1.42:8080 "$TOKEN" page screensaver
scripts/kioskctl.sh 192.168.1.42:8080 "$TOKEN" shot ecran.png
```

## 6. Depuis Node-RED

Un nœud `http request` suffit :

- méthode : `POST`
- URL : `http://192.168.1.42:8080/api/command`
- en-têtes : `X-Token: <token>`, `Content-Type: application/json`
- corps : `{"cmd":"showUrl","url":"https://..."}`

## Bonnes pratiques

- Réserver une **IP fixe** (bail DHCP statique) à la tablette : les scripts ne cassent pas.
- Ne jamais exposer le port 8080 sur Internet : le token circule en clair (HTTP).
- En cas de doute, vider le token dans les réglages : l'API répond alors `401` à tout.
- `GET /health` reste public, sans token, pour les sondes de supervision.

Référence complète : [API HTTP](../reference/api-http.md).
