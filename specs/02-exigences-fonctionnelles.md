# 02 — Exigences fonctionnelles

Chaque exigence est normative et testable. Statuts : `Fait`, `À recetter` (code, doc et build
faits, test sur API 27 restant), `Partiel`, `À faire`, `Planifié`.
Les identifiants sont stables : ne pas les renuméroter.

## Affichage et navigation

| ID | Exigence | Prio | Statut | Critère d'acceptation | Implémentation |
|---|---|---|---|---|---|
| FR-K-01 | Au lancement, l'app DOIT afficher l'URL de démarrage en plein écran | P0 | Fait | L'URL configurée est visible après ouverture | `KioskActivity.onCreate` |
| FR-K-02 | Si l'URL de démarrage est vide, l'app DOIT afficher `status.html` | P1 | Fait | URL vide ⇒ page de statut | `KioskActivity.onCreate` |
| FR-K-03 | Le mode immersif DOIT être réappliqué à chaque reprise de focus | P1 | Fait | Aucune barre système après un dialogue ou un retour | `hideSystemUi`, `onWindowFocusChanged` |
| FR-K-04 | L'activité DOIT rester en paysage et ne pas recréer le WebView à la rotation | P1 | Fait | Rotation sans rechargement de page | manifest `sensorLandscape`, `configChanges` |
| FR-K-05 | `reload`, `back`, `forward` DOIVENT agir sur le WebView | P2 | Fait | L'historique se comporte comme un navigateur | `KioskActivity` |
| FR-K-06 | Une erreur réseau de la frame principale DOIT afficher `offline.html` sans boucle | P1 | Fait | Mode avion ⇒ page hors ligne, pas de clignotement | `onReceivedError`, `showingOffline` |
| FR-K-07 | Seuls `http(s)://`, `file:///android_asset/` et `about:` DOIVENT être chargés | P0 | Fait | Un schéma interdit est refusé, y compris via HTTP | `CommandRouter.isAllowed`, `showUrl` lève `InvalidCommand` |
| FR-K-08 | Une page distante NE DOIT PAS pouvoir envoyer de commande via le bridge | P0 | Fait | `TabKiosk.command` sans effet hors page locale | `KioskActivity.isLocalPage` |
| FR-K-09 | L'app DEVRAIT se relancer au démarrage si `launch_on_boot` est vrai | P1 | Fait | Reboot ⇒ dashboard visible | `BootReceiver` |
| FR-K-10 | L'URL courante DEVRAIT être exposée dans l'état | P2 | Fait | `/api/state.url` reflète la page chargée | `KioskRuntime.currentUrl` |
| FR-K-11 | Une liste blanche d'hôtes configurable DEVRAIT restreindre les URL `http(s)` affichées, y compris les liens suivis | P2 | À recetter | Hôte hors liste ⇒ `400`, lien bloqué ; liste vide ⇒ tout autorisé | `UrlPolicy`, `url_whitelist` (FEAT-014) |

## Configuration

| ID | Exigence | Prio | Statut | Critère d'acceptation | Implémentation |
|---|---|---|---|---|---|
| FR-CFG-01 | Les réglages DOIVENT s'ouvrir par 5 taps en ≤ 4 s dans le coin supérieur gauche, puis PIN | P0 | Fait | 5 taps rapides ⇒ dialogue PIN ; 4 taps ⇒ rien | `KioskActivity.onHotspotTap` |
| FR-CFG-02 | Le PIN par défaut DOIT être `1234` et modifiable | P1 | Fait | PIN changé dans le champ **PIN des réglages** ⇒ ancien refusé | `ConfigStore.pin`, `SettingsActivity` |
| FR-CFG-03 | Tous les réglages DOIVENT persister dans les préférences `kiosk` | P0 | Fait | Redémarrage ⇒ réglages conservés | `ConfigStore` |
| FR-CFG-04 | Enregistrer DOIT appliquer luminosité, policies et transports | P1 | Fait | Nouvelle config active sans réinstaller | `SettingsActivity.save` |
| FR-CFG-05 | Un token HTTP DOIT être généré au premier lancement | P0 | Fait | Token de 16 caractères hexadécimaux | `ConfigStore.ensureDefaults` |
| FR-CFG-06 | Le token HTTP NE DOIT PAS pouvoir être vide | P0 | Fait | Token vide ⇒ API refuse tout (sauf `/health`) | `ConfigStore.ensureDefaults`, `SettingsActivity.save`, `HttpApiServer.authorized` |
| FR-CFG-07 | Le port HTTP DOIT être validé dans une plage sûre | P1 | Fait | Port 0 ou 99999 refusé avec message | `ConfigStore.isValidPort`, `SettingsActivity.save` |
| FR-CFG-08 | ~~La playlist DOIT accepter une URL par ligne~~ | P2 | Retiré (FEAT-032) | — | Playlist supprimée en v0.3.1 |
| FR-CFG-09 | L'identifiant appareil DOIT être généré et modifiable | P1 | Fait | `tab-xxxxxx` par défaut, modifiable | `ConfigStore.deviceId` |
| FR-CFG-10 | La configuration DEVRAIT être exportable et importable | P2 | À recetter | Export JSON puis import restaure l'état | `ConfigStore.exportJson`/`importJson`, `GET`/`POST /api/config` |
| FR-CFG-11 | Les réglages NE DOIVENT PAS être accessibles sans PIN | P0 | Fait | PIN faux ⇒ aucun accès | `requestSettings` |

