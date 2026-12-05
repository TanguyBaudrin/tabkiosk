# Référence — Commandes

Toutes les commandes passent par `CommandRouter` et sont donc identiques en HTTP et en MQTT.
Format général : un objet JSON avec un champ `cmd` obligatoire.

```json
{ "cmd": "showUrl", "url": "https://example.com" }
```

Réponse :

```json
{ "ok": true }
```

En cas d'erreur :

```json
{ "ok": false, "error": "missing url" }
```

Une commande est **validée avant toute action** : en cas de refus, aucun effet de bord. En HTTP,
un refus répond `400` et une exception `500` ; en MQTT, les deux produisent un événement `error`.

---

## Tableau des commandes

| `cmd` | Paramètres | Effet |
|---|---|---|
| `ping` | — | Répond `ok` + un snapshot d'état complet |
| `showUrl` | `url` (string, obligatoire) | Charge l'URL dans le WebView ; schéma interdit ⇒ refus |
| `showPage` | `page` (string, défaut `status`), `title`, `msg`, `reason` | Charge une page locale embarquée, avec ses paramètres ; page inconnue ⇒ refus |
| `home` | — | Recharge l'URL de démarrage (ou la page de statut si vide) |
| `reload` | — | Recharge la page courante |
| `back` | — | Historique WebView : précédent |
| `forward` | — | Historique WebView : suivant |
| `screenOn` / `wake` | — | Réveille l'écran, ramène l'activité au premier plan |
| `screenOff` / `sleep` | — | Éteint l'écran (admin d'appareil requis) |
| `brightness` | `value` (int 1-255, défaut 180) | Applique et mémorise la luminosité |
| `js` | `code` (string) | Exécute du JS — **refusé si `allowJs` est faux** |
| `shortcut` | `index` (int 1-5, obligatoire) | Affiche l'URL du raccourci n (même effet qu'un appui sur le bouton de la barre de gauche) |
| `setShortcut` | `index` (int 1-5, obligatoire), `url`, `label` | Modifie et enregistre le raccourci n ; `url` vide ⇒ emplacement vidé |
| `profile` | `index` (int 0-5) **ou** `name` | Bascule sur ce profil de navigation ; **redémarre l'app** (~3 s). Sans PIN |
| `setProfile` | `index` (int 1-5, obligatoire), `name`, `pin`, `clearPin` | Crée ou modifie le profil n (nom, PIN à 4 chiffres) |
| `deleteProfile` | `index` (int 1-5, obligatoire) | Supprime le profil n **et ses cookies/sessions** |
| `speak` | `text` (string, obligatoire) | Synthèse vocale (français si disponible) |
| `beep` | — | Bip système |
| `volume` | `value` (int 0-100, obligatoire), `stream` | Règle le volume d'un flux (défaut `music`) |
| `mute` / `unmute` | `stream` | Coupe / rétablit le son d'un flux (défaut `music`) |
| `openSettings` | — | Ouvre la boîte de dialogue PIN |
| `exitKiosk` | `pin` (string, obligatoire) | Quitte le lock task jusqu'au prochain redémarrage |
| `enterKiosk` | — | Reprend le lock task après un `exitKiosk` |
| `restart` | — | Relance l'activité kiosque |
| `reboot` | — | Redémarre la tablette (device owner requis) |
| `update` | `url` (string, obligatoire), `sha256` | Télécharge et installe un nouvel APK |
| `voice` | `enabled` (bool, obligatoire) | Active ou coupe l'écoute vocale ; `false` ferme le micro aussitôt |
| `timer` | `action` (obligatoire : `start`, `pause`, `resume`, `stop`), `seconds`, `label`, `id` | Lance, met en pause, reprend ou arrête un minuteur affiché en surimpression |

## Détails

### `showUrl`

Schémas autorisés : `http://`, `https://`, `file:///android_asset/`, `about:`.
Tout autre schéma est refusé : `{"ok":false,"error":"url scheme not allowed"}` (`400` en HTTP).

