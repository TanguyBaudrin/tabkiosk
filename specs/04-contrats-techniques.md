# 04 — Contrats techniques

Contrats normatifs entre l'application, ses transports et ses clients. Toute évolution qui casse
un contrat ci-dessous est un changement majeur : mettre à jour ce fichier, `docs/` et le backlog.

## Architecture

| Composant | Responsabilité |
|---|---|
| `KioskActivity` | WebView, immersif, luminosité, bridge JS, capture, hotspot PIN, lock task |
| `SettingsActivity` | Réglages persistants, admin, device owner |
| `KioskService` | Foreground service, héberge HTTP + MQTT, heartbeat 30 s |
| `HttpApiServer` | NanoHTTPD, auth, routage, dispatch sur le thread principal |
| `MqttManager` | Paho async, abonnement `cmd`, publication `state`/`event` |
| `CommandRouter` | Unique routeur de commandes, validation, effets ; `execute` renvoie corps + statut HTTP |
| `LocalPages` | Liste blanche des pages embarquées |
| `KioskLog` | Anneau mémoire de 200 lignes, sans secret |
| `UrlPolicy` | Schémas + liste blanche d'hôtes (FEAT-014) |
| `Updater` / `UpdateStatusReceiver` | OTA (FEAT-015) |
| `Volume`, `SleepSchedule` | Volume (FEAT-013), veille programmée (FEAT-007) |
| `RateLimiter`, `MqttTls`, `HaDiscovery` | Débit HTTP (FEAT-017), TLS MQTT (FEAT-018), découverte HA (FEAT-016) |
| `ConfigStore` | Préférences `kiosk`, valeurs par défaut |
| `State` | Snapshot JSON de l'état |
| `KioskUi` / `UiHolder` | Contrat de l'UI et activité courante |
| `Shortcuts`, `ScreenControl`, `Speaker`, `Sys` | Raccourcis (logique pure, FEAT-031), effets spécialisés |
| `ShortcutBar`, `FaviconCache` (`ui`) | Barre de gauche, favicons en cache disque (FEAT-031), bouton de profil (FEAT-034) |
| `Profiles` (pur), `ProfileManager` | Profils de navigation : validation, PIN haché, échange du dossier `app_webview`, bascule par redémarrage (FEAT-034) |
| `KioskDeviceAdmin` | Policies device owner |
| `BootReceiver` / `Watchdog` | Relance et surveillance |

Détail des flux : [docs/explication/architecture.md](../docs/explication/architecture.md).

## Threading

| Opération | Thread imposé |
|---|---|
| `WebView.loadUrl`, `evaluateJavascript`, `draw`, `reload`, `goBack` | principal |
| `Window.attributes` (luminosité), `setTurnScreenOn` | principal |
| `CommandRouter.execute` / `dispatch` | principal (garanti par les transports) |
| Connexion / déconnexion Paho | thread dédié `tabkiosk-mqtt-lifecycle`, jamais le principal |
| `KioskLog` | n'importe lequel (synchronisé) |
| Téléchargement / installation OTA | thread dédié `tabkiosk-updater` |
| Voix : modèle, `AudioRecord`, Vosk | thread dédié `tabkiosk-voice` (un seul à la fois) ; résultats repostés sur le principal |
| `Voice.sync` / `Voice.stop` | principal |
| `SleepSchedule.evaluate` | principal (heartbeat 30 s) |
| `UiHolder.ui` lecture/écriture | n'importe lequel (volatile) |
| `MqttAsyncClient.publish/subscribe` | n'importe lequel (thread-safe) |
| `SharedPreferences` | n'importe lequel |
| `State.snapshot` | n'importe lequel |
| `ProfileManager.applyPending` | principal, tout premier appel de `KioskApp.onCreate`, **avant toute création de WebView ou `CookieManager`** |
| `ProfileManager.switchTo` | principal ; le processus est tué ~0,8 s après la réponse |

**Invariant :** aucun appel WebView ou `Window` depuis un thread de fond. `HttpApiServer`
reposte via `dispatchOnMain` (attente ≤ 10 s) ; `MqttManager` reposte via
`Handler(Looper.getMainLooper())` ; le bridge reposte via `runOnUiThread`.

## Cycle de vie

- Une seule instance de `KioskActivity` (`singleTask`), enregistrée dans `UiHolder` à
  `onCreate`/`onResume`, retirée si c'est encore elle à `onDestroy`.
