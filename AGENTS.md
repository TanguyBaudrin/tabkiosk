# AGENTS.md — Contexte du projet TabKiosk

Ce fichier donne le contexte minimal à tout agent IA travaillant dans ce dépôt.
Lire aussi [README.md](README.md), [specs/README.md](specs/README.md) et [docs/README.md](docs/README.md).

## Ce que c'est

**TabKiosk** est une application Android « kiosque web » maison qui remplace Fully Kiosk sur une
**Galaxy Tab A 2016 sous Android 8.1 (API 27), non rootée, 2 Go de RAM**. Elle affiche des URLs en
plein écran et est pilotable à distance via **deux canaux** : une API HTTP locale et un client
**MQTT** vers un broker Mosquitto auto-hébergé. Langue de l'interface et de la doc : **français**.

Propriétaire : Tanguy. Usage : domotique, écran mural. Pas de publication Play Store, APK sideloadé.

## Contraintes non négociables

| Sujet | Règle |
|---|---|
| SDK | `minSdk 26`, `targetSdk 27`, `compileSdk 35` — **ne pas monter `targetSdk` sans tester boot + device owner** |
| UI | Views XML + `WebView` système. **Pas d'AndroidX, pas de Compose** |
| Outillage | tout passe par **mise** (`mise exec -- …`, `mise run …`) depuis la racine du dépôt |
| JVM | JDK 21 (Temurin) via mise ; `jvmTarget = "17"` pour Kotlin |
| Versions | AGP 8.7.3, Kotlin 2.0.21, Gradle 8.10.2, NanoHTTPD 2.3.1, Paho 1.2.5, vosk-android 0.3.75 + JNA 5.18.1 (`abiFilters` ARM) |
| Taille | APK release ~7,5 Mo depuis la v0.4.0 (bibliothèques natives Vosk ARM, ~810 Ko avant) — ne pas ajouter d'autre dépendance lourde (Netty, AndroidX, Compose) ; le modèle vocal reste hors APK |
| Orientation | `sensorLandscape`, activité kiosque unique |

## Environnement et commandes

```bash
cd ~/Dev/perso/tab-kiosk
mise install
mise run build          # ./gradlew :app:assembleRelease
mise run debug          # ./gradlew :app:assembleDebug
mise run install        # build + adb install -r
mise run device-owner   # dpm set-device-owner (tablette neuve, sans compte)
mise run ota [version]  # OTA depuis une GitHub Release (KIOSK_URL/KIOSK_TOKEN dans mise.local.toml)

mise exec -- adb devices
mise exec -- ./gradlew :app:assembleRelease
mise exec -- apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
mise exec -- aapt2 dump badging app/build/outputs/apk/release/app-release.apk | head -3
```

SDK local : `.android-sdk/` (`platform-tools`, `platforms/android-27`, `platforms/android-35`,
`build-tools/35.0.0`), ignoré par Git. `ANDROID_HOME` / `ANDROID_SDK_ROOT` / `ANDROID_USER_HOME`
sont définis dans `mise.toml`.

**Ne pas** ajouter java/gradle au `mise.toml` parent (`~/Dev/perso/mise.toml`) : tout est local au projet.

## Architecture (carte rapide)