## API HTTP

| ID | Exigence | Prio | Statut | Critère d'acceptation | Implémentation |
|---|---|---|---|---|---|
| FR-HTTP-01 | Le serveur DOIT être activable/désactivable et écouter sur le port configuré | P1 | Fait | Port changé ⇒ écoute sur le nouveau port | `HttpApiServer` |
| FR-HTTP-02 | Toutes les routes sauf `/health` et `/admin` DOIVENT exiger le token | P0 | Fait | Sans token ⇒ 401 ; token vide ⇒ refus | `HttpApiServer.authorized` (fail-closed, temps constant) |
| FR-HTTP-03 | `GET /api/state` DOIT renvoyer le snapshot d'état | P0 | Fait | JSON conforme au schéma | `State.snapshot` |
| FR-HTTP-04 | `GET /api/show?url=` DOIT valider l'URL et répondre 400 si refusée | P1 | Fait | Schéma `ftp://` ⇒ 400, aucun crash | `/api/show` → `CommandRouter.execute` (statut 400/500) |
| FR-HTTP-05 | `POST /api/command` DOIT exécuter une commande JSON | P0 | Fait | Même effet qu'en MQTT | `CommandRouter.dispatch` |
| FR-HTTP-06 | `GET /api/screenshot` DOIT renvoyer un PNG ou 503 | P2 | Fait | Image téléchargée, 503 si UI absente | `screenshot()` |
| FR-HTTP-07 | `GET /health` DOIT être public et sans effet de bord | P1 | Fait | `{"ok":true}` sans token | `serve()` |
| FR-HTTP-08 | `GET /local/<page>` DOIT servir les pages embarquées sans traversal | P1 | Fait | `../../etc` ⇒ 404 | `LocalPages` (liste blanche) |
| FR-HTTP-09 | CORS `OPTIONS` et `Cache-Control: no-store` DOIVENT être présents | P3 | Fait | En-têtes conformes | `cors()` |
| FR-HTTP-10 | Un corps POST > 64 Ko DOIT être refusé (413) | P2 | Fait | Corps 1 Mo ⇒ 413 | `HttpApiServer.command` (`Content-Length`) |
| FR-HTTP-11 | Les erreurs DOIVENT être JSON `{ok:false,error}` | P2 | Fait | Toute erreur applicative est parsable | `json()`, `dispatch` |
| FR-HTTP-12 | Le serveur DOIT rester disponible écran éteint | P1 | Fait | `screenOff` puis `/api/state` répond | service foreground |
| FR-HTTP-13 | Le token DEVRAIT être comparé en temps constant et les requêtes limitées | P2 | À recetter | Pas de mesure de timing exploitable | `MessageDigest.isEqual`, `RateLimiter` (10 échecs/min, `http_rate_limit`) |
| FR-HTTP-14 | HTTPS sur l'API locale | P3 | Abandonné | — | Hors périmètre LAN |
| FR-HTTP-15 | La capture DEVRAIT accepter échelle, format JPEG et qualité | P2 | À recetter | `scale=0.5&format=jpeg` ⇒ image réduite | `screenshot(session)` (FEAT-012) |

## Administration web (FEAT-036, recettée le 2026-12-05)