Si une [liste blanche d'URLs](configuration.md#liste-blanche-durls) est configurée, une URL
`http(s)` dont l'hôte n'y figure pas est refusée : `{"ok":false,"error":"url not in whitelist"}`.
Les pages embarquées et `about:` restent toujours autorisées. La même règle bloque les liens et
redirections cliqués dans la page.

```json
{"cmd":"showUrl","url":"file:///android_asset/local/alert.html?title=Alerte&msg=Porte%20ouverte"}
```

### `showPage`

Pages disponibles : `status`, `screensaver`, `offline`, `alert`.
Le suffixe `.html` est optionnel. Tout autre nom est refusé :
`{"ok":false,"error":"unknown page (allowed: alert, offline, screensaver, status)"}`.

Paramètres natifs (les autres clés sont ignorées) :

| Page | Paramètres |
|---|---|
| `alert` | `title`, `msg` |
| `offline` | `reason` |

```json
{"cmd":"showPage","page":"alert","title":"Alerte","msg":"Porte du garage ouverte"}
```

```json
{"cmd":"showPage","page":"screensaver"}
```

### `brightness`

La valeur est appliquée **au niveau de la fenêtre** de l'application (pas de permission système),
et persistée dans la configuration.

```json
{"cmd":"brightness","value":120}
```

### `js`

Nécessite l'option **Autoriser l'injection JavaScript** dans les réglages. Sinon :

```json
{"ok":false,"error":"js injection disabled in settings"}
```

```json
{"cmd":"js","code":"document.querySelector('#ok')?.click()"}
```

### `shortcut`

```json
{"cmd":"shortcut","index":2}
```

- `index` de 1 à 5 : l'emplacement dans les réglages (pas la position à l'écran, qui saute les
  emplacements vides).
- `index` hors 1-5 ⇒ `400` `index must be 1-5` ; emplacement sans URL ⇒ `400` `shortcut 2 not set`.
- L'URL passe par les mêmes contrôles que `showUrl` (schéma, liste blanche).
- Réponse : `{"ok":true,"index":2,"url":"https://…"}`.
- En GET : `/api/command?cmd=shortcut&index=2`.

### `setShortcut`

```json
{"cmd":"setShortcut","index":2,"url":"http://ha.maison.lan:8123/lovelace/cameras","label":"Caméras"}
```

- Mise à jour **partielle** : une clé absente garde sa valeur (`{"cmd":"setShortcut","index":2,"label":"Caméras"}`
  ne change que le libellé). Au moins `url` ou `label` est obligatoire.
- `url` vide ⇒ emplacement vidé : le bouton disparaît de la barre et de Home Assistant.
- Mêmes règles que l'écran de réglages : URL acceptée par la politique d'URL (schéma + liste
  blanche), libellé ≤ 24 caractères. Refus ⇒ `400`, rien n'est modifié.
- Effet immédiat : la barre est redessinée et la découverte HA republiée, sans reconnexion MQTT.
- Réponse : `{"ok":true,"index":2,"url":"…","label":"Caméras"}`.
- En GET : `/api/command?cmd=setShortcut&index=2&label=Caméras` (encoder les valeurs).

### `profile`

```json
{"cmd":"profile","name":"Alice"}
{"cmd":"profile","index":0}
```

- Bascule sur un profil de navigation (cookies, localStorage, IndexedDB propres au profil) ;
  `index` 0 = « Commun », toujours présent. `name` est comparé sans tenir compte de la casse.
- **Aucun PIN demandé** : le token HTTP ou l'accès au broker vaut autorisation. Le PIN de profil
  ne protège que l'écran de la tablette.
- Réponse : `{"ok":true,"index":1,"name":"Alice","restarting":true}`, puis l'app **redémarre**
  ~0,8 s plus tard (le processus est relancé pour changer de dossier de données) : MQTT passe
  `offline` puis `online`, l'événement `profile` est publié avant. Profil déjà actif ⇒
  `restarting: false`, rien ne se passe.
- Profil inconnu ou emplacement vide ⇒ `400`.
- En GET : `/api/command?cmd=profile&index=1`.

### `setProfile`

```json
{"cmd":"setProfile","index":1,"name":"Alice","pin":"4321"}
{"cmd":"setProfile","index":1,"clearPin":true}
```