- Une seule instance de `KioskService` (`instance`), `START_STICKY`, foreground. Tant qu'il
  tourne, il tient un `PARTIAL_WAKE_LOCK` et un `WifiLock` `WIFI_MODE_FULL_HIGH_PERF` : écran
  éteint, le CPU et le Wi-Fi restent éveillés pour MQTT, HTTP et la voix (BUG-017).
- `KioskService.start()` est idempotent ; **le service NE DOIT PAS redémarrer ses transports si
  leur configuration n'a pas changé**. Empreinte comparée : `http_enabled`, `http_port`,
  `mqtt_enabled`, `mqtt_uri`, `mqtt_user`, `mqtt_pass`, topic de base, `device_id`. Le serveur
  HTTP est aussi relancé s'il n'est plus vivant. Le token est lu à chaque requête (BUG-004).
- `MqttManager.stop()` NE DOIT PAS bloquer l'appelant ; l'arrêt d'un client précède toujours le
  démarrage du suivant (exécuteur mono-thread partagé) (BUG-010).
- `FaviconCache` NE DOIT faire aucun accès réseau sur le thread principal ; ses rappels
  reviennent sur le thread principal (FEAT-031).
- Le watchdog relance le service s'il est absent et l'activité si `UiHolder.ui` est vide et
  `launch_on_boot` vrai ; il ne peut rien après `force-stop` (BUG-009).
- La suspension du lock task (`KioskRuntime.kioskSuspended`) n'est pas persistée.
- Le device owner ne peut être retiré que par reset usine : l'app n'appelle jamais
  `clearDeviceOwnerApp()`.

## API HTTP

- Base : `http://<ip>:<httpPort>` (défaut `8080`), écoute `0.0.0.0`.
- Débit (FEAT-017) : par IP et par minute, 10 échecs d'authentification ⇒ `429` pour toute
  requête de cette IP jusqu'à la fin de la fenêtre ; au-delà de `http_rate_limit` requêtes
  authentifiées (défaut 60, 0 = illimité) ⇒ `429`, `Retry-After: 60`. `/health` exempté.
- Auth : `X-Token: <token>` ou `?token=<token>`, comparé en temps constant. **Fail-closed** : si
  le token configuré est vide, toutes les routes protégées DOIVENT répondre `401` (BUG-001).
- `/health` et `/admin` sont les seules routes publiques. `/admin` sert une page statique sans
  donnée (FEAT-036) avec CSP stricte, `X-Frame-Options: DENY`, `Referrer-Policy: no-referrer`,
  sans CORS ; elle n'est ni authentifiée ni limitée.
- Réponse JSON UTF-8, `Cache-Control: no-store`, CORS `*`.

### Routes

| Méthode | Route | Auth | Réponse | Statut |
|---|---|---|---|---|
| GET | `/health` | non | `{"ok":true}` | Fait |
| GET | `/admin`, `/admin/` | non | `text/html` (`assets/admin/index.html`) | Fait (FEAT-036) |
| GET | `/` et `/index.html` | oui | `status.html` | Fait |
| GET | `/local/<page>` | oui | une des 4 pages HTML (liste blanche), sinon `404` | Fait (BUG-012) |
| GET | `/api/state` | oui | snapshot d'état | Fait |
| GET | `/api/ping` | oui | `{"ok":true,"pong":true}` | Fait |
| GET | `/api/logs?limit=` | oui | `{"ok":true,"count":n,"lines":[…]}`, `limit` 1-200 | Fait (FEAT-002) |
| GET | `/api/show?url=` | oui | `{"ok":true}`, `400` si absente/refusée, `500` si échec | Fait (BUG-002) |
| POST | `/api/command` | oui | réponse de commande, statut selon l'issue | Fait |
| GET | `/api/command?cmd=…` | oui | réponse de commande ; paramètre non scalaire ⇒ `400` | Fait (BUG-016) |
| GET | `/api/config[?secrets=1][&defaults=1]` | oui | `{"ok":true,"config":{…}}`, secrets omis par défaut ; `defaults=1` ajoute les valeurs par défaut des clés absentes | À recetter (FEAT-003) ; `defaults=1` fait (FEAT-036) |
| POST | `/api/config` | oui | `{"ok":true,"applied":[…]}` ou `400` (tout ou rien) | À recetter (FEAT-003) |
| GET | `/api/screenshot[?scale&format&quality]` | oui | `image/png` / `image/jpeg`, `400` si paramètre invalide, `503` | À recetter (FEAT-012) |
| OPTIONS | `*` | non | préflight CORS | Fait |

### Enveloppe et codes

```json
{ "ok": true }
{ "ok": false, "error": "missing url" }
```