| ID | Exigence | Prio | Statut | Critère d'acceptation | Implémentation |
|---|---|---|---|---|---|
| FR-ADM-01 | `GET /admin` DOIT servir une page statique sans donnée ni effet | P1 | Fait | Page servie sans token ; aucune donnée de l'appareil dans la réponse | `HttpApiServer.admin`, `assets/admin/index.html` |
| FR-ADM-02 | Le token DOIT être saisi dans la page et envoyé seulement en en-tête `X-Token` | P0 | Fait | Aucune URL de requête ne contient le token ; `401` ⇒ retour à la connexion | `index.html` (`sessionStorage`, `localStorage` si « Se souvenir ») |
| FR-ADM-03 | La page DOIT afficher l'état, les journaux et la capture | P2 | Fait | État rafraîchi toutes les 5 s, journaux et capture à la demande ou en automatique | `/api/state`, `/api/logs`, `/api/screenshot` |
| FR-ADM-04 | La page DOIT piloter l'appareil par les commandes existantes | P1 | Fait | Écran, URL, luminosité, volume, voix, profil, raccourcis, OTA, redémarrage : même effet qu'en HTTP | `/api/command` → `CommandRouter` |
| FR-ADM-05 | La page DOIT modifier les réglages par `/api/config`, sans lire les secrets | P1 | Fait | Seules les clés modifiées sont envoyées ; valeur invalide ⇒ message, rien modifié ; secrets en écriture seule | `/api/config?defaults=1`, `POST /api/config` |
| FR-ADM-06 | La page NE DOIT pas pouvoir exécuter de contenu reçu ni être intégrée | P0 | Fait | CSP `default-src 'none'`, `frame-ancestors 'none'` ; données insérées en texte | en-têtes de `admin()`, `textContent` |

## MQTT

| ID | Exigence | Prio | Statut | Critère d'acceptation | Implémentation |
|---|---|---|---|---|---|
| FR-MQTT-01 | L'app DOIT se connecter en client sortant avec URI, utilisateur et mot de passe | P0 | Fait | Connexion acceptée par Mosquitto | `MqttManager.start` |
| FR-MQTT-02 | L'app DOIT s'abonner à `<base>/cmd` en QoS 1 | P0 | Fait | `mosquitto_pub` déclenche l'action | `connectComplete` |
| FR-MQTT-03 | L'état DOIT être publié en QoS 1 **retenu** sur `<base>/state` | P0 | Fait | Nouvel abonné reçoit l'état immédiatement | `publishState` |
| FR-MQTT-04 | Le LWT DOIT publier `offline` retenu sur `<base>/state` | P1 | Fait | Coupure brutale ⇒ `offline` | `setWill` |
| FR-MQTT-05 | Chaque commande DOIT produire un événement `ack` ou `error` non retenu | P2 | Fait | `<base>/event` reçoit un JSON horodaté | `publishEvent` |
| FR-MQTT-06 | La reconnexion DOIT être automatique et réabonner `cmd` | P1 | Fait | Broker relancé ⇒ commandes reçues | `isAutomaticReconnect`, `connectComplete` |
| FR-MQTT-07 | Le topic de base DOIT être personnalisable, défaut `tabkiosk/<deviceId>` | P1 | Fait | `mqtt_base` respecté | `ConfigStore.baseTopic` |
| FR-MQTT-08 | TLS DOIT être possible via `ssl://` avec validation standard | P2 | À recetter | Broker TLS public ⇒ connecté | Paho ; CA et certificat client : `MqttTls` (FEAT-018) |
| FR-MQTT-09 | L'état DOIT être publié à la connexion, après commande et toutes les 30 s | P1 | Fait | Heartbeat observable | `KioskService.heartbeat` |
| FR-MQTT-10 | Un payload invalide NE DOIT PAS déconnecter le client | P1 | Fait | JSON cassé ⇒ `error`, connexion intacte | `messageArrived` |
| FR-MQTT-11 | La découverte Home Assistant DEVRAIT être publiée | P2 | À recetter | Entités auto-découvertes | `HaDiscovery`, option `ha_discovery` |

## Commandes

| ID | Exigence | Prio | Statut | Critère d'acceptation | Implémentation |
|---|---|---|---|---|---|
| FR-CMD-01 | Toutes les commandes DOIVENT passer par un routeur unique | P0 | Fait | Même effet HTTP, MQTT et bridge | `CommandRouter` |
| FR-CMD-02 | L'enveloppe DOIT être `{cmd}` et la réponse `{ok}` ou `{ok:false,error}` | P0 | Fait | Réponses conformes | `dispatch` |
| FR-CMD-03 | Les paramètres DOIVENT être validés avant toute action | P1 | Fait | URL, bornes, page refusés si invalides | `CommandRouter.InvalidCommand` |
| FR-CMD-04 | `js` NE DOIT s'exécuter que si `allow_js` est vrai | P0 | Fait | Option off ⇒ erreur explicite | `dispatch` |
| FR-CMD-05 | `screenOff` DOIT exiger l'admin, sinon baisser la luminosité | P1 | Fait | Sans admin ⇒ écran non éteint, luminosité mini | `ScreenControl.off` |
| FR-CMD-06 | `speak` DEVRAIT parler en français si la voix est disponible | P2 | Fait | Message prononcé, pas de crash si voix absente | `Speaker` (moteur unique) |
| FR-CMD-07 | Une commande inconnue DOIT renvoyer une erreur explicite | P1 | Fait | `{"cmd":"foo"}` ⇒ `unknown command` | `dispatch` |
| FR-CMD-08 | Toutes les commandes DOIVENT être documentées | P1 | Fait | `docs/reference/commandes.md` à jour | doc |
| FR-CMD-09 | `restart` DOIT relancer l'activité sans perdre la configuration | P2 | Fait | Page de démarrage rechargée | `dispatch` |
| FR-CMD-10 | `showPage` DOIT refuser une page inconnue | P1 | Fait | Page inconnue ⇒ 400, pas de page hors ligne | `LocalPages.normalize` |
| FR-CMD-11 | Une commande `exitKiosk` protégée par PIN DEVRAIT exister | P1 | Fait | Sortie de lock task après PIN | `exitKiosk`/`enterKiosk`, `KioskActivity.exitKiosk` |