- Mise à jour **partielle** : `name`, `pin` (exactement 4 chiffres) et `clearPin` (`true` = sans
  PIN) sont optionnels, au moins un est requis. Un emplacement vide est créé si `name` est fourni.
- Nom : 16 caractères max, unique (sans tenir compte de la casse), différent de « Commun ». Nom
  vide refusé : utiliser `deleteProfile`.
- Le PIN est stocké haché (SHA-256 salé) ; il n'est **jamais** renvoyé ni journalisé. Il circule
  en clair dans la commande, comme tout payload MQTT/HTTP.
- Réponse : `{"ok":true,"index":1,"name":"Alice","pin":true}` (`pin` = un PIN est défini).
- Effet immédiat sur la barre et sur l'entité HA « Profil », sans reconnexion.

### `deleteProfile`

```json
{"cmd":"deleteProfile","index":1}
```

- Supprime le profil et **efface ses données de navigation**. Profil actif ⇒ bascule sur
  « Commun » (redémarrage, `restarting: true`). `index` 0 ou emplacement vide ⇒ `400`.

### Commandes retirées (v0.3.1)

`playlist`, `playlistStart`, `playlistStop`, `next` et `prev` ont été supprimées avec la
playlist : elles répondent désormais `400` `unknown command`. Utiliser `shortcut` ou `showUrl`.

### `exitKiosk` / `enterKiosk`

```json
{"cmd":"exitKiosk","pin":"1234"}
```

- `exitKiosk` vérifie le PIN des réglages, appelle `stopLockTask()` et réactive la barre d'état.
  Réponse : `{"ok":true,"lockTask":false}`. PIN absent ⇒ `missing pin` ; PIN faux ⇒ `wrong pin`
  (journalisé). Sans effet, mais `ok`, si l'app n'était pas en lock task.
- La suspension n'est **pas persistée** : un redémarrage de l'app ou de la tablette relance le
  lock task si `kiosk_lock` est actif.
- `enterKiosk` reprend le lock task ; refusé si `kiosk_lock` est désactivé, `500` si l'app n'est
  pas device owner.
- Équivalent local : 5 taps → PIN → bouton **Quitter le kiosque** (ou **Reverrouiller le kiosque**).

### `volume` / `mute` / `unmute`

```json
{"cmd":"volume","value":40}
{"cmd":"volume","value":80,"stream":"alarm"}
{"cmd":"mute"}
```

- Flux (`stream`) : `music` (défaut : médias et synthèse vocale), `alarm` (bip), `notification`,
  `ring`, `system`. Flux inconnu ⇒ refus.
- `value` est un pourcentage arrondi au cran le plus proche du flux. Réponse :
  `{"ok":true,"volume":40}` (valeur réellement appliquée).
- `mute`/`unmute` répondent `{"ok":true,"muted":true|false}`.
- Le volume et la coupure du flux `music` sont publiés dans l'état (`volume`, `muted`).

### `reboot`

Redémarre la tablette via `DevicePolicyManager.reboot()`. Exige le **device owner**, sinon erreur
(`500` en HTTP). La réponse part d'abord ; le redémarrage suit une seconde plus tard. Android peut
refuser pendant un appel téléphonique en cours.

### `update`

```json
{"cmd":"update","url":"http://192.168.1.10/tabkiosk/app-release.apk","sha256":"9f2c…"}
```

1. Réponse immédiate `{"ok":true,"status":"downloading"}` ; la suite se fait en arrière-plan.
2. Téléchargement `http(s)` (100 Mo au plus).
3. Si `sha256` est fourni (64 caractères hexadécimaux), l'empreinte doit correspondre.
4. Contrôles : même paquet, **même certificat de signature** que l'app installée, `versionCode`
   supérieur ou égal (pas de rétrogradation).
5. Installation par `PackageInstaller` : silencieuse en device owner, sinon Android demande une
   confirmation à l'écran.
6. L'app redémarre sur la nouvelle version (`MY_PACKAGE_REPLACED`).

