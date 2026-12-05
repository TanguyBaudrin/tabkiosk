# Référence — API HTTP

Serveur embarqué : **NanoHTTPD**, écoute sur `0.0.0.0:<httpPort>` (défaut `8080`).
Toutes les réponses sont en UTF-8, avec `Cache-Control: no-store` et CORS `*`.

## Authentification

Sauf `/health` et `/admin`, chaque requête exige le token configuré, au choix :

- en-tête `X-Token: <token>` ;
- paramètre de requête `?token=<token>`.

Token absent ou faux → `401`.

**Fail-closed** (v0.2.0) : si le token configuré est vide, **toutes** les routes protégées
répondent `401`. L'écran de réglages refuse d'enregistrer un token vide (il en génère un) et un
token vide retrouvé au démarrage est régénéré. La comparaison est faite en temps constant.

### Limitation de débit

Par adresse IP cliente, par fenêtre d'une minute :

- après **10 échecs d'authentification**, toutes les requêtes de cette IP reçoivent `429`
  jusqu'à la fin de la minute, même avec le bon token ;
- au-delà de `http_rate_limit` requêtes authentifiées (défaut **60**, `0` = illimité) → `429`.

La réponse `429` porte l'en-tête `Retry-After: 60`. `/health` et `/admin` ne sont jamais limités
(les appels que fait la page `/admin` vers `/api/*` le sont).

```
GET /api/state
X-Token: 4f2c…
```

## Routes

