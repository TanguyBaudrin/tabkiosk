# 03 — Exigences non fonctionnelles

Les cibles sont calibrées pour la **Galaxy Tab A 2016, Android 8.1, 2 Go de RAM**, sur un réseau
local. Une exigence non mesurée est `Partiel`, pas `Fait`. `À recetter` : implémentée et compilée,
vérification sur la Tab A restante.

## Protocole de mesure

| Mesure | Méthode |
|---|---|
| Démarrage à froid | `adb shell am start -W -n com.tanguy.tabkiosk/.ui.KioskActivity` après `force-stop` |
| Mémoire | `adb shell dumpsys meminfo com.tanguy.tabkiosk` (PSS total) |
| Latence commande | `curl -w '%{time_total}'` sur `/api/state`, 20 tirages, p95 |
| Taille APK | `ls -l app/build/outputs/apk/release/app-release.apk` |
| Fuite wake lock | `adb shell dumpsys power` après 24 h |
| Soak | 7 jours sans intervention, relevé quotidien de `appUptime`, batterie, `lastError` |
| Reprise réseau | couper le Wi-Fi 60 s, mesurer le retour de l'état MQTT |

Environnement de référence : build release signé, tablette chargée, Wi-Fi 5 GHz, broker sur le LAN.

## Performance

| ID | Exigence | Cible | Statut |
|---|---|---|---|
| NFR-PERF-01 | Démarrage à froid jusqu'au dashboard | ≤ 10 s | À mesurer |
| NFR-PERF-02 | Empreinte mémoire de l'app | ≤ 250 Mo PSS | À mesurer |
| NFR-PERF-03 | Taille de l'APK release | ≤ 8 Mo (≤ 2 Mo jusqu'en v0.3.x) | Fait (~7,5 Mo en v0.4.0 : bibliothèques natives Vosk ARM 32 et 64 bits ; ~810 Ko en v0.3.x) |
| NFR-PERF-04 | Latence d'une commande LAN | ≤ 1 s (p95) | À mesurer |
| NFR-PERF-05 | Latence de `/api/state` | ≤ 200 ms | À mesurer |
| NFR-PERF-06 | Heartbeat d'état | 30 s ± 5 s | Fait |
| NFR-PERF-07 | Page locale (statut/veille) | 30 fps sur la Tab A | À mesurer |
| NFR-PERF-08 | Build release à froid | ≤ 2 min | Fait (~1 min) |
| NFR-PERF-09 | Bascule de profil (appui → page du nouveau profil) | ≤ 5 s | À mesurer (FEAT-034) |
| NFR-PERF-10 | Voix : fin de « Hey Jarvis » → point rouge | ≤ 1 s | À mesurer (v0.4.0 ; ~1,4 s mesuré sur PC avant le mode de fin de phrase « court ») |
| NFR-PERF-11 | Voix active : CPU et mémoire | heartbeat 30 s tenu, WebView fluide, PSS ≤ 250 Mo | À mesurer (v0.4.0) |

## Fiabilité

| ID | Exigence | Cible | Statut |
|---|---|---|---|
| NFR-REL-01 | Fonctionnement sans intervention | ≥ 7 jours | À tester (soak) |
| NFR-REL-02 | Reprise après retour du broker | ≤ 30 s | À mesurer |
| NFR-REL-03 | Reprise après reboot | Dashboard ≤ 30 s après boot | À mesurer |
| NFR-REL-04 | Reprise après mort de processus ou du service | Service ≤ 5 min, activité relancée avec HOME forcé | Fait (BUG-009 ; activité relancée si `launch_on_boot`) |
| NFR-REL-05 | Aucun crash sur payload invalide | 100 % des entrées rejetées proprement | Fait (BUG-002) |
| NFR-REL-06 | Aucune perte de configuration à la mise à jour | `adb install -r` et OTA `update` conservent tout | Fait |
| NFR-REL-07 | Le service ne redémarre pas ses transports sans changement | 0 reconnexion à l'ouverture des réglages | Fait (BUG-004) |