### Matrice des commandes

| Famille | Commandes | Statut |
|---|---|---|
| État | `ping` | Fait |
| Affichage | `showUrl`, `showPage`, `home`, `reload`, `back`, `forward` | Fait (validation partielle) |
| Écran | `screenOn`, `wake`, `screenOff`, `sleep`, `brightness` | Fait |
| Raccourcis | `shortcut`, `setShortcut` | À recetter (FEAT-031, FEAT-033) |
| Profils | `profile`, `setProfile`, `deleteProfile` | À recetter (FEAT-034) |
| ~~Playlist~~ | ~~`playlist`, `playlistStart`, `playlistStop`, `next`, `prev`~~ | Retiré (FEAT-032) : `400 unknown command` |
| Audio | `speak`, `beep` | Fait (TTS fragile) |
| Administration | `openSettings`, `restart` | Fait |
| Injection | `js` | Fait (désactivé par défaut) |
| Voix | `voice` | Fait |
| Minuteurs | `timer` (`start`, `pause`, `resume`, `stop`) | Fait |

## Écran et énergie

| ID | Exigence | Prio | Statut | Critère d'acceptation | Implémentation |
|---|---|---|---|---|---|
| FR-SCR-01 | L'écran DOIT rester allumé si `keep_awake` est vrai | P0 | Fait | Aucune veille pendant 10 min | `FLAG_KEEP_SCREEN_ON` |
| FR-SCR-02 | La luminosité DOIT être réglable de 1 à 255 et mémorisée | P1 | Fait | Valeur appliquée après redémarrage | `applyBrightness` |
| FR-SCR-03 | `screenOff` DOIT utiliser `lockNow()` si admin actif | P1 | Fait | Écran verrouillé immédiatement | `ScreenControl.off` |
| FR-SCR-04 | `screenOn` DOIT rallumer et ramener l'activité au premier plan | P1 | Fait | Écran allumé, dashboard visible | `ScreenControl.on` |
| FR-SCR-05 | Le device owner DEVRAIT maintenir l'écran allumé sur secteur | P2 | Fait | `STAY_ON_WHILE_PLUGGED_IN` appliqué | `KioskDeviceAdmin` |
| FR-SCR-06 | L'état écran DEVRAIT refléter l'état système réel | P2 | Fait | Bouton power ⇒ état change au heartbeat | `ScreenControl.isInteractive`, `screenReceiver` |
| FR-SCR-07 | Aucun wake lock ne DOIT rester acquis | P0 | Fait | Aucun `WAKE_LOCK` après 15 s | timeout 15 s |
| FR-SCR-08 | Une veille programmable DEVRAIT exister | P2 | À recetter | Écran éteint selon plage horaire | `SleepSchedule` (plage + inactivité) |
| FR-SCR-09 | Le volume DEVRAIT être pilotable | P2 | À recetter | Commandes volume/mute | `volume`, `mute`, `unmute` (`Volume`) |

## Raccourcis (barre de gauche)

Remplace la playlist depuis la v0.3.1 (FEAT-031, FEAT-032).