| Chemin | Rôle |
|---|---|
| `KioskApp.kt` | `Application` : init `AppContext` + valeurs par défaut `ConfigStore` |
| `core/ConfigStore.kt` | toutes les préférences, fichier **`kiosk`** (ne pas renommer les clés : pas de migration) |
| `core/KioskRuntime.kt`, `KioskUi.kt` | état volatile + contrat UI + `UiHolder` (activité courante) |
| `core/CommandRouter.kt` | **unique point d'entrée** de toutes les commandes HTTP/MQTT/JS |
| `core/UrlPolicy.kt` | schémas autorisés + liste blanche d'hôtes |
| `core/Updater.kt` | OTA : téléchargement, contrôle de signature, `PackageInstaller` |
| `core/SleepSchedule.kt`, `Volume.kt` | veille programmée, volume |
| `net/RateLimiter.kt`, `MqttTls.kt`, `HaDiscovery.kt` | débit HTTP, TLS MQTT, découverte HA |
| `core/State.kt`, `Sys.kt` | snapshot JSON, batterie, IP, version WebView |
| `core/Profiles.kt`, `core/ProfileManager.kt` | profils de navigation : validation, PIN haché, échange du dossier `app_webview` au démarrage, bascule par redémarrage |
| `core/Shortcuts.kt` | raccourcis : modèle `Shortcut`, origine, initiale, analyse du `<link rel=icon>` (pur, testé JVM) |
| `core/ScreenControl.kt`, `Speaker.kt` | wake lock / `dpm.lockNow()` / TTS et bip |
| `net/HttpApiServer.kt` | NanoHTTPD, port 8080, token, `dispatchOnMain` |
| `net/MqttManager.kt` | Paho async, LWT offline, état retenu, events, topics `<base>/{cmd,state,event}` |
| `service/KioskService.kt` | foreground service, HTTP + MQTT, heartbeat 30 s, `START_STICKY` |
| `admin/KioskDeviceAdmin.kt` | device admin/owner, policies lock task, HOME, keyguard, barre d'état |
| `boot/` | `BootReceiver`, watchdog `AlarmManager` 5 min |
| `ui/KioskActivity.kt` | WebView, immersif, luminosité, JS bridge `TabKiosk`, screenshot, hotspot 5 taps |
| `ui/SettingsActivity.kt` | réglages protégés par PIN |
| `ui/ShortcutBar.kt`, `ui/FaviconCache.kt` | barre de 5 raccourcis à gauche ; favicons sur thread unique, cache `cacheDir/favicons` 7 j |
| `core/TimerBook.kt`, `TimerGrammar.kt`, `Timers.kt` | minuteurs (FEAT-037) : transitions et phrases vocales pures testées JVM ; `Timers` = thread principal, alarme exacte, sonnerie, persistance `timers` |
| `ui/TimerOverlay.kt` | cartes des minuteurs en haut à droite (décompte, pause, arrêt) |
| `core/Voice.kt`, `VoiceGrammar.kt`, `VoiceModel.kt` | voix : thread `tabkiosk-voice` (Vosk, `AudioRecord`), décisions pures testées JVM, modèle téléchargé + SHA-256 + vocabulaire |
| `core/Replies.kt` | réponses parlées (FEAT-038) : ≥ 10 variantes par action, tirage sans répéter les 3 dernières (pur, testé JVM) ; `say` sur le thread principal |
| `assets/local/*.html` | pages embarquées : `status`, `screensaver`, `offline`, `alert` |
| `assets/admin/index.html` | interface d'administration web servie par `/admin` (statique, token saisi dans la page, `textContent` seulement) |

Flux : `HTTP` (thread NanoHTTPD) et `MQTT` (thread Paho) → **thread principal** →
`CommandRouter.dispatch` → `UiHolder.ui` → WebView. Le bridge JS repasse aussi par `runOnUiThread`.

## Règles de code

- Kotlin idiomatique, identifiants anglais, chaînes visibles en français dans `res/values/strings.xml`.
- Pas d'AndroidX : utiliser `android.widget.*`, `android.app.*`, `Theme.Material`.
- Toute nouvelle commande doit être ajoutée dans **trois** docs :
  `docs/reference/commandes.md`, `docs/reference/api-http.md`, `docs/reference/mqtt.md`.
- Tout nouveau réglage doit être ajouté dans `docs/reference/configuration.md` (clé + défaut).
- Toute modification de comportement doit être répercutée dans la doc Diátaxis concernée.
- Toute modification d'exigence ou de contrat doit être répercutée dans `specs/` (statut +
  `04-contrats-techniques.md` si l'interface change).
- Les URLs autorisées sont définies par `CommandRouter.isAllowed()` : `http(s)`, `file:///android_asset/`, `about:`.
- Le bridge JS s'appelle `TabKiosk` et n'autorise les commandes que sur les pages locales.
- Le token HTTP est exigé partout sauf `/health` et `/admin` (page statique sans donnée, FEAT-036) ;
  ne pas créer de route non authentifiée qui
  pilote l'appareil.

## Pièges / ne pas faire

- **Ne jamais appeler une méthode WebView ou `window.attributes` depuis un thread de fond.**
  Les deux transports repostent déjà sur le thread principal — garder ce contrat.
- **Ne pas exposer le port 8080 hors LAN** et ne pas désactiver le token.
- **Ne pas committer** `keystore/`, `keystore.properties`, `mise.local.toml` (token de la tablette), `.android-sdk/`, `.android/`,
  `local.properties`, `app/build/`, `.gradle/`.
