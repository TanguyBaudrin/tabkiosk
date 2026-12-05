# Explication — Architecture

TabKiosk est volontairement petit : une activité WebView, un service foreground, deux transports
et un routeur de commandes unique. Cette page décrit les composants et les flux réels du code.

## Vue d'ensemble

```
                    ┌──────────────────── KioskActivity (UI thread) ───────────────────┐
                    │  ShortcutBar (≤ 5 boutons + profil) │ WebView ── bridge JS       │
                    │  mode immersif · keep-awake · luminosité · lock task             │
                    └───────────────▲───────────────────────────────┬─────────────────┘
                                    │ UiHolder.ui                    │ loadUrl / JS / capture
                                    │                                │
   HTTP (LAN) ──► HttpApiServer ──► CommandRouter ◄── MqttManager ◄── MQTT (broker)
   NanoHTTPD       (thread pool)     (main thread)     (thread Paho)
                                        │
                                        ├─ ScreenControl (wake lock / dpm.lockNow)
                                        ├─ Speaker (TTS, bip)
   micro ──► Voice (thread voix, Vosk) ─────────┤  phrase reconnue ⇒ commande + événement `voice`
                                        └─ ConfigStore / State / Sys

   KioskService (foreground) ── héberge HttpApiServer + MqttManager, heartbeat 30 s
   BootReceiver / Watchdog ─── relancent le service et l'activité
```

## Paquets

| Paquet | Rôle | Classes |
|---|---|---|
| `com.tanguy.tabkiosk` | point d'entrée | `KioskApp` (appelle `ProfileManager.applyPending` en premier) |
| `core` | logique indépendante de l'UI | `ConfigStore`, `KioskRuntime`, `KioskUi`, `UiHolder`, `CommandRouter`, `State`, `Shortcuts`, `Profiles`, `ProfileManager`, `ScreenControl`, `Speaker`, `Sys`, `AppContext`, `Voice`, `VoiceGrammar`, `VoiceModel` |
| `net` | transports | `HttpApiServer`, `MqttManager` |
| `service` | cycle de vie long | `KioskService` |
| `admin` | device admin / owner | `KioskDeviceAdmin` |
| `boot` | démarrage et surveillance | `BootReceiver`, `Watchdog`, `WatchdogReceiver` |
| `ui` | écrans | `KioskActivity`, `SettingsActivity`, `ShortcutBar`, `FaviconCache` |

## Barre de raccourcis

- `KioskActivity` place un `LinearLayout` horizontal `[ShortcutBar | WebView]` dans un
  `FrameLayout` ; le hotspot des réglages (5 taps, 56 dp en haut à gauche) reste au-dessus. Les
  boutons sont centrés verticalement : ils ne passent jamais sous le hotspot.
- `ShortcutBar.bind(config.shortcuts)` est appelé à `onCreate` et à chaque `onResume` (retour des
  réglages) ; la barre est `GONE` sans raccourci.
- Un appui passe par `CommandRouter.execute({"cmd":"shortcut","index":n})` : même chemin, même
  validation que la commande distante.
- `setShortcut` (HTTP, MQTT, entités texte HA) et l'écran de réglages valident par la même
  fonction pure `Shortcuts.validate`, puis `KioskUi.refreshShortcuts()` redessine la barre et
  `KioskService.discoveryChanged()` → `MqttManager.republishDiscovery()` republie les entités HA
  sur la session ouverte (thread de cycle de vie MQTT, sans reconnexion).
- `FaviconCache` télécharge les icônes sur un thread unique, les met en cache disque
  (`cacheDir/favicons`) et rend la main au thread principal ; `onReceivedIcon` du WebView complète
  le cache pour les sites visités.