| ID | Exigence | Prio | Statut | Critère d'acceptation | Implémentation |
|---|---|---|---|---|---|
| FR-SC-01 | L'app DOIT afficher à gauche un bouton par raccourci configuré, 5 au plus, dans l'ordre des emplacements | P2 | À recetter | 2 emplacements remplis (1 et 4) ⇒ 2 boutons, sans trou | `ShortcutBar`, `ConfigStore.shortcuts` |
| FR-SC-02 | Un emplacement sans URL NE DOIT PAS afficher de bouton ; sans aucun raccourci, la barre DOIT être masquée | P2 | À recetter | Aucune URL ⇒ WebView plein écran | `ShortcutBar.bind` (`GONE`) |
| FR-SC-03 | Les URL et libellés (≤ 24 car.) DOIVENT être réglables dans l'écran de réglages | P2 | À recetter | Modifiés, enregistrés, barre à jour au retour | `SettingsActivity`, `shortcut_<n>_url`/`_label` |
| FR-SC-04 | Une URL de raccourci DOIT respecter `UrlPolicy` (schéma + liste blanche) | P1 | À recetter | URL hors liste ⇒ champ signalé, rien enregistré | `SettingsActivity.save`, `CommandRouter.showUrl` |
| FR-SC-05 | Chaque bouton DEVRAIT afficher le favicon du site, sinon une lettre | P2 | À recetter | Icône HA visible ; site sans icône ⇒ pastille lettre | `FaviconCache`, `Shortcuts.parseIconHref`, `onReceivedIcon` |
| FR-SC-06 | La récupération des icônes NE DOIT PAS bloquer le thread principal ni passer par un service tiers | P1 | À recetter | Site injoignable ⇒ UI fluide, lettre affichée | `FaviconCache` (thread unique, cache disque 7 j) |
| FR-SC-07 | Un raccourci DOIT être déclenchable à distance (`shortcut`, HTTP/MQTT/HA) | P2 | À recetter | `index 2` ⇒ page affichée ; emplacement vide ⇒ `400` | `CommandRouter`, `HaDiscovery` |
| FR-SC-08 | Le bouton de la page affichée DEVRAIT être surligné | P3 | À recetter | Navigation ⇒ surlignage suit | `ShortcutBar.setActive` |
| FR-SC-09 | Les raccourcis configurés DOIVENT être exposés dans l'état | P2 | À recetter | `state.shortcuts` liste index, libellé, URL | `State.snapshot` |
| FR-SC-10 | URL et libellé des 5 emplacements DEVRAIENT être modifiables à distance (`setShortcut`, entités texte HA), avec les mêmes règles que les réglages | P2 | À recetter | Champ HA modifié ⇒ barre à jour sans reconnexion MQTT ; URL hors liste ⇒ refus, valeur précédente conservée | `CommandRouter`, `Shortcuts.validate`, `HaDiscovery.shortcutSettings`, `MqttManager.republishDiscovery` (FEAT-033) |

## Profils de navigation

Ajoutés en v0.3.2 (FEAT-034). Un profil isole les données de navigation ; tous les autres
réglages restent communs.

| ID | Exigence | Prio | Statut | Critère d'acceptation | Implémentation |
|---|---|---|---|---|---|
| FR-PRF-01 | Chaque profil DOIT avoir ses propres cookies, localStorage et IndexedDB | P1 | À recetter | Connecté à un site dans « Alice » ⇒ déconnecté dans « Bob », toujours connecté au retour dans « Alice » | `Profiles.swapDataDir`, `ProfileManager.applyPending` |
| FR-PRF-02 | Un profil « Commun » (index 0) DOIT toujours exister, sans PIN, non supprimable ; il hérite des données d'avant la v0.3.2 | P1 | À recetter | Mise à jour ⇒ sessions existantes conservées ; `deleteProfile index 0` ⇒ `400` | `ConfigStore.profiles`, `CommandRouter` |
| FR-PRF-03 | Jusqu'à 5 profils DOIVENT pouvoir être créés, renommés et supprimés dans les réglages et par commande (`setProfile`, `deleteProfile`) avec les mêmes règles | P2 | À recetter | Nom > 16 car., doublon ou « Commun » ⇒ refus | `Profiles.validateName`, `ProfileManager.validate`/`save`, `SettingsActivity` |
| FR-PRF-04 | Un profil PEUT être protégé par un PIN de 4 chiffres, stocké haché, jamais journalisé ni exposé | P1 | À recetter | PIN faux ⇒ pas de bascule ; 5 échecs ⇒ attente 30 s ; aucun PIN dans `/api/logs`, `state`, export sans `secrets=1` | `Profiles.hashPin`/`verifyPin`, `KioskActivity.askProfilePin` |
| FR-PRF-05 | Un bouton en bas de la barre de gauche DOIT permettre de changer de profil ; il n'apparaît que s'il existe un profil en plus de « Commun » | P2 | À recetter | Bouton affiche le profil actif ; liste, PIN si besoin, bascule | `ShortcutBar.addProfileButton`, `KioskActivity.pickProfile` |
| FR-PRF-06 | Le changement de profil DOIT redémarrer l'app, conserver le lock task et revenir sur la page de démarrage | P1 | À recetter | Bascule ≤ 5 s, lock task actif après, pas de lanceur visible | `ProfileManager.switchTo` |
| FR-PRF-07 | Supprimer un profil DOIT effacer ses données ; supprimer le profil actif DOIT basculer sur « Commun » | P1 | À recetter | `profiles/<n>` absent après suppression | `ProfileManager.save`, `Profiles.swapDataDir(keep)` |
| FR-PRF-08 | Le profil actif DOIT être pilotable à distance (`profile`, sans PIN), exposé dans l'état (`profile`, `profiles`) et dans HA (`select/profile`) | P2 | À recetter | `{"cmd":"profile","name":"Bob"}` ⇒ bascule ; sélection HA ⇒ bascule ; nom inconnu ⇒ `400` | `CommandRouter`, `State`, `HaDiscovery.profileSelect` |