| Méthode | Route | Auth | Description |
|---|---|---|---|
| `GET` | `/health` | non | Sonde de vie, `{"ok":true}` |
| `GET` | `/admin` `/admin/` | non | [Interface d'administration](../how-to/administrer-depuis-un-navigateur.md) : page statique sans donnée, le token est saisi dans la page (v0.4.x) |
| `GET` | `/` `/index.html` | oui | Page de statut locale (`status.html`) |
| `GET` | `/local/<page>` | oui | Page embarquée : `status`, `screensaver`, `offline`, `alert` (suffixe `.html` optionnel) ; tout autre chemin → `404` |
| `GET` | `/api/state` | oui | Snapshot d'état |
| `GET` | `/api/ping` | oui | `{"ok":true,"pong":true}` |
| `GET` | `/api/logs?limit=…` | oui | 200 dernières lignes de journal (voir [Journaux](#journaux)) |
| `GET` | `/api/show?url=…` | oui | Charge une URL ; schéma refusé → `400` |
| `POST` | `/api/command` | oui | Corps JSON = une [commande](commandes.md) |
| `GET` | `/api/command?cmd=…&…` | oui | Variante en paramètres d'URL |
| `GET` | `/api/config` | oui | Export de la configuration (sans secrets ; `?secrets=1` pour les inclure, `?defaults=1` pour ajouter les valeurs par défaut des clés jamais modifiées) |
| `POST` | `/api/config` | oui | Import d'une configuration JSON |
| `GET` | `/api/screenshot?scale=…&format=…&quality=…` | oui | Capture PNG ou JPEG de la page courante |
| `OPTIONS` | `*` | non | Préflight CORS |

Toute autre route → `404`.

## Exemples

### État

```bash
curl -s -H "X-Token: $TOKEN" "$KIOSK/api/state" | python3 -m json.tool
```

```json
{
  "state": "online",
  "deviceId": "tab-a1b2c3",
  "url": "https://example.com",
  "screen": "on",
  "brightness": 200,
  "shortcuts": [
    {"index": 1, "label": "Salon", "url": "http://ha.maison.lan:8123/lovelace/salon"},
    {"index": 3, "label": "", "url": "https://www.meteo.fr/"}
  ],
  "profile": {"index": 1, "name": "Alice"},
  "profiles": [
    {"index": 0, "name": "Commun", "pin": false},
    {"index": 1, "name": "Alice", "pin": true}
  ],
  "kioskLock": true,
  "volume": 40,
  "muted": false,
  "update": "",
  "voice": {"enabled": true, "status": "listening", "error": "", "lastText": "allume la lumière", "missingWords": []},
  "timers": [{"id": 1, "label": "5 min", "seconds": 300, "state": "running", "remaining": 245, "endsAt": 1733000245}],
  "battery": 87,
  "charging": true,
  "ip": "192.168.1.42",
  "httpPort": 8080,
  "httpEnabled": true,
  "http": "http://192.168.1.42:8080",
  "mqtt": true,
  "mqttTopic": "tabkiosk/tab-a1b2c3",
  "webview": "70.0.3538.110",
  "version": "0.3.3",
  "lastError": "",
  "uptime": 12345,
  "appUptime": 3600
}
```

| Champ | Sémantique |
|---|---|
| `screen` | État réel de l'écran (`PowerManager.isInteractive`) : `off` après le bouton power, la mise en veille ou `screenOff` avec admin |
| `kioskLock` | `true` si l'app est en lock task |
| `volume` | Volume du flux `music`, en %, `-1` si illisible |
| `muted` | Flux `music` coupé |
| `update` | État de la dernière mise à jour OTA (`downloading`, `verified`, `installing`, `confirm`, `installed`, `failed`), vide si aucune |
| `voice` | Écoute vocale (v0.4.0) : `enabled` (réglage), `status` (`off`, `no_permission`, `downloading`, `unpacking`, `loading`, `listening`, `active`, `error`), `error`, `lastText` (dernière phrase reconnue), `missingWords` (mots de la grammaire absents du modèle, phrases ignorées) |
| `timers` | Minuteurs (FEAT-037), du plus ancien au plus récent : `id`, `label`, `seconds` (durée initiale), `state` (`running`, `paused`, `ringing`), `remaining` (secondes restantes, arrondies au-dessus, au moment de la publication), `endsAt` (échéance en secondes epoch si `running`, sinon `0`). L'état n'est pas republié chaque seconde : calculer le décompte depuis `endsAt` |
| `shortcuts` | Raccourcis configurés (emplacements vides absents) : `index` 1-5, `label` (peut être vide), `url` |
| `profile` | Profil de navigation actif : `index` (0 = Commun) et `name` |
| `profiles` | Profils existants, « Commun » en premier ; `pin` = un PIN est défini (le PIN lui-même n'est jamais exposé) |
| `uptime` | Secondes depuis le démarrage **de l'appareil** |
| `appUptime` | Secondes depuis le démarrage **du processus de l'app** |

### Afficher une URL

```bash
curl -s -H "X-Token: $TOKEN" -G "$KIOSK/api/show" \
     --data-urlencode "url=https://example.com"
```

### Envoyer une commande

```bash
curl -s -H "X-Token: $TOKEN" -H "Content-Type: application/json" \
     -d '{"cmd":"shortcut","index":2}' \
     "$KIOSK/api/command"
```

### Modifier un raccourci

```bash
curl -s -H "X-Token: $TOKEN" -H "Content-Type: application/json" \
     -d '{"cmd":"setShortcut","index":3,"url":"https://www.meteo.fr/","label":"Météo"}' \
     "$KIOSK/api/command"
```

Mise à jour partielle (une clé absente garde sa valeur), `url` vide ⇒ emplacement vidé, URL hors
liste blanche ⇒ `400`. Détails : [`setShortcut`](commandes.md#setshortcut).

### Profils de navigation

```bash
# créer le profil 1 avec un PIN, puis basculer dessus (l'app redémarre)
curl -s -H "X-Token: $TOKEN" -H "Content-Type: application/json" \
     -d '{"cmd":"setProfile","index":1,"name":"Alice","pin":"4321"}' "$KIOSK/api/command"
curl -s -H "X-Token: $TOKEN" -H "Content-Type: application/json" \
     -d '{"cmd":"profile","name":"Alice"}' "$KIOSK/api/command"
```

La réponse arrive avant le redémarrage (`"restarting":true`) ; l'API est de nouveau joignable
quelques secondes plus tard. Détails : [`profile`](commandes.md#profile).

### Voix

```bash
# couper le micro (indicateur éteint aussitôt), puis le rouvrir
curl -s -H "X-Token: $TOKEN" -H "Content-Type: application/json" \
     -d '{"cmd":"voice","enabled":false}' "$KIOSK/api/command"
curl -s -H "X-Token: $TOKEN" "$KIOSK/api/command?cmd=voice&enabled=true"
```

Grammaire, mot-clé et seuil se changent dans l'écran de réglages ou par import de configuration
(`voice_grammar`, `wake_word`, `voice_confidence` : voir [Configuration](configuration.md#voix)).

### Minuteurs

```bash
# minuteur de 10 min nommé « Thé », puis pause, reprise et arrêt de tous les minuteurs
curl -s -H "X-Token: $TOKEN" -H "Content-Type: application/json" \
     -d '{"cmd":"timer","action":"start","seconds":600,"label":"Thé"}' "$KIOSK/api/command"
curl -s -H "X-Token: $TOKEN" "$KIOSK/api/command?cmd=timer&action=pause"
curl -s -H "X-Token: $TOKEN" "$KIOSK/api/command?cmd=timer&action=resume"
curl -s -H "X-Token: $TOKEN" "$KIOSK/api/command?cmd=timer&action=stop"
```

Détails et refus : [`timer`](commandes.md#timer).

### Commande en GET

```bash
curl -s -H "X-Token: $TOKEN" "$KIOSK/api/command?cmd=brightness&value=120"
```

Seuls les paramètres **scalaires** sont acceptés : une clé répétée (`urls=a&urls=b`) ou suffixée
par `[]` (`urls[]=a`) renvoie `400` `non-scalar parameter: use POST with a JSON body`. Les
commandes à paramètre tableau ou objet passent par `POST`. Les valeurs arrivent sous forme de chaînes,
converties par la commande (`value=120` est lu comme un entier).

### Journaux

```bash
curl -s -H "X-Token: $TOKEN" "$KIOSK/api/logs?limit=50" | python3 -m json.tool
```

```json
{
  "ok": true,
  "count": 3,
  "lines": [
    "2026-12-02T17:00:01 I service: démarré",
    "2026-12-02T17:00:01 I http: écoute sur le port 8080",
    "2026-12-02T17:00:03 W mqtt: connexion refusée : Not authorized to connect"
  ]
}
```

- Anneau mémoire de **200 lignes**, perdu au redémarrage du processus ; `limit` est borné à 1-200.
- Format : `<date locale> <niveau I|W|E> <zone>: <message>`.
- Ne contient jamais de token, de mot de passe ni de PIN. Les URL sont journalisées sans leur
  chaîne de requête.

### Configuration (export / import)

```bash
# export sans secrets
curl -s -H "X-Token: $TOKEN" "$KIOSK/api/config" > tabkiosk-config.json
# export complet (token, mot de passe MQTT, PIN, clé privée client, PIN de profil hachés)
curl -s -H "X-Token: $TOKEN" "$KIOSK/api/config?secrets=1" > tabkiosk-config-complet.json
# import
curl -s -H "X-Token: $TOKEN" -H "Content-Type: application/json" \
     --data @tabkiosk-config.json "$KIOSK/api/config"
```

Export :

```json
{ "ok": true, "config": { "_schema": 1, "device_id": "tab-a1b2c3", "http_port": 8080, "…": "…" } }
```

- Les clés sont celles de la [configuration](configuration.md). Sans `?secrets=1`, `http_token`,
  `mqtt_pass`, `pin` et `mqtt_client_key` sont omis.
- Par défaut, seules les clés déjà enregistrées sont exportées. Avec `?defaults=1`, les clés jamais
  modifiées apparaissent aussi avec leur valeur par défaut (formulaire de `/admin`). Combinable
  avec `?secrets=1`.
- L'import accepte l'objet `config` ou l'enveloppe complète de l'export. Seules les clés présentes
  sont modifiées : un export sans secrets conserve donc le token, le PIN et les mots de passe de
  la tablette cible.
- Validation **tout ou rien** : une clé inconnue, un type faux ou une valeur invalide renvoie
  `400` (`{"ok":false,"error":"http_port: invalid value"}`) et rien n'est modifié.
- Succès : `{"ok":true,"applied":["device_id","…"]}`. Les policies, la luminosité et les
  transports sont appliqués une seconde plus tard. Si le port ou le token changent, utiliser les
  nouvelles valeurs pour les requêtes suivantes.

### Capture

```bash
curl -s -H "X-Token: $TOKEN" "$KIOSK/api/screenshot" -o ecran.png
curl -s -H "X-Token: $TOKEN" "$KIOSK/api/screenshot?scale=0.5&format=jpeg&quality=70" -o ecran.jpg
```

| Paramètre | Valeurs | Défaut |
|---|---|---|
| `scale` | `]0, 1]` | `1` |
| `format` | `png`, `jpeg` (`jpg`) | `png` |
| `quality` | `1`-`100`, JPEG uniquement | `80` |

Valeur hors plage ⇒ `400`.

`503` si aucune interface n'est disponible (activité détruite).
La capture est un dessin logiciel du WebView : les vidéos protégées peuvent être noires.

## Codes de retour

| Code | Signification |
|---|---|
| `200` | Succès (`ok:true`) |
| `400` | Validation échouée : paramètre manquant, URL refusée, page inconnue, commande inconnue, JSON invalide, paramètre non scalaire en GET |
| `401` | Token absent, faux, ou token serveur vide |
| `404` | Route ou page locale inconnue |
| `405` | Méthode non prise en charge (`/api/config` hors GET/POST) |
| `413` | Corps de requête > 64 Ko (`Content-Length`) |
| `429` | Trop de requêtes ou d'échecs d'authentification (voir [Limitation de débit](#limitation-de-débit)) |
| `500` | Exception pendant l'exécution (ex. activité impossible à démarrer) ; aucun crash |
| `503` | Capture impossible, UI indisponible, ou thread UI occupé plus de 10 s |

Depuis la v0.2.0, `/api/command` et `/api/show` portent le statut de la commande : une commande
refusée répond `400` (et non plus `200` avec `ok:false`). Le corps reste `{"ok":false,"error":…}`.

## Sécurité

- HTTP en clair : ne pas exposer le port au-delà du LAN.
- Le token est stocké en clair dans les préférences privées et comparé en temps constant ; le
  considérer comme un secret de réseau local. Les échecs répétés sont limités (`429`).
- `GET /api/config?secrets=1` renvoie les secrets en clair : ne l'utiliser que sur le LAN, et
  conserver le fichier comme un mot de passe.
- `GET /api/command` accepte les paramètres d'URL : pratique, mais le token et la commande
  apparaissent dans les logs des proxys. Préférer `POST`.