- Choix d'une récupération directe plutôt qu'un service tiers : les tableaux de bord sont souvent
  sur le LAN (invisibles d'Internet) et l'app ne divulgue pas les hôtes consultés.

## Flux d'une commande HTTP

1. `HttpApiServer.serve()` reçoit la requête sur un thread NanoHTTPD.
2. Vérification du token (`X-Token` ou `?token=`), sauf `/health` ; fail-closed si le token
   configuré est vide.
3. Routage vers `/api/command`, `/api/show`, `/api/state`, `/api/logs`, `/api/screenshot`, `/local/…`.
4. Les commandes sont re-postées sur le **thread principal** via `dispatchOnMain`, puis exécutées
   par `CommandRouter.execute`, qui renvoie la réponse JSON **et** le statut HTTP (`200`, `400`
   validation, `500` exception) : le WebView n'accepte d'appels que sur son thread.
5. `CommandRouter` appelle `UiHolder.ui` (l'activité courante) ou, à défaut, lance l'activité
   avec `EXTRA_URL`.
6. La réponse JSON est renvoyée au client ; l'état MQTT est republié.

## Flux d'une commande MQTT

1. `MqttManager` reçoit le message sur le thread Paho.
2. Le payload est posté sur le thread principal (`Handler(Looper.getMainLooper())`).
3. `CommandRouter.execute` s'exécute, puis un événement `ack`/`error` est publié sur `<base>/event`.
   Un JSON invalide produit directement un événement `error`.
4. `KioskService.publishNow()` republie l'état retenu.

## Flux d'état

- `KioskService` démarre un heartbeat de 30 s sur le thread principal.
- `State.snapshot(context)` agrège : configuration, `KioskRuntime`, batterie, IP, version WebView,
  version de l'app, dernière erreur, uptime.
- `MqttManager.publishState` publie en QoS 1 retenu sur `<base>/state`.
- `KioskService` écoute aussi `SCREEN_ON`/`SCREEN_OFF` et republie l'état aussitôt.
- Le Last Will (`{"state":"offline"}`) couvre les coupures brutales.

## Cycle de vie

- `KioskActivity` est `singleTask`, `sensorLandscape`, et gère elle-même les changements de
  configuration (`configChanges`) : pas de recréation de WebView à la rotation.
- Elle s'enregistre dans `UiHolder` à `onCreate`/`onResume`, s'en retire à `onDestroy`.
- `KioskService` est `START_STICKY` et tourne en foreground : il survit à la mise en arrière-plan.
- `KioskService.start()` est idempotent : les transports ne redémarrent que si leur configuration
  (empreinte : HTTP activé/port, MQTT activé/URI/identifiants/topic, identifiant appareil) a
  changé, ou si le serveur HTTP est mort. Ouvrir les réglages ne coupe donc ni HTTP ni MQTT.
- L'arrêt et le démarrage MQTT passent par un thread dédié, dans l'ordre : le thread principal
  n'attend jamais le broker.
- `BootReceiver` démarre le service, planifie le watchdog et lance l'activité si `launch_on_boot`.
- `WatchdogReceiver` vérifie toutes les 5 minutes que `KioskService.instance` existe, et relance
  l'activité si `UiHolder.ui` est vide et `launch_on_boot` actif.
- `KioskLog` garde les 200 dernières lignes de journal en mémoire (`/api/logs`).

## Modules ajoutés en v0.3.0

| Module | Rôle |
|---|---|
| `core/UrlPolicy` | Schémas autorisés + liste blanche d'hôtes ; utilisé par le routeur et `shouldOverrideUrlLoading` |
| `core/Updater` + `UpdateStatusReceiver` | OTA : téléchargement sur un thread dédié, contrôles de signature, `PackageInstaller` |
| `core/Volume` | Volume et coupure par flux audio |
| `core/SleepSchedule` | Veille par plage horaire et par inactivité, évaluée au heartbeat |
| `net/RateLimiter` | Fenêtres d'une minute par IP (échecs d'auth, requêtes) |
| `net/MqttTls` | `SSLSocketFactory` à partir d'une CA et d'un certificat client PEM |
| `net/HaDiscovery` | Configurations de découverte Home Assistant, publiées par `MqttManager` à la connexion |
| `ConfigStore.exportJson` / `importJson` | Export/import validé tout ou rien (`/api/config`) |

## Profils de navigation

Objectif : des cookies et sessions séparés par personne, tout le reste commun.

- **Pourquoi un redémarrage.** Sur Android 8.1, un processus n'a qu'un dossier de données WebView
  (`app_webview`) et Chromium le garde ouvert jusqu'à la mort du processus. Les API d'isolation
  (`WebView.setDataDirectorySuffix`, API 28 ; `ProfileStore` d'androidx.webkit) sont
  indisponibles ou exclues (pas d'AndroidX). Copier les cookies via `CookieManager` perdrait leurs
  attributs (expiration, `HttpOnly`, `SameSite`) et ignorerait le localStorage.
- **Bascule** (`ProfileManager.switchTo`, thread principal) : `CookieManager.flush()`,
  `active_profile` écrit en `commit()`, événement MQTT `profile`, relance de `KioskActivity`
  programmée par `AlarmManager` (~1,2 s), puis `Process.killProcess` (~0,8 s, le temps que la
  réponse HTTP/MQTT parte).
- **Échange des dossiers** (`ProfileManager.applyPending`, tout premier appel de
  `KioskApp.onCreate`, avant toute création de WebView) : `Profiles.swapDataDir` range
  `app_webview` dans `profiles/<ancien>/`, ramène `profiles/<nouveau>/app_webview`, puis écrit le
  marqueur `profiles/live`. Renommages atomiques (même système de fichiers), marqueur écrit en
  dernier ; un profil supprimé voit son dossier effacé au lieu d'être rangé. Le cache HTTP WebView
  est vidé à chaque échange.
- **Au redémarrage**, l'activité réapplique le lock task (`applyKioskLock`), le service revient
  (`START_STICKY` / démarrage par l'activité). L'app étant aussi l'écran d'accueil (HOME), le
  système la relance même si l'alarme échouait.
- Validation commune réglages / `setProfile` (`Profiles.validateName`, `isValidPin`) ; PIN haché
  SHA-256 salé (`Profiles.hashPin`), jamais journalisé ni renvoyé.

## Voix (v0.4.0)

- `Voice.sync` (thread principal) est appelé au démarrage du service, à chaque `start()`
  (enregistrement des réglages, import), au heartbeat et par la commande `voice`. Il compare une
  empreinte (mot-clé, grammaire, seuil, modèle) et ne relance l'écoute que si elle a changé ;
  une erreur est retentée au plus toutes les 5 minutes.
- Un thread `tabkiosk-voice` unique : téléchargement et décompression du modèle (`VoiceModel`)
  si besoin, chargement de `Model`, deux `Recognizer` à grammaire (mot-clé, puis commande
  pendant 6 s), boucle `AudioRecord` 16 kHz par blocs de 100 ms. Un nouveau thread attend la fin
  du précédent : jamais deux lecteurs du micro ni deux écritures du modèle.
- Les décisions (`VoiceGrammar.decide`) sont pures et testées sur la JVM. Les résultats repassent
  sur le thread principal : `CommandRouter.execute` pour une phrase avec commande, événement MQTT
  `voice`, `KioskUi.showVoiceIndicator` pour le point d'écoute.
- Le vocabulaire du modèle est extrait une fois à l'installation (`vocab.txt`, table de symboles
  de `graph/Gr.fst`) pour signaler les mots de la grammaire que le modèle ne connaît pas.

## Minuteurs (FEAT-037)

- Une seule commande `timer` (`start`, `pause`, `resume`, `stop`), passée par `CommandRouter`
  quelle que soit l'origine : phrase vocale, HTTP, MQTT, boutons de la carte à l'écran.
- La voix ne connaît pas de « nombre » : `TimerGrammar` génère ~320 phrases (« minuteur cinq
  minutes »…), chacune avec sa commande, et `Voice` les ajoute après celles de l'utilisateur
  (`VoiceGrammar.merge`). Une phrase intégrée n'est donc qu'une ligne de grammaire de plus :
  mêmes règles de confiance, même routeur.
- `TimerBook` (pur, testé JVM) tient les minuteurs et leurs transitions sur une horloge
  monotone fournie par l'appelant. `Timers` (thread principal) l'habille : persistance dans un
  fichier de préférences à part (`timers`, en heure murale, jamais exporté), événements MQTT
  `timer`, `KioskUi.refreshTimers`, et une copie immuable pour `State.snapshot` appelé depuis
  les threads HTTP/MQTT.
- Échéance programmée deux fois : `Handler` (écran allumé) et alarme exacte
  `setExactAndAllowWhileIdle` (`TimerAlarmReceiver`), qui réveille le CPU écran éteint.
  `Timers.evaluate` est idempotent : le second appel ne fait rien.
- `TimerOverlay` lit l'état et redessine le décompte toutes les 250 ms tant qu'un minuteur tourne
  ou sonne ; il ne décide de rien.

## Règles de threading

| Opération | Thread obligatoire |
|---|---|
| `WebView.loadUrl`, `evaluateJavascript`, `draw` | principal |
| `window.attributes` (luminosité) | principal |
| `CommandRouter.execute` / `dispatch` | principal (garanti par les transports et le bridge) |
| `MqttAsyncClient.publish/subscribe` | n'importe lequel (thread-safe) |
| `State.snapshot` | n'importe lequel |
| Lecture/écriture `SharedPreferences` | n'importe lequel |
| Création d'un `WebView` / `CookieManager` | principal, **après** `ProfileManager.applyPending` |

Le bridge JavaScript s'exécute sur un thread « JavaBridge » : `Bridge.command` et
`Bridge.openSettings` repassent par `runOnUiThread`.

## Décisions structurantes

- **Un seul WebView** : la mémoire est la ressource critique sur 2 Go.
- **Un seul routeur** : HTTP et MQTT produisent exactement le même comportement.
- **Aucun AndroidX** : APK < 1 Mo, pas de dépendance à des bibliothèques qui exigent des API récentes.
- **`targetSdk 27`** : le comportement Android 8.1 est celui attendu, sans surprises de compatibilité.
- **Device owner optionnel** : l'app fonctionne sans, mais le verrouillage dur l'exige.

## Ce que l'architecture ne fait pas

- Pas de multi-écrans ni de multi-WebView.
- Pas de mise à jour OTA de l'APK.
- Pas de capture via MediaProjection (le screenshot est un dessin logiciel du WebView).
- Pas de détection de mouvement ni de mot-clé vocal.

Voir [Limites connues](limites.md) et [Choix techniques](choix-techniques.md).