### Playlist (retirée en v0.3.1)

FR-PL-01 à FR-PL-08 sont **retirées** (FEAT-032) : la rotation automatique d'URLs n'existe plus.
Les identifiants ne sont pas réattribués.

## Kiosque et device owner

| ID | Exigence | Prio | Statut | Critère d'acceptation | Implémentation |
|---|---|---|---|---|---|
| FR-LOCK-01 | L'app DOIT détecter device owner et admin actif | P1 | Fait | Statut affiché dans les réglages | `KioskDeviceAdmin` |
| FR-LOCK-02 | Le lock task DOIT s'activer si `kiosk_lock` et device owner | P0 | Fait | HOME/RECENT inopérants | `startLockTask` |
| FR-LOCK-03 | HOME DOIT pointer sur TabKiosk | P1 | Fait | Bouton HOME ⇒ app | `addPersistentPreferredActivity` |
| FR-LOCK-04 | La barre d'état DOIT être désactivée | P1 | Fait | Aucune notification visible | `setStatusBarDisabled` |
| FR-LOCK-05 | Le keyguard DOIT être désactivé | P1 | Fait | Pas de cadenas après veille | `setKeyguardDisabled` |
| FR-LOCK-06 | Les features lock task DOIVENT être limitées quand l'API le permet | P2 | Fait | API 28+ : 0 feature ; API 27 : garde | `SDK_INT >= 28` |
| FR-LOCK-07 | L'app DOIT se relancer au boot | P1 | Fait | Reboot ⇒ dashboard | `BootReceiver` |
| FR-LOCK-08 | Un watchdog DOIT relancer le service | P1 | Fait | Service tué ⇒ relancé ≤ 5 min | `Watchdog` |
| FR-LOCK-09 | Une sortie de kiosque protégée par PIN DEVRAIT exister | P1 | Fait | `stopLockTask` après PIN | Dialogue PIN, `exitKiosk`, `stopLockTask` |
| FR-LOCK-10 | La désinstallation DEVRAIT pouvoir être bloquée | P2 | À recetter | `setUninstallBlocked` | `block_uninstall`, `setUninstallBlocked` |
| FR-LOCK-11 | Un redémarrage distant DEVRAIT être possible en device owner | P2 | À recetter | Commande `reboot` | Commande `reboot`, `dpm.reboot` |
| FR-LOCK-12 | Le device owner NE DOIT PAS être retiré silencieusement | P0 | Fait | Aucun appel à `clearDeviceOwnerApp` | — |

## Démarrage et supervision

