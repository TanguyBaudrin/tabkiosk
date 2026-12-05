# Référence — MQTT

Client : **Eclipse Paho** `MqttAsyncClient`, en connexion sortante uniquement.
Aucun port n'est ouvert sur la tablette.

## Paramètres de connexion

| Paramètre | Valeur |
|---|---|
| URI | champ `mqtt_uri` (`tcp://hôte:1883` ou `ssl://hôte:8883`) |
| Client ID | `tabkiosk-<deviceId>` |
| Clean session | `true` |
| Reconnexion auto | `true` |
| Keepalive | 30 s |
| Timeout connexion | 10 s |
| QoS abonnement | 1 |
| QoS publication | 1 |

L'URI `ssl://` active TLS avec validation du certificat et du nom d'hôte.

### Broker privé (CA et certificat client)

Pour un broker signé par une autorité privée ou exigeant un certificat client, renseigner dans les
réglages (ou par [import de configuration](api-http.md#configuration-export--import)) :

| Réglage | Clé | Contenu |
|---|---|---|
| CA du broker | `mqtt_ca` | Un ou plusieurs certificats PEM (`BEGIN CERTIFICATE`) ; remplace le magasin système pour cette connexion |
| Certificat client | `mqtt_client_cert` | Certificat PEM (chaîne possible) |
| Clé privée client | `mqtt_client_key` | Clé PEM **PKCS#8** non chiffrée (`BEGIN PRIVATE KEY`), RSA ou EC |

- Utilisés uniquement avec `ssl://` ; ignorés (et journalisés) avec `tcp://`.
- Certificat et clé vont ensemble ; un PEM illisible est refusé à l'enregistrement.
- Clé PKCS#1 (`BEGIN RSA PRIVATE KEY`) : convertir avec
  `openssl pkcs8 -topk8 -nocrypt -in client.key -out client-pkcs8.key`.
- La vérification du nom d'hôte reste active : le certificat du broker doit couvrir l'hôte de l'URI.

## Topics

Base par défaut : `tabkiosk/<deviceId>` (surchargeable par le champ `mqtt_base`).

| Topic | Sens | Retenu | Payload |
|---|---|---|---|
| `<base>/cmd` | app ← broker | non | une [commande](commandes.md) JSON |
| `<base>/state` | app → broker | **oui** | snapshot d'état JSON |
| `<base>/event` | app → broker | non | accusé ou erreur |

## Last Will

À la connexion, le client déclare :

```json
{"state":"offline","deviceId":"tab-a1b2c3"}
```

sur `<base>/state`, QoS 1, retenu. Si la connexion tombe, le broker publie ce message :
l'absence de la tablette est détectable sans timeout applicatif.

Lors d'un arrêt propre (MQTT désactivé, URI ou identifiants modifiés, arrêt du service), l'app
publie elle-même ce message `offline` retenu avant de se déconnecter, car le broker n'envoie pas
le LWT sur une déconnexion volontaire.

## État publié

Publié à la connexion, après chaque commande, et toutes les 30 secondes.
Même contenu que `GET /api/state` (voir [API HTTP](api-http.md#état)).

```json
{
  "state": "online",
  "deviceId": "tab-a1b2c3",
  "url": "https://example.com",
  "screen": "on",
  "brightness": 200,
  "shortcuts": [{"index": 1, "label": "Salon", "url": "http://ha.maison.lan:8123/lovelace/salon"}],
  "profile": {"index": 0, "name": "Commun"},
  "profiles": [{"index": 0, "name": "Commun", "pin": false}, {"index": 1, "name": "Alice", "pin": true}],
  "kioskLock": true,
  "volume": 40,
  "muted": false,
  "update": "",
  "voice": {"enabled": true, "status": "listening", "error": "", "lastText": "allume la lumière", "missingWords": []},
  "timers": [{"id": 1, "label": "5 min", "seconds": 300, "state": "running", "remaining": 245, "endsAt": 1733000245}],
  "battery": 87,
  "charging": true,
  "ip": "192.168.1.42",
  "mqtt": true,
  "mqttTopic": "tabkiosk/tab-a1b2c3",
  "webview": "70.0.3538.110",
  "version": "0.3.3",
  "lastError": "",
  "uptime": 12345,
  "appUptime": 3600
}
```

`screen` reflète l'état réel de l'écran ; un changement (bouton power, veille) est publié
immédiatement. `uptime` est l'uptime de l'appareil, `appUptime` celui de l'app.

## Événements

```json
{"ok":true,"event":"ack","ts":1733000000}
{"ok":false,"error":"unknown command: foo","event":"error","ts":1733000000}
{"ok":false,"error":"invalid json","event":"error","ts":1733000000}
```

Mise à jour OTA (commande `update`) : un événement par étape.

```json
{"ok":true,"status":"verified","message":"vérifié : 0.3.1 (4)","event":"update","ts":1733000000}
{"ok":false,"status":"failed","message":"échec : signature mismatch","event":"update","ts":1733000000}
```

Voix (v0.4.0) : un événement par mot-clé seul, par phrase reconnue et par phrase refusée.

```json
{"type":"wake","event":"voice","ts":1733000000}
{"type":"command","text":"allume la lumière","conf":0.97,"event":"voice","ts":1733000000}
{"type":"command","text":"recharge la page","conf":1.0,"command":{"cmd":"reload"},"ok":true,"event":"voice","ts":1733000000}
{"type":"rejected","text":"hey jarvis ferme [unk]","conf":0.95,"event":"voice","ts":1733000000}
```

`command`/`ok`/`error` ne sont présents que si la phrase a une commande. Un mot-clé entendu avec
une confiance trop faible ne produit **aucun** événement.

Minuteurs (FEAT-037) : un événement par minuteur concerné.

```json
{"type":"started","id":1,"label":"5 min","seconds":300,"event":"timer","ts":1733000000}
{"type":"finished","id":1,"label":"5 min","seconds":300,"event":"timer","ts":1733000300}
```

`type` ∈ `started`, `paused`, `resumed`, `stopped` (retiré par `stop`, sonnerie comprise),
`finished` (l'échéance est atteinte, il sonne), `expired` (sonnerie restée sans réponse 2 min,
retiré). Exemple d'automatisation : allumer une lumière sur `finished`.

Changement de profil (commande `profile`, `deleteProfile` du profil actif, ou bouton de la
tablette), publié juste avant le redémarrage de l'app :

```json
{"index":1,"name":"Alice","event":"profile","ts":1733000000}
```

`ts` est un timestamp Unix en secondes. Une commande refusée par la validation (URL interdite,
page inconnue, PIN faux…) produit toujours un événement `error`.

## Exemples

```bash
BROKER=192.168.1.10
CREDS="-u tabkiosk -P motdepasse"
BASE=tabkiosk/tab-a1b2c3

# écouter l'état et les événements
mosquitto_sub -h "$BROKER" $CREDS -t "$BASE/#" -v

# afficher une URL
mosquitto_pub -h "$BROKER" $CREDS -t "$BASE/cmd" \
  -m '{"cmd":"showUrl","url":"https://example.com"}'

# raccourci n° 2 de la barre de gauche
mosquitto_pub -h "$BROKER" $CREDS -t "$BASE/cmd" \
  -m '{"cmd":"shortcut","index":2}'

# changer le libellé du raccourci n° 2
mosquitto_pub -h "$BROKER" $CREDS -t "$BASE/cmd" \
  -m '{"cmd":"setShortcut","index":2,"label":"Caméras"}'

# créer un profil, basculer dessus, le supprimer
mosquitto_pub -h broker -t tabkiosk/tab-a1b2c3/cmd \
  -m '{"cmd":"setProfile","index":3,"name":"Carla","pin":"4321"}'
mosquitto_pub -h broker -t tabkiosk/tab-a1b2c3/cmd -m '{"cmd":"profile","name":"Carla"}'
mosquitto_pub -h broker -t tabkiosk/tab-a1b2c3/cmd -m '{"cmd":"deleteProfile","index":3}'

# minuteur de 5 min, puis arrêt (sonnerie comprise)
mosquitto_pub -h "$BROKER" $CREDS -t "$BASE/cmd" -m '{"cmd":"timer","action":"start","seconds":300}'
mosquitto_pub -h "$BROKER" $CREDS -t "$BASE/cmd" -m '{"cmd":"timer","action":"stop"}'
```

Voix : couper ou rouvrir le micro.

```bash
mosquitto_pub -h "$BROKER" $CREDS -t "$BASE/cmd" -m '{"cmd":"voice","enabled":false}'
mosquitto_sub -h "$BROKER" $CREDS -t "$BASE/event" | grep '"voice"'
```

## Notes

- Les commandes sont exécutées sur le thread principal (accès WebView oblige).
- Un message mal formé produit un événement `error`, sans déconnexion.
- La publication d'état est ignorée tant que le client n'est pas connecté.
- Ouvrir ou fermer les réglages ne reconnecte pas le client : il n'est redémarré que si
  l'activation, l'URI, les identifiants, le topic de base ou l'identifiant appareil changent.
- Connexion et déconnexion se font hors du thread principal : enregistrer les réglages ne gèle
  pas l'écran.
- `deviceId` et `mqtt_base` sont validés : jamais de topic vide ni de joker `+`/`#`.
- Le client est aussi redémarré si la découverte HA, son préfixe ou les certificats TLS changent.

## Découverte Home Assistant

Option **Découverte Home Assistant** (`ha_discovery`, désactivée par défaut). À chaque connexion,
l'app publie une configuration **retenue** par entité sur
`<ha_prefix>/<composant>/tabkiosk_<deviceId>/<objet>/config` (`ha_prefix` défaut
`homeassistant`). Toutes les entités sont rattachées à un appareil « TabKiosk <deviceId> ».

| Composant | Objet | Nom | Lecture (`<base>/state`) | Action (`<base>/cmd`) |
|---|---|---|---|---|
| `sensor` | `battery` | Batterie | `battery` (%) | — |
| `binary_sensor` | `charging` | En charge | `charging` | — |
| `switch` | `screen` | Écran | `screen` | `screenOn` / `screenOff` |
| `number` | `brightness` | Luminosité | `brightness` (1-255) | `brightness` |
| `number` | `volume` | Volume | `volume` (%) | `volume` |
| `text` | `url` | URL affichée | `url` (255 car. max) | `showUrl` |
| `button` | `reload` | Recharger | — | `reload` |
| `button` | `home` | Accueil | — | `home` |
| `switch` | `voice` | Écoute vocale | `voice.enabled` | `voice` `{"enabled":true\|false}` |
| `sensor` | `voice_text` | Dernière phrase | `voice.lastText` | — |
| `sensor` | `app_uptime` | Uptime app | `appUptime` (s) | — |
| `button` | `shortcut_<n>` | libellé du raccourci, sinon « Raccourci n » | — | `shortcut` `{"index":n}` — un bouton par emplacement configuré |
| `text` (config) | `shortcut_<n>_url` | Raccourci n : URL | `shortcuts[index=n].url` (255 car. max) | `setShortcut` `{"index":n,"url":…}` — 5 entités, emplacements vides compris |
| `text` (config) | `shortcut_<n>_label` | Raccourci n : libellé | `shortcuts[index=n].label` (24 car. max) | `setShortcut` `{"index":n,"label":…}` — 5 entités |
| `select` | `profile` | Profil | `profile.name` | `profile` `{"name":…}` — options = noms des profils ; publiée seulement s'il existe au moins un profil en plus de « Commun » |

- Les emplacements de raccourci vides, ainsi que l'ancien `switch/playlist` (retiré en v0.3.1),
  sont publiés avec une configuration vide retenue : Home Assistant supprime l'entité.
- Modifier un raccourci ou un profil (réglages, `setShortcut`, `setProfile`, `deleteProfile`)
  republie les entités sur la session en cours, **sans reconnexion**. La création et la
  suppression des profils se font par l'écran de réglages ou par commande, pas depuis HA.
- Choisir un profil dans le `select` redémarre l'app : l'appareil est indisponible quelques
  secondes.
- Une valeur refusée depuis HA (URL hors liste blanche, libellé trop long) produit un événement
  `error` ; l'état republié remet l'ancienne valeur dans le champ.

- Disponibilité : `<base>/state`, `online`/`offline` (LWT inclus).
- Les commandes HA passent par `CommandRouter` comme toute commande MQTT : mêmes validations,
  même événement `ack`/`error`.
- Désactiver l'option publie des configurations vides retenues à la connexion suivante : HA
  retire alors les entités.
- Pas à pas : [Intégrer Home Assistant](../how-to/integrer-home-assistant.md).