| Code | Usage |
|---|---|
| `200` | Succès (`ok:true`) |
| `400` | Validation échouée (paramètre, URL, page, commande inconnue, JSON invalide, non scalaire) |
| `401` | Token absent, faux, ou token serveur vide |
| `404` | Route ou page inconnue |
| `405` | Méthode refusée (`/api/config`) |
| `413` | Corps > 64 Ko d'après `Content-Length` |
| `429` | Débit dépassé (FEAT-017) |
| `500` | Exception pendant l'exécution |
| `503` | UI indisponible ou thread principal occupé > 10 s |

Changement v0.2.0 : une commande refusée répondait `200` avec `ok:false` ; elle répond `400`.

### Limites

| Limite | Valeur | Statut |
|---|---|---|
| Corps POST | ≤ 64 Ko | Fait (BUG-013) |
| Attente dispatch UI | 10 s, puis `503` | Fait |
| Attente capture | 5 s | Fait |
| `GET /api/command` | scalaires uniquement ; clé répétée ou `[]` ⇒ `400` | Fait (BUG-016) |
| Journaux | 200 lignes en mémoire | Fait (FEAT-002) |

## MQTT

| Paramètre | Valeur |
|---|---|
| Client ID | `tabkiosk-<deviceId>` |
| Clean session | vrai |
| Reconnexion auto | vrai |
| Keepalive | 30 s |
| Timeout connexion | 10 s |
| QoS | 1 (abonnement et publication) |
| TLS | `ssl://` avec validation standard |

### Topics

| Topic | Sens | Retenu | Contenu |
|---|---|---|---|
| `<base>/cmd` | entrant | non | commande JSON |
| `<base>/state` | sortant | **oui** | snapshot d'état |
| `<base>/event` | sortant | non | `{ok, event, ts, …}` |

`<base>` = `mqtt_base` si non vide, sinon `tabkiosk/<deviceId>`.

### Last Will

```json
{"state":"offline","deviceId":"tab-a1b2c3"}
```

Publié par le broker sur `<base>/state`, QoS 1, retenu, en cas de disparition du client. Lors
d'un arrêt volontaire, l'app publie elle-même ce message avant de se déconnecter.

### TLS (FEAT-018)