## Sécurité

| ID | Exigence | Cible | Statut |
|---|---|---|---|
| NFR-SEC-01 | Authentification HTTP **fail-closed** | Token vide ⇒ refus de toutes les routes protégées | Fait (BUG-001) |
| NFR-SEC-02 | Entropie du token | ≥ 64 bits | Fait (16 hex ≈ 64 bits) |
| NFR-SEC-03 | Injection JS désactivée par défaut | `allow_js = false` | Fait |
| NFR-SEC-04 | Bridge JS limité aux pages locales | 0 commande depuis une page distante | Fait |
| NFR-SEC-05 | Aucune sauvegarde cloud | `allowBackup=false` | Fait |
| NFR-SEC-06 | Principe du moindre privilège | Aucune permission inutilisée | Fait (`CAMERA` retirée en v0.3.3 ; `RECORD_AUDIO` revenue en v0.4.0 pour la voix, utilisée seulement si elle est activée) |
| NFR-SEC-07 | Aucun secret dans les logs | Token et mot de passe jamais loggés | Fait (`KioskLog` : ni token, ni mot de passe, ni PIN ; URL sans requête) |
| NFR-SEC-08 | TLS MQTT disponible | `ssl://` avec validation standard | À recetter (CA privée et certificat client, FEAT-018) |
| NFR-SEC-09 | Comparaison de token résistante au timing | Temps constant | Fait (`MessageDigest.isEqual`, avancé de FEAT-017) |
| NFR-SEC-10 | Limitation de débit HTTP | ≤ 60 req/min par IP | À recetter (FEAT-017, `http_rate_limit` défaut 60) |
| NFR-SEC-11 | Taille de requête bornée | Corps ≤ 64 Ko | Fait (BUG-013) |
| NFR-SEC-12 | API non exposée hors LAN | Aucune redirection de port | Procédure documentée |
| NFR-SEC-13 | Device owner non retiré par l'app | Aucun `clearDeviceOwnerApp` | Fait |
| NFR-SEC-14 | Keystore hors dépôt | Fichiers ignorés par Git | Fait |
| NFR-SEC-15 | PIN de profil protégé | Haché SHA-256 salé ; jamais journalisé, renvoyé, ni exporté sans `secrets=1` ; 5 échecs ⇒ 30 s d'attente | À recetter (FEAT-034) |

## Compatibilité

| ID | Exigence | Cible | Statut |
|---|---|---|---|
| NFR-COMPAT-01 | Android minimum | API 26 | Fait |
| NFR-COMPAT-02 | Android cible | API 27 (comportement Android 8.1) | Fait |
| NFR-COMPAT-03 | Compilation | `compileSdk 35`, build-tools 35 | Fait |
| NFR-COMPAT-04 | Appareil de référence | Galaxy Tab A 2016, 2 Go | Testé manuellement (v0.1.0) |
| NFR-COMPAT-05 | Orientation | Paysage uniquement | Fait |
| NFR-COMPAT-06 | WebView | Version système, aucune dépendance embarquée | Fait |
| NFR-COMPAT-07 | Aucune dépendance AndroidX/Compose | 0 artefact AndroidX | Fait |
| NFR-COMPAT-08 | API 28+ guards | Aucun crash sur API 26/27 | Fait (`SDK_INT`) |

## Maintenabilité

| ID | Exigence | Cible | Statut |
|---|---|---|---|
| NFR-MAINT-01 | Environnement reproductible | `mise install` suffit | Fait |
| NFR-MAINT-02 | Build sans Android Studio | `mise run build` | Fait |
| NFR-MAINT-03 | Documentation Diátaxis à jour | 4 sections, liens valides | Fait |
| NFR-MAINT-04 | Spécifications et backlog à jour | Ce dossier | Fait (initialisé) |
| NFR-MAINT-05 | Tests unitaires | Routeur, raccourcis, profils, validation | Partiel (TD-001 : 25 tests JVM de validation, `Shortcuts` et `Profiles`, `testReleaseUnitTest` ; routeur non couvert) |
| NFR-MAINT-06 | Tests instrumentés API 27 | Émulateur + appareil | À faire (TD-002) |
| NFR-MAINT-07 | Intégration continue | Build APK à chaque push | Fait (TD-003, `.github/workflows/build.yml` + release-please) |
| NFR-MAINT-08 | Licence des dépendances documentée | NanoHTTPD (BSD), Paho (EPL/EDL) | À faire (TD-009) |