- **CI** (`.github/workflows/build.yml`) : signe avec les secrets `KEYSTORE_*`/`KEY_*` et refuse tout
  certificat ≠ `EXPECTED_CERT_SHA256`. Ne jamais modifier cette empreinte ni afficher les secrets ;
  un tag `v*` doit être égal à `v<versionName>` et publie une GitHub Release (source OTA).
- **Version** : seule source `version.txt` (release-please) ; `versionCode` en est dérivé dans
  `app/build.gradle.kts`. Ne pas réécrire de `versionCode` en dur. Commits en Conventional Commits.
- **Ne pas perdre le keystore** : avec le device owner actif, une signature différente rend la
  tablette non mettable à jour sans réinitialisation d'usine.
- **Ne pas retirer le device owner à la légère** : c'est irréversible sans factory reset.
- La playlist a été **retirée** en v0.3.1 (FEAT-032) : ne pas réintroduire les clés `playlist*`
  (purgées au démarrage, ignorées à l'import). La navigation passe par les raccourcis (`shortcut`).
- `FaviconCache` : jamais de réseau sur le thread principal, jamais de service de favicon tiers.
- **Profils (FEAT-034) : ne jamais créer de WebView ni appeler `CookieManager` avant
  `ProfileManager.applyPending`** (premier appel de `KioskApp.onCreate`) : Chromium verrouille
  `app_webview` pour la vie du processus. Ne jamais journaliser, renvoyer ou exporter (sans
  `secrets=1`) un PIN de profil. Changer de profil tue le processus : écrire l'état critique en
  `commit()`, pas `apply()`.
- Le hotspot des réglages (56 dp en haut à gauche) chevauche la barre de raccourcis : garder les
  boutons centrés verticalement.
- Toute URL affichée passe par `CommandRouter.isAllowed` (→ `UrlPolicy`, liste blanche comprise).
- L'OTA n'installe qu'un APK signé par la même clé : ne jamais assouplir ce contrôle.
- `/api/config?secrets=1` expose les secrets : ne pas ajouter d'équivalent MQTT.
- **Voix** : ne jamais écrire ni envoyer d'audio ; ne jamais ouvrir le micro sans `voice_enabled`
  ni sans l'indicateur ; ne pas installer de modèle sans SHA-256 ; une phrase n'agit que par
  `CommandRouter`. Les décisions restent dans `VoiceGrammar` (pur, testé JVM). Pas de voix sur
  émulateur x86 (bibliothèques ARM seulement).
- Ne pas utiliser `targetLockTaskFeatures` sur API 27 (guardé par `SDK_INT >= 28`).
- Ne pas activer le debug WebView en release (déjà gardé par `BuildConfig.DEBUG`).
- Ne pas remplacer `file:///android_asset/` par un serveur HTTP local pour les pages embarquées :
  la page de statut doit s'afficher même si le service n'est pas prêt.

## État actuel (v0.4.2, v0.4.x recettée)

**Implémenté :** WebView kiosque, réglages PIN, HTTP + MQTT, device owner, boot/watchdog, écran,
luminosité, playlist (retirée en v0.3.1), pages locales, JS bridge, screenshot, TTS/bip. v0.2.0 : API fail-closed,
validation centralisée (`CommandRouter.execute` → statut `400`/`500`), liste blanche des pages
(`LocalPages`), transports idempotents, arrêt MQTT asynchrone, état écran réel, `appUptime`,
journaux `/api/logs` (`KioskLog`), sortie de kiosque par PIN (`exitKiosk`/`enterKiosk`).
v0.3.0 : OTA (`Updater`, commande `update`), découverte HA (`HaDiscovery`), `/api/config`
(export/import), `reboot`, `block_uninstall`, veille programmée (`SleepSchedule`),
`playlist_autostart`, paramètres de `showPage`, options de capture, `volume`/`mute`, liste
blanche (`UrlPolicy`), limitation de débit (`RateLimiter`), TLS MQTT (`MqttTls`).
v0.3.1 : barre de 5 raccourcis à gauche avec favicons (`ShortcutBar`, `FaviconCache`), commandes
`shortcut` et `setShortcut`, état `shortcuts`, boutons et entités texte HA (republiés sans
reconnexion via `KioskService.discoveryChanged`) ; playlist supprimée (commandes, réglages, état, entité HA).
v0.3.2 : profils de navigation (`Profiles`, `ProfileManager`), bouton de profil en bas de la barre,
commandes `profile`/`setProfile`/`deleteProfile`, état `profile`/`profiles`, `select` HA.
v0.3.3 : build de recette OTA ; `CAMERA`/`RECORD_AUDIO` retirées du manifeste (TD-008).

v0.4.0 (recettée le 2026-12-05) : voix locale, **Vosk seul** (pas de Porcupine), mot-clé « hey jarvis », grammaire
fermée (`voice_grammar`, `| {commande}` facultatif), modèle FR téléchargé à la demande (SHA-256
obligatoire), commande `voice`, état `voice`, événement `voice`, `switch/voice` HA, point d'écoute.
`RECORD_AUDIO` revenue avec elle.

v0.4.1 : `/admin` (FEAT-036), wake lock + `WifiLock` dans `KioskService` (BUG-017).

Minuteurs (FEAT-037, v0.4.2, recettés le 2026-12-05) : commande `timer`, ~320 phrases vocales intégrées
(`voice_timers`, ajoutées après `voice_grammar`), overlay, état `timers`, événement `timer`.
Ne jamais modifier la liste des minuteurs hors du thread principal.

**Non implémenté :** réveil caméra/mouvement, tests instrumentés (seuls des tests JVM de
validation existent). La permission `CAMERA` reste retirée : la réintroduire avec sa fonction.
**Abandonné :** FEAT-035 (manifeste dans l'app) : la mise à jour depuis Home Assistant passe par
un package HA (`docs/how-to/mettre-a-jour-depuis-home-assistant.md`), à recetter. Ne pas réintroduire
`ota_manifest_url`/`checkUpdate` sans décision.

**Limites à garder en tête :** WebView d'Android 8.1 non corrigée, capture par dessin logiciel
(parfois noire), watchdog inexact de 5 min, HTTP en clair. Voir `docs/explication/limites.md`.

**Statut :** v0.2.0 et v0.4.x recettées (`Fait`). Les FEAT des v0.3.0 à v0.3.3 sont `À recetter` dans
`specs/06-backlog.md` (sections « Statut v0.3.x ») : ne pas les passer `Fait` sans test sur la Tab A.
Tests JVM : `mise exec -- ./gradlew :app:testReleaseUnitTest` (logique pure uniquement).
Ne jamais journaliser de token, mot de passe ou PIN dans `KioskLog` (exposé par `/api/logs`).

**Build sur Linux arm64 (sandbox) :** l'aapt2 Maven est x86_64. Il tourne via `qemu-user` grâce
à `android.aapt2FromMavenOverride` dans `~/.gradle/gradle.properties` (jamais dans le dépôt).

## Spécifications et backlog

`specs/` est la **source de vérité normative** : exigences `FR-*` / `NFR-*`, contrats (HTTP, MQTT,
commandes, état, configuration), roadmap et backlog. `docs/` décrit l'usage ; `specs/` dit ce qui
doit être vrai et ce qui reste à faire.

- Avant de coder : lire l'exigence dans `specs/02-exigences-fonctionnelles.md` et la tâche dans
  `specs/06-backlog.md`.
- L'ordre de travail est donné par la section « Prochaines actions » en tête du backlog.
- Après avoir codé : mettre à jour le statut et le critère d'acceptation ; si l'interface change,
  mettre à jour `specs/04-contrats-techniques.md`.
- Ne pas cocher `Fait` sans build réussi et test sur API 27 (ou émulateur API 27).

## Documentation (méthode Diátaxis)

| Section | Emplacement | Usage |
|---|---|---|
| Tutoriels | `docs/tutoriels/` | apprendre pas à pas |
| How-to | `docs/how-to/` | résoudre un problème précis |
| Référence | `docs/reference/` | consulter une valeur exacte |
| Explication | `docs/explication/` | comprendre les choix |

`docs/README.md` est l'index et indique les règles de maintenance. Ne pas mélanger les registres :
une recette dans un how-to, la vérité dans la référence, le pourquoi dans l'explication.

## Avant de considérer une tâche terminée

1. `mise run build` doit réussir sans erreur Kotlin.
2. Vérifier l'APK : `apksigner verify` et `aapt2 dump badging` (minSdk 26 / targetSdk 27).
3. Si une commande ou un réglage a changé : mettre à jour les docs de référence correspondantes.
4. Si le comportement a changé : mettre à jour le how-to ou l'explication concerné.
5. Mettre à jour `specs/` : statut de l'exigence et de la tâche, contrat si l'interface change.
6. Vérifier qu'aucun fichier ignoré (keystore, SDK, build) n'est ajouté au dépôt.