Avec `ssl://`, si `mqtt_ca` et/ou `mqtt_client_cert` + `mqtt_client_key` sont renseignés, la
connexion utilise une `SSLSocketFactory` dédiée : la CA remplace le magasin système, le couple
certificat/clé (PEM, clé PKCS#8 RSA ou EC) sert à l'authentification mutuelle. Vérification du
nom d'hôte conservée.

### Découverte Home Assistant (FEAT-016)

Si `ha_discovery`, à chaque connexion : une configuration retenue QoS 1 par entité sur
`<ha_prefix>/<component>/tabkiosk_<deviceId>/<object>/config`. Entités : `sensor/battery`,
`binary_sensor/charging`, `switch/screen`, `number/brightness`, `number/volume`,
`text/url`, `button/reload`, `button/home`, `switch/voice` (`voice.enabled`, payloads
`{"cmd":"voice","enabled":true|false}`, `state_on`/`state_off` `ON`/`OFF`), `sensor/voice_text`
(`voice.lastText`), `sensor/app_uptime`, et `button/shortcut_<n>` par
raccourci configuré (payload `{"cmd":"shortcut","index":n}`). Les emplacements vides et
l'entité retirée `switch/playlist` sont toujours publiés vides (retenus) pour être supprimés.
Entités `text/shortcut_<n>_url` et `text/shortcut_<n>_label` (n = 1-5, `entity_category: config`,
`max` 255 / 24) : lecture dans `state.shortcuts`, écriture par `setShortcut` (FEAT-033).
Entité `select/profile` (FEAT-034) : options = noms des profils (« Commun » compris), lecture
`profile.name`, commande `{"cmd":"profile","name":…}` ; publiée seulement s'il existe au moins
un profil utilisateur, sinon publiée vide (supprimée).
Aucune entité de mise à jour n'est publiée par l'app (FEAT-035 abandonné) : l'entité `update`
est déclarée côté HA ([how-to](../docs/how-to/mettre-a-jour-depuis-home-assistant.md)).
Un changement de raccourci ou de profil republie la découverte sur la session ouverte, sans
reconnexion (`KioskService.discoveryChanged` → `MqttManager.republishDiscovery`).
Lecture sur `<base>/state`, commandes sur `<base>/cmd`, disponibilité par `state`.
Désactivation : configurations vides retenues publiées à la connexion suivante
(`ha_published` mémorise une publication antérieure).

`deviceId` respecte `[A-Za-z0-9._-]{1,32}` et `mqtt_base` ne contient ni `+`, ni `#`, ni niveau
vide : le topic est toujours publiable (BUG-014).

### Événements

```json
{"ok":true,"event":"ack","ts":1733000000}
{"ok":false,"error":"unknown command: foo","event":"error","ts":1733000000}
{"ok":false,"error":"invalid json","event":"error","ts":1733000000}
```

L'événement est `ack` si la réponse a `ok:true`, `error` sinon. La mise à jour OTA publie en
plus un événement `update` par étape : `{ok, status, message, event:"update", ts}`. Une bascule
de profil publie `{index, name, event:"profile", ts}` avant le redémarrage (FEAT-034).
La voix publie `{type, text?, conf?, command?, ok?, error?, event:"voice", ts}` : `type` =
`wake` (mot-clé seul), `command` (phrase de la grammaire ; `command`/`ok`/`error` si elle porte
une commande) ou `rejected` (mot-clé sûr suivi d'une phrase hors grammaire ou peu sûre). Un
mot-clé sous le seuil ne publie rien (FR-VOI-09).
Les minuteurs publient `{type, id, label, seconds, event:"timer", ts}` par minuteur concerné :
`type` ∈ `started`, `paused`, `resumed`, `stopped`, `finished`, `expired` (FEAT-037).

`ts` = secondes Unix.

## Commandes

Enveloppe : objet JSON avec `cmd` obligatoire. Une commande inconnue produit
`{"ok":false,"error":"unknown command: <cmd>"}`.

| `cmd` | Paramètres | Effet | Statut |
|---|---|---|---|
| `ping` | — | `ok` + `state` | Fait |
| `showUrl` | `url` | charge l'URL ; schéma refusé ⇒ erreur | Fait (BUG-002) |
| `showPage` | `page` (défaut `status`), `title`, `msg`, `reason` | charge une page locale (liste blanche) avec ses paramètres | Fait (BUG-011) ; paramètres À recetter (FEAT-011) |
| `home` | — | URL de démarrage ou statut | Fait |
| `reload` | — | recharge | Fait |
| `back` / `forward` | — | historique | Fait |
| `screenOn` / `wake` | — | réveil | Fait |
| `screenOff` / `sleep` | — | verrouillage | Fait |
| `brightness` | `value` 1-255 | luminosité | Fait |
| `js` | `code` | JS si `allow_js` | Fait |
| `shortcut` | `index` 1-5 | affiche l'URL du raccourci (même contrôle que `showUrl`), répond `index`, `url` | À recetter (FEAT-031) |
| `setShortcut` | `index` 1-5, `url`, `label` (au moins un) | mise à jour partielle persistée, barre redessinée, découverte HA republiée ; répond `index`, `url`, `label` | À recetter (FEAT-033) |
| `profile` | `index` 0-5 ou `name` | bascule de profil, **sans PIN** ; répond `index`, `name`, `restarting` puis redémarre l'app | À recetter (FEAT-034) |
| `setProfile` | `index` 1-5, `name`, `pin`, `clearPin` (au moins un) | crée/modifie le profil ; PIN haché ; répond `index`, `name`, `pin` (booléen) | À recetter (FEAT-034) |
| `deleteProfile` | `index` 1-5 | supprime le profil et ses données ; profil actif ⇒ bascule sur 0 ; répond `index`, `restarting` | À recetter (FEAT-034) |
| ~~`playlist`, `playlistStart`, `playlistStop`, `next`, `prev`~~ | — | retirées ⇒ `unknown command` | Retiré (FEAT-032) |
| `speak` | `text` (obligatoire) | TTS, moteur unique | Fait (BUG-015) |
| `beep` | — | bip | Fait |
| `volume` | `value` 0-100, `stream` | volume du flux (défaut `music`), répond `volume` | À recetter (FEAT-013) |
| `mute` / `unmute` | `stream` | coupe / rétablit, répond `muted` | À recetter (FEAT-013) |
| `openSettings` | — | dialogue PIN | Fait |
| `exitKiosk` | `pin` | vérifie le PIN, `stopLockTask`, barre d'état réactivée ; répond `lockTask` | Fait (FEAT-006) |
| `enterKiosk` | — | reprend le lock task (`kiosk_lock` requis) | Fait (FEAT-006) |
| `restart` | — | relance l'activité | Fait |
| `reboot` | — | `dpm.reboot` après 1 s, device owner requis | À recetter (FEAT-004) |
| `update` | `url`, `sha256` | OTA en arrière-plan, répond `status:"downloading"` | À recetter (FEAT-015) |
| `voice` | `enabled` | enregistre `voice_enabled`, applique (`Voice.sync`), répond `voice` (objet d'état) | Fait (FEAT-029) |
| `timer` | `action` ∈ `start` (`seconds`, `label`), `pause`, `resume`, `stop` (`id` facultatif) | minuteur en surimpression ; sans `id` : tous ceux concernés, `stop` = ceux qui sonnent s'il y en a, sinon tous ; répond `timers` (+ `id` pour `start`) | Fait (FEAT-037) |

### Validation

| Règle | Comportement attendu |
|---|---|
| Schémas d'URL | `http://`, `https://`, `file:///android_asset/`, `about:` uniquement |
| Liste blanche | si `url_whitelist` non vide, hôte `http(s)` obligatoirement listé (`url not in whitelist`) |
| `volume.value` | 0-100 ; `stream` ∈ `music`, `alarm`, `notification`, `ring`, `system` |
| `update.url` | `http(s)` ; `sha256` = 64 hex si présent ; une seule mise à jour à la fois |
| APK OTA | même paquet, même certificat, `versionCode` ≥ installé, ≤ 100 Mo |
| `brightness` | borné à 1-255 |
| `shortcut.index` | 1-5 (`index must be 1-5`) ; emplacement renseigné (`shortcut <n> not set`) |
| `setShortcut` | `index` 1-5 ; `url` ou `label` présent ; `Shortcuts.validate` : URL vide ou acceptée par `UrlPolicy` (`url not allowed`), libellé ≤ 24 |
| `profile` | `name` (casse ignorée) ou `index` d'un profil existant (`unknown profile`, `profile <n> not set`, `missing index or name`) |
| `setProfile` | `index` 1-5 ; `name`, `pin` ou `clearPin` présent ; nom non vide (`use deleteProfile`), ≤ 16, unique, ≠ « Commun » ; `pin` = 4 chiffres |
| `deleteProfile` | `index` 1-5, emplacement renseigné |
| `showPage` | whitelist `status`, `screensaver`, `offline`, `alert` (suffixe `.html` optionnel) |
| `js` | refusé si `allow_js=false` |
| `speak.text` | non vide |
| `exitKiosk.pin` | égal au PIN des réglages |
| `screenOff` | admin actif requis, sinon fallback luminosité |
| `voice.enabled` | obligatoire (`missing enabled`) ; booléen, ou `true`/`false`/`1`/`0`/`on`/`off` en GET |
| `timer` | `action` obligatoire ; `start` : `seconds` 1-86400, `label` ≤ 32, 5 minuteurs au plus ; `id` > 0 et existant (`timer <n> not found`) ; sans `id`, au moins un minuteur concerné (`no running timer`, `no paused timer`, `no timer`) |

Une validation échouée DOIT produire `400` en HTTP et un événement `error` en MQTT, sans effet
de bord (exception `CommandRouter.InvalidCommand`).

## Schéma d'état

Identique en HTTP (`/api/state`) et MQTT (`<base>/state`).

| Champ | Type | Sémantique |
|---|---|---|
| `state` | string | `online` (le LWT fournit `offline`) |
| `deviceId` | string | Identifiant appareil |
| `url` | string | URL courante, vide avant chargement |
| `screen` | string | `on`/`off` — `PowerManager.isInteractive`, republié à `SCREEN_ON`/`SCREEN_OFF` |
| `brightness` | int | 1-255, `-1` avant application |
| `shortcuts` | array | Raccourcis configurés : `{index, label, url}` (FEAT-031 ; remplace `playlist`, retiré) |
| `profile` | object | Profil actif `{index, name}` (0 = « Commun ») (FEAT-034) |
| `profiles` | array | `{index, name, pin}` (`pin` booléen ; le hachage n'est jamais exposé) |
| `kioskLock` | bool | App en lock task (`ActivityManager.lockTaskModeState`) |
| `volume` | int | Volume du flux `music` en %, `-1` si illisible |
| `muted` | bool | Flux `music` coupé |
| `update` | string | Dernière étape OTA, vide si aucune |
| `voice` | object | `{enabled, status, error, lastText, missingWords}` ; `status` ∈ `off`, `no_permission`, `downloading`, `unpacking`, `loading`, `listening`, `active`, `error` (v0.4.0) |
| `timers` | array | `{id, label, seconds, state, remaining, endsAt}` ; `state` ∈ `running`, `paused`, `ringing` ; `remaining` en s (arrondi au-dessus) ; `endsAt` en s epoch si `running`, sinon 0 (FEAT-037) |
| `battery` | int | Pourcentage, `-1` si inconnu |
| `charging` | bool | En charge |
| `ip` | string | Première IPv4 non-loopback |
| `httpPort` | int | Port configuré |
| `httpEnabled` | bool | Serveur activé |
| `http` | string | URL HTTP locale si disponible |
| `mqtt` | bool | MQTT activé et URI non vide |
| `mqttTopic` | string | `<base>` |
| `webview` | string | Version du WebView système |
| `version` | string | Version de l'app |
| `lastError` | string | Dernière erreur, vide sinon |
| `uptime` | int | Secondes depuis le boot **de l'appareil** |
| `appUptime` | int | Secondes depuis le démarrage **du processus de l'app** |

## Configuration

Fichier `SharedPreferences` **`kiosk`**. Les clés sont stables : aucune migration n'existe.

| Clé | Type | Défaut | Contrainte |
|---|---|---|---|
| `device_id` | string | `tab-<6 hex>` | `[A-Za-z0-9._-]{1,32}` ; invalide ⇒ régénéré |
| `start_url` | string | `""` | Vide ⇒ statut |
| `http_enabled` | bool | `true` | — |
| `http_port` | int | `8080` | 1024-65535 ; hors plage ⇒ `8080` |
| `http_token` | string | 16 hex | Non vide ; vide ⇒ régénéré |
| `mqtt_enabled` | bool | `false` | — |
| `mqtt_uri` | string | `""` | `tcp://` ou `ssl://` |
| `mqtt_user` | string | `""` | — |
| `mqtt_pass` | string | `""` | Jamais exposé |
| `mqtt_base` | string | `""` | Vide ou invalide ⇒ `tabkiosk/<deviceId>` |
| `launch_on_boot` | bool | `true` | — |
| `keep_awake` | bool | `true` | — |
| `kiosk_lock` | bool | `false` | Device owner requis |
| `allow_js` | bool | `false` | — |
| `brightness` | int | `200` | 1-255 |
| `shortcut_<n>_url` (n = 1-5) | string | `""` | Vide ⇒ bouton masqué ; sinon `http(s)` + liste blanche |
| `shortcut_<n>_label` (n = 1-5) | string | `""` | ≤ 24 caractères |
| `pin` | string | `1234` | Non vide |
| `profile_<n>_name` (n = 1-5) | string | `""` | Vide ⇒ emplacement libre ; ≤ 16, unique, ≠ « Commun » |
| `profile_<n>_pin` (n = 1-5) | string | `""` | Vide ou `sel:sha256` hex (32:64) ; **secret** |
| `active_profile` | int | `0` | 0-5 ; emplacement vide ⇒ 0 ; écrit en `commit()` ; non exporté |
| `url_whitelist` | string | `""` | Un motif par ligne (`hôte`, `*.domaine`, `hôte:port`) |
| `block_uninstall` | bool | `false` | Device owner |
| `sleep_start` / `sleep_end` | string | `""` | `HH:MM`, les deux ou aucun |
| `idle_sleep_min` | int | `0` | 0-1440 |
| `ha_discovery` | bool | `false` | — |
| `ha_prefix` | string | `homeassistant` | Topic valide |
| `mqtt_ca` | string | `""` | PEM |
| `mqtt_client_cert` / `mqtt_client_key` | string | `""` | PEM, ensemble ; clé PKCS#8 ; clé = secret |
| `http_rate_limit` | int | `60` | 0-10000 |
| `ha_published` | bool | `false` | Interne, non exporté |
| `voice_enabled` | bool | `false` | FR-VOI-06 |
| `wake_word` | string | `hey jarvis` | 1-4 mots, `[\p{L}' -]`, normalisé en minuscules ; ancienne valeur `ok tablette` effacée au démarrage |
| `voice_grammar` | string | grammaire par défaut (15 phrases) | `VoiceGrammar.parse` sans erreur : ≤ 50 phrases, ≤ 64 car., `[\p{L}' -]`, uniques ; `| {JSON}` facultatif |
| `voice_confidence` | int | `70` | 0-100 (% de confiance minimale par mot) |
| `voice_reply` | bool | `false` | FEAT-030 ; pour un minuteur, répète la durée comprise ; formule tirée parmi ≥ 10 variantes par action (FEAT-038) |
| `voice_timers` | bool | `true` | FEAT-037 : ajoute les phrases de minuteur intégrées (`TimerGrammar`, ~320) à la grammaire |
| `voice_model_url` | string | `https://alphacephei.com/vosk/models/vosk-model-small-fr-0.22.zip` | `http(s)` ; vide ⇒ défaut |
| `voice_model_sha256` | string | `cabf6180e177eb9b3a9a9d43a437bd5e549f3a7d09525e5d69a3fed787be12ad` | 64 hex ; vide ⇒ défaut |

Clés retirées (FEAT-032) : `playlist`, `playlist_dwell`, `playlist_autostart` — effacées au
démarrage (`ensureDefaults`), ignorées sans erreur à l'import.

Détail utilisateur : [docs/reference/configuration.md](../docs/reference/configuration.md).

## Voix (v0.4.0)

Modèle : zip téléchargé depuis `voice_model_url` (≤ 300 Mo, ≤ 600 Mo décompressé, entrées hors
du dossier refusées), SHA-256 égal à `voice_model_sha256`, installé dans
`filesDir/voice/model` (racine ou unique sous-dossier contenant `am/final.mdl`). Vocabulaire
extrait dans `filesDir/voice/vocab.txt` (`graph/words.txt`, sinon table de symboles OpenFst de
`graph/Gr.fst`). `filesDir/voice/model.sha256` mémorise l'empreinte installée.

Reconnaissance : 16 kHz mono 16 bits (`VOICE_RECOGNITION`), blocs de 100 ms ; deux
`Recognizer` à grammaire, mode de fin de phrase `SHORT` :

| Phase | Grammaire | Résultat accepté |
|---|---|---|
| Veille | `["<mot-clé>", "<mot-clé> <phrase>"…, "[unk]"]` | texte = mot-clé (⇒ fenêtre) ou mot-clé + phrase |
| Fenêtre (6 s) | `["<phrase>"…, "[unk]"]` | texte = phrase ; bruit ignoré, fin à 6 s |

Seuil : chaque mot du mot-clé ≥ `voice_confidence` sinon rien ; chaque mot de la phrase ≥ seuil
sinon `rejected`. Les phrases dont un mot manque au vocabulaire sont retirées
(`voice.missingWords`) ; un mot-clé hors vocabulaire ⇒ `error`. Nouvel essai après `error` au
plus toutes les 5 min (heartbeat). Permission `RECORD_AUDIO` : accordée par
`setPermissionGrantState` en device owner, sinon demandée par l'activité.

## Minuteurs (FEAT-037)

Phrases intégrées (`voice_timers`), ajoutées **après** `voice_grammar` (une phrase utilisateur
identique l'emporte), hors limite de 50 ; leurs mots absents du modèle les retirent sans les
lister dans `missingWords`. Départ = début (`minuteur`, `minuteur de`, `lance un minuteur de`,
`mets un minuteur de`, élision `d'un`/`d'une`) × durée (10-50 s, 1-60 min, quart, demi et trois
quarts d'heure, 1-4 h, 1 h ¼, 1 h ½, 2 h ½) ⇒ `{"cmd":"timer","action":"start","seconds":N}`.
Pause, reprise, arrêt : `pause`, `pause minuteur`, `minuteur en pause`,
`mets le minuteur en pause` ; `reprends|relance|continue le minuteur` ; `stop`, `stop minuteur`,
`arrête|annule le minuteur`. Réponse TTS propre à la phrase (`Phrase.reply`, un `Replies.Reply`) si `voice_reply`.

Réponses parlées (FEAT-038) : `Replies` associe à chaque action (confirmation, échec, phrase
non comprise, départ, pause, reprise, arrêt et fin de minuteur, avec ou sans `label`) au moins
10 formules courtes, au tutoiement. Le tirage est aléatoire mais n'en reprend aucune des 3
dernières de la même action. `{s}` reçoit la durée ou le `label` ; « de un/une/1 » est élidé
(« d'une minute »). Non configurable. La commande `speak` n'est pas concernée.

Cycle : `running` ⇄ `paused` ; `running` → `ringing` à l'échéance (réveil de l'écran, phrase,
bip toutes les 2 s, tu pendant 6 s après le mot-clé) ; `ringing` → retiré par `stop` ou après
2 min (`expired`). Échéance : `Handler` + `AlarmManager.setExactAndAllowWhileIdle`
(`ELAPSED_REALTIME_WAKEUP`, `TimerAlarmReceiver`) ; wake lock partiel pendant la sonnerie.
Persistance : préférences `timers` (hors `kiosk`, jamais exportées), heure murale, `commit()`.

## Pages locales et bridge

Pages : `status.html`, `screensaver.html`, `offline.html`, `alert.html`, servies en
`file:///android_asset/local/<page>` et `GET /local/<page>`.

| Méthode | Retour | Garde |
|---|---|---|
| `TabKiosk.state()` | JSON string | Aucune (non sensible) |
| `TabKiosk.version()` | string | Aucune |
| `TabKiosk.isKiosk()` | bool | Aucune |
| `TabKiosk.openSettings()` | — | Page locale + thread UI |
| `TabKiosk.command(json)` | — | Page locale + thread UI |

`isLocalPage()` accepte `file:///android_asset/`, `http://127.0.0.1:` et `http://localhost:`.
Toute autre origine est refusée pour les méthodes d'action.

## Device owner

Appliqué seulement si `dpm.isDeviceOwnerApp(packageName)` :

| Policy | API | Effet |
|---|---|---|
| `setLockTaskPackages` | 21 | Autorise l'app en lock task |
| `setStatusBarDisabled` | 23 | Masque la barre d'état ; réactivée pendant une suspension `exitKiosk` |
| `setKeyguardDisabled` | 23 | Désactive le keyguard |
| `setLockTaskFeatures(0)` | 28+ | Restreint les features |
| `addPersistentPreferredActivity` | 21 | HOME sur TabKiosk |
| `setGlobalSetting(STAY_ON_WHILE_PLUGGED_IN)` | 21 | Écran allumé sur secteur |
| `setUninstallBlocked(block_uninstall)` | 21 | Désinstallation bloquée ou non (FEAT-005) |
| `reboot` | 24 | Commande `reboot` uniquement (FEAT-004) |
| `PackageInstaller` (session) | 21 | Installation OTA silencieuse (FEAT-015) |

`startLockTask()` n'est appelé que si `kiosk_lock`, device owner et kiosque non suspendu.
`stopLockTask()` n'est appelé que par `exitKiosk` (PIN vérifié).

## Modèle d'erreur

| Source | Comportement |
|---|---|
| HTTP, paramètre invalide | `400` + `{ok:false,error}` |
| HTTP, JSON invalide | `400` `invalid json` |
| HTTP, exception | `500` + message, journalisée |
| MQTT, payload invalide | événement `error`, connexion conservée |
| MQTT, commande inconnue | événement `error` |
| Démarrage transport | `lastError` renseigné, service conservé |
| Démarrage activité impossible | `500`, aucun crash (BUG-002) |
| Toute erreur ci-dessus | ligne dans `KioskLog` |

## Gardes de compatibilité

| Fonction | Garde |
|---|---|
| `setShowWhenLocked` / `setTurnScreenOn` | `SDK_INT >= 27` |
| `setLockTaskFeatures` | `SDK_INT >= 28` |
| `NotificationChannel` | `SDK_INT >= 26` |
| `WebSettings.mixedContentMode` | `SDK_INT >= 21` |

## Invariants à ne jamais casser

1. Un seul routeur : HTTP, MQTT et bridge produisent le même effet.
2. Aucun appel WebView hors du thread principal.
3. `/health` et `/admin` (page statique sans donnée) sont les seules routes HTTP publiques ;
   aucune route publique ne pilote l'appareil ni ne renvoie de donnée.
4. Le bridge n'agit que sur une page locale.
5. Les clés de préférences et topics MQTT restent stables.
6. L'état MQTT est retenu, le LWT est `offline`.
7. Aucun `clearDeviceOwnerApp`.
8. Aucune dépendance AndroidX ou Compose.
9. L'APK reste signé par la clé de `keystore/`.
10. Aucun APK installé par OTA s'il n'est pas signé par la clé de l'app installée.
11. Rien ne crée de WebView ni n'appelle `CookieManager` avant `ProfileManager.applyPending`
    (FEAT-034) ; le PIN d'un profil n'est jamais journalisé, exporté sans `secrets=1`, ni renvoyé.
12. Voix : l'audio n'est jamais écrit ni envoyé ; le micro n'est ouvert que si `voice_enabled`,
    et l'indicateur est visible tant qu'il l'est ; un modèle n'est installé qu'avec la bonne
    empreinte SHA-256 ; une phrase n'agit que par `CommandRouter`.
13. Minuteurs : la liste n'est modifiée que sur le thread principal ; les autres threads lisent
    une copie immuable (`Timers.list`, `Timers.snapshot`).