| ID | Exigence | Prio | Statut | Critère d'acceptation | Implémentation |
|---|---|---|---|---|---|
| FR-SYS-01 | Le service DOIT être foreground et `START_STICKY` | P0 | Fait | Notification minimale, survit en arrière-plan | `KioskService` |
| FR-SYS-02 | Les transports DOIVENT démarrer selon la configuration | P1 | Fait | HTTP/MQTT activés ⇒ disponibles | `applyConfig` |
| FR-SYS-03 | L'état DOIT être publié toutes les 30 s | P2 | Fait | Heartbeat observable | `heartbeat` |
| FR-SYS-04 | La dernière erreur DOIT être exposée | P2 | Fait | `lastError` non vide après échec | `KioskRuntime` |
| FR-SYS-05 | Les journaux DEVRAIENT être consultables à distance | P1 | Fait | `/api/logs` avec anneau mémoire | `KioskLog`, `GET /api/logs` |
| FR-SYS-06 | Le watchdog DEVRAIT aussi vérifier l'activité au premier plan | P1 | Fait | Activité détruite ⇒ relancée | `WatchdogReceiver` (si `launch_on_boot`) |
| FR-SYS-07 | L'uptime device et l'uptime app DOIVENT être distingués | P2 | Fait | Deux champs explicites | `State` : `uptime`, `appUptime` |
| FR-SYS-08 | Le démarrage des transports DEVRAIT être idempotent | P1 | Fait | Ouvrir les réglages ne coupe pas MQTT | `KioskService.ensureTransports` (empreinte) |
| FR-SYS-09 | L'APK DEVRAIT pouvoir être mis à jour par HTTP/MQTT sans perdre le device owner | P2 | À recetter (nominal validé 2026-12-05, refus restants) | APK même signature ⇒ installé, app relancée ; autre signature ⇒ refus | `Updater`, commande `update` (FEAT-015) |
| FR-SYS-10 | L'app DEVRAIT lire un manifeste de mise à jour (`ota_manifest_url`) au démarrage du service, toutes les `ota_check_hours` heures et sur commande `checkUpdate`, et exposer la dernière version disponible dans l'état | P2 | Abandonné | Manifeste 0.3.4 publié puis `checkUpdate` ⇒ `latestVersion:"0.3.4"`, `updateAvailable:true` ; manifeste injoignable ou invalide ⇒ `lastError` renseigné, dernière version connue conservée, aucune installation | Remplacée par la lecture de la dernière GitHub Release dans HA ([package HA](../docs/how-to/mettre-a-jour-depuis-home-assistant.md)) |
| FR-SYS-11 | `update` sans `url` DEVRAIT installer la version annoncée par le manifeste, avec les mêmes contrôles que FR-SYS-09 et un `sha256` obligatoire | P2 | Abandonné | `{"cmd":"update"}` ⇒ version du manifeste installée ; aucune version plus récente connue ⇒ `400 no update available` | Remplacée : HA compose `update {url, sha256}` ([package HA](../docs/how-to/mettre-a-jour-depuis-home-assistant.md)) |
| FR-SYS-12 | Une entité Home Assistant `update` DEVRAIT afficher la version installée et la version disponible, les notes et la progression, et lancer l'installation | P2 | À recetter | Carte « Mise à jour disponible » dans HA ; **Installer** ⇒ OTA ; après redémarrage, l'entité indique la nouvelle version et plus de mise à jour | Entité MQTT `update` déclarée dans HA, sans code dans l'app ([package HA](../docs/how-to/mettre-a-jour-depuis-home-assistant.md)) |
| FR-SYS-13 | L'app NE DOIT PAS installer d'elle-même une version détectée : l'installation reste déclenchée par une personne (HA, HTTP ou MQTT) | P1 | À recetter | Manifeste plus récent publié, 24 h sans action ⇒ version installée inchangée | L'app n'a aucune vérification périodique ; HA n'envoie `update` que sur **Installer** ([package HA](../docs/how-to/mettre-a-jour-depuis-home-assistant.md)) |

## Pages locales et bridge

| ID | Exigence | Prio | Statut | Critère d'acceptation | Implémentation |
|---|---|---|---|---|---|
| FR-LOC-01 | Quatre pages DOIVENT être embarquées : statut, veille, hors ligne, alerte | P1 | Fait | Chaque page s'affiche hors réseau | `assets/local/` |
| FR-LOC-02 | `showPage` DOIT accepter un nom avec ou sans `.html` | P2 | Fait | `page=status` et `page=status.html` | `KioskActivity.showLocal` |
| FR-LOC-03 | Une alerte paramétrée DOIT être affichable | P2 | Fait | `title` et `msg` visibles | `alert.html` + `showUrl` |
| FR-LOC-04 | Le bridge DOIT exposer `state`, `version`, `isKiosk`, `openSettings`, `command` | P2 | Fait | Méthodes appelables depuis une page locale | `KioskActivity.Bridge` |
| FR-LOC-05 | Le bridge NE DOIT autoriser les commandes que sur une page locale | P0 | Fait | Page distante ⇒ aucun effet | `isLocalPage` |
| FR-LOC-06 | `openSettings` DOIT s'exécuter sur le thread UI | P0 | Fait | Pas de crash d'appel | `runOnUiThread` |
| FR-LOC-07 | Les pages DOIVENT être accessibles via `/local/` | P3 | Fait | `GET /local/status` | `HttpApiServer.local` |
| FR-LOC-08 | `showPage` DEVRAIT accepter des paramètres (titre, message) | P2 | À recetter | `page=alert&title=…&msg=…` | `LocalPages.PARAMS`, `showPage` `title`/`msg`/`reason` |
| FR-LOC-09 | Les pages DEVRAIENT être thémables ou traduisibles | P3 | Planifié | Thème clair/sombre, FR/EN | FEAT-024 |

## Voix (v0.4.0, recettée le 2026-12-05)

Décision (2026-12-05) : **Vosk seul** (pas de Porcupine : clé et licence en ligne), mot-clé
« hey jarvis » présent dans le vocabulaire du modèle français.