Le suivi passe par le champ d'état `update` (`downloading`, `verified`, `installing`,
`confirm`, `installed`, `failed`), par un événement MQTT `update` et par `/api/logs`.
Une seule mise à jour à la fois ; une seconde demande est refusée (`update already running`).
Pas à pas : [Mettre à jour l'application](../how-to/mettre-a-jour-lapplication.md).

### `voice`

```json
{"cmd":"voice","enabled":true}
```

Enregistre `voice_enabled` et applique aussitôt : `false` ferme le micro (indicateur éteint),
`true` télécharge le modèle s'il manque puis ouvre le micro. Répond
`{"ok":true,"voice":{…}}` (même objet que le champ d'état `voice`). En GET, `enabled=true`/`false`
(ou `1`/`0`, `on`/`off`). Sans `enabled` ⇒ `400 missing enabled`.

Les phrases reconnues exécutent leur commande par le **même routeur** que HTTP et MQTT : une
commande vocale refusée l'aurait été aussi par HTTP. Pas à pas :
[Utiliser la voix](../how-to/utiliser-la-voix.md).

### `timer`

```json
{"cmd":"timer","action":"start","seconds":300,"label":"Pâtes"}
{"cmd":"timer","action":"pause","id":1}
{"cmd":"timer","action":"resume"}
{"cmd":"timer","action":"stop"}
```

| `action` | Paramètres | Effet |
|---|---|---|
| `start` | `seconds` (1-86400, obligatoire), `label` (≤ 32 caractères, défaut : la durée, ex. `5 min`) | Ajoute un minuteur (5 au plus) ; la réponse contient son `id` |
| `pause` | `id` facultatif | Met en pause le minuteur `id`, sinon **tous** ceux qui tournent |
| `resume` | `id` facultatif | Reprend le minuteur `id`, sinon tous ceux en pause |
| `stop` | `id` facultatif | Retire le minuteur `id`. Sans `id` : ceux qui **sonnent** s'il y en a (les autres continuent), sinon tous |

Toutes les actions répondent `{"ok":true,"timers":[…]}` (même tableau que le champ d'état
`timers`), plus `id` pour `start`. `pause` sur un minuteur déjà en pause (ou `resume` sur un
minuteur qui tourne) ne change rien et répond `200`.

Refus (`400`, rien n'est modifié) : `missing action`, `missing seconds`,
`seconds must be 1-86400`, `label longer than 32`, `too many timers (max 5)`,
`timer 3 not found`, `id must be a positive integer`, `no running timer`, `no paused timer`,
`no timer`.

À l'échéance, le minuteur **sonne** : écran réveillé, phrase de fin variable (« Minuteur de 5 minutes terminé »,
« Ton minuteur de 5 minutes a sonné »…),
puis un bip toutes les 2 s pendant 2 minutes au plus ; sans `stop`, il est ensuite retiré.
Les minuteurs sont aussi pilotables à la voix et par les boutons de leur carte à l'écran :
[Utiliser les minuteurs](../how-to/utiliser-les-minuteurs.md).

### `screenOff`

Nécessite que l'administrateur d'appareil soit actif. Sinon, la luminosité est baissée au minimum
et l'écran reste allumé (l'état publié reste alors `screen: "on"`, ce qui est exact).

### `screenOn` / `wake`

Acquiert un wake lock de 15 secondes avec `ACQUIRE_CAUSES_WAKEUP`, rallume l'écran et ramène
`KioskActivity` au premier plan.

## Événements MQTT

Chaque commande reçue par MQTT produit un événement sur `<base>/event` :

```json
{"ok":true,"event":"ack","ts":1733000000}
```

En cas de JSON invalide, de validation refusée ou d'exception :

```json
{"ok":false,"error":"unknown command: foo","event":"error","ts":1733000000}
```

La voix publie un événement `voice` (mot-clé, phrase reconnue ou refusée) et les minuteurs un
événement `timer` (lancé, en pause, repris, arrêté, terminé, expiré) : voir
[MQTT — Événements](mqtt.md#événements).

Un changement de profil publie aussi, juste avant le redémarrage :

```json
{"index":1,"name":"Alice","event":"profile","ts":1733000000}
```

L'HTTP renvoie directement la réponse JSON, sans événement.