## Observabilité

| ID | Exigence | Cible | Statut |
|---|---|---|---|
| NFR-OBS-01 | État complet interrogeable | `/api/state` + topic `state` | Fait |
| NFR-OBS-02 | Dernière erreur exposée | `lastError` | Fait |
| NFR-OBS-03 | Événements de commande | `ack`/`error` horodatés | Fait |
| NFR-OBS-04 | Sonde de vie | `/health` | Fait |
| NFR-OBS-05 | Journaux consultables | `/api/logs`, anneau 200 lignes | Fait (FEAT-002) |
| NFR-OBS-06 | Uptime app distinct de l'uptime device | Deux champs | Fait (BUG-006) |

## Énergie

| ID | Exigence | Cible | Statut |
|---|---|---|---|
| NFR-ENERGY-01 | Aucun wake lock résiduel | 0 après 24 h | À vérifier |
| NFR-ENERGY-02 | Écran éteignable à distance | `lockNow` effectif | Fait |
| NFR-ENERGY-03 | Luminosité minimale utile | 1-255 | Fait |
| NFR-ENERGY-04 | Pas de polling au-delà du heartbeat | 1 publication / 30 s | Fait |
| NFR-ENERGY-05 | ~~Playlist arrêtée sans UI~~ | — | Retiré (FEAT-032, plus de playlist) |
| NFR-ENERGY-06 | Favicons sans réseau répété | 1 téléchargement par origine et par 7 jours au plus | À recetter (FEAT-031) |

## Expérience et accessibilité

| ID | Exigence | Cible | Statut |
|---|---|---|---|
| NFR-UX-01 | Interface en français | Chaînes visibles FR | Fait |
| NFR-UX-02 | Messages d'erreur actionnables | Cause + action | Partiel |
| NFR-UX-03 | Zone de réglages discrète mais atteignable | 56 dp, 5 taps en 4 s | Fait |
| NFR-UX-04 | Contraste lisible à distance | Ratio ≥ 4.5:1 sur les pages locales | Fait |
| NFR-UX-05 | Pas de dialogue système intempestif | Aucun en mode kiosque | Partiel (fallback sans admin) |
| NFR-UX-06 | Accessibilité des réglages | Libellés, focus, tailles tactiles | À faire (TD-012) |

## Vie privée

| ID | Exigence | Cible | Statut |
|---|---|---|---|
| NFR-PRIV-01 | Aucune télémétrie | 0 requête sortante non configurée | Fait |
| NFR-PRIV-02 | Aucun compte | Aucune connexion Google | Fait |
| NFR-PRIV-03 | Aucune donnée audio persistée | 0 fichier audio | Fait (recetté le 2026-12-05 : audio en mémoire uniquement) |
| NFR-PRIV-04 | Indicateur d'écoute visible | Voyant pendant l'écoute | Fait (FEAT-027, recetté le 2026-12-05) |
| NFR-PRIV-05 | Mot de passe MQTT non exposé | Jamais dans l'état ou les logs | Fait (état), à garantir avec les logs |

## Légal et distribution

| ID | Exigence | Cible | Statut |
|---|---|---|---|
| NFR-LEGAL-01 | APK sideloadé, pas de Play Store | Aucune soumission | Fait |
| NFR-LEGAL-02 | Licences tierces reproduites | Fichier `THIRD-PARTY.md` | À faire (TD-009) |
| NFR-LEGAL-03 | Aucune donnée personnelle collectée | 0 collecte | Fait |