| ID | Exigence | Prio | Statut | Critère d'acceptation | Implémentation |
|---|---|---|---|---|---|
| FR-VOI-01 | La détection du mot-clé DOIT être locale | P2 | Fait | Aucun audio sortant pour le réveil ; « Hey Jarvis » détecté | `Voice` (Vosk, grammaire « hey jarvis » + `[unk]`) |
| FR-VOI-02 | La reconnaissance DOIT être locale (Vosk FR) et à grammaire fermée | P2 | Fait | Phrases hors grammaire rejetées ; texte exact « mot-clé + phrase » exigé | `VoiceGrammar.decide` (tests JVM) |
| FR-VOI-03 | Un indicateur DOIT signaler l'écoute active | P0* | Fait | Point visible tant que le micro est ouvert, rouge pendant la fenêtre de commande | `KioskActivity.showVoiceIndicator` |
| FR-VOI-04 | Le texte reconnu DOIT être publié sur `<base>/event` | P2 | Fait | Événement `voice` horodaté (`wake`, `command`, `rejected`) | `Voice.onCommand`, `KioskService.event` |
| FR-VOI-05 | Les commandes vocales DOIVENT passer par `CommandRouter` | P1 | Fait | Mêmes règles que HTTP/MQTT | `CommandRouter.execute` |
| FR-VOI-06 | La voix DOIT être désactivée par défaut | P0* | Fait | Option off au premier lancement ; `voice false` ferme le micro aussitôt | `voice_enabled`, commande `voice` |
| FR-VOI-07 | Aucun enregistrement audio NE DOIT être persisté | P0* | Fait | Fichiers audio absents du sandbox | blocs de 100 ms en mémoire (`Voice.listen`) |
| FR-VOI-08 | Le modèle DOIT être téléchargé à la demande et vérifié par SHA-256 | P1 | Fait | Empreinte fausse ⇒ `error`, rien installé ; APK sans modèle | `VoiceModel` |
| FR-VOI-09 | Un mot-clé entendu avec une confiance sous le seuil NE DOIT produire aucune réaction | P1 | Fait | « Hier soir, Jarvis et moi… » ⇒ ni événement ni réponse | `VoiceGrammar.decide` (tests JVM) |
| FR-VOI-10 | Les réponses parlées DEVRAIENT varier : au moins 10 formules par action, sans répéter les 3 dernières | P3 | À recetter | 5 « Hey Jarvis, … » de suite ⇒ 5 réponses différentes ; durée toujours prononcée pour un minuteur | `Replies` (tests JVM), FEAT-038 |

\* P0 dès que la fonctionnalité voix est activée ; sans objet tant que la voix n'existe pas.

## Minuteurs (FEAT-037, recettés le 2026-12-05)

| ID | Exigence | Prio | Statut | Critère d'acceptation | Implémentation |
|---|---|---|---|---|---|
| FR-TIM-01 | Un minuteur DOIT pouvoir être lancé à la voix, sans réseau | P2 | Fait | « Hey Jarvis, minuteur cinq minutes » ⇒ carte `5 min` ; durées de la grammaire intégrée | `TimerGrammar` (tests JVM), `voice_timers` |
| FR-TIM-02 | Les minuteurs DOIVENT s'afficher en surimpression de la page, quelle qu'elle soit | P2 | Fait | Carte en haut à droite, décompte à la seconde, au-dessus du WebView | `TimerOverlay` |
| FR-TIM-03 | Un minuteur DOIT pouvoir être mis en pause, repris et arrêté, à la voix et au toucher | P2 | Fait | Pause ⇒ décompte figé ; reprise ⇒ même temps restant ; arrêt ⇒ carte retirée | `TimerBook` (tests JVM), boutons de carte |
| FR-TIM-04 | Les minuteurs DOIVENT passer par `CommandRouter` | P1 | Fait | Commande `timer` identique en voix, HTTP, MQTT et au toucher | `CommandRouter.timer` |
| FR-TIM-05 | L'échéance DOIT être signalée même écran éteint | P1 | Fait | Écran éteint ⇒ réveil, phrase, bips ; « stop » ou toucher ⇒ silence ; 2 min sans réponse ⇒ retiré | alarme exacte `TimerAlarmReceiver`, wake lock partiel |
| FR-TIM-06 | Les minuteurs DEVRAIENT survivre à un redémarrage de l'app | P2 | Fait | Bascule de profil ⇒ minuteur toujours affiché, même échéance | fichier de préférences `timers` (`commit`) |
| FR-TIM-07 | L'état et les transitions DOIVENT être publiés | P2 | Fait | Champ d'état `timers` ; événement `timer` (`started`…`expired`) | `Timers.snapshot`, `KioskService.event` |
