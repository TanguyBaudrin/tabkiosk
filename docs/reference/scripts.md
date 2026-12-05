# Référence — Scripts et environnement

## Environnement `mise`

`mise.toml` déclare les outils et les variables d'environnement du projet.

```toml
[tools]
java = "temurin-21"
gradle = "8.10.2"
android-sdk = "latest"

[env]
ANDROID_HOME = "{{config_root}}/.android-sdk"
ANDROID_SDK_ROOT = "{{config_root}}/.android-sdk"
ANDROID_USER_HOME = "{{config_root}}/.android"
_.path = [".android-sdk/platform-tools", ".android-sdk/build-tools/35.0.0"]
```

| Variable | Valeur |
|---|---|
| `JAVA_HOME` | fourni par mise (Temurin 21) |
| `ANDROID_HOME` | `<repo>/.android-sdk` |
| `ANDROID_SDK_ROOT` | idem |
| `ANDROID_USER_HOME` | `<repo>/.android` |

Toujours exécuter les commandes dans le dépôt, via `mise exec --` ou `mise run` :

```bash
mise exec -- adb devices
mise exec -- ./gradlew :app:assembleRelease
```

## Packages SDK installés

| Package | Version |
|---|---|
| `platform-tools` | 37.0.3 |
| `platforms/android-27` | 3.0.0 |
| `platforms/android-35` | 2.0.0 |
| `build-tools/35.0.0` | 35.0.0 |

Réinstallation :

```bash
mise exec -- android sdk install platform-tools platforms/android-27 \
  platforms/android-35 build-tools/35.0.0
```

## Tâches mise

| Commande | Effet |
|---|---|
| `mise run build` | `./gradlew :app:assembleRelease` |
| `mise run debug` | `./gradlew :app:assembleDebug` |
| `mise run install` | build puis `adb install -r` de l'APK release |
| `mise run device-owner` | `adb shell dpm set-device-owner com.tanguy.tabkiosk/.admin.KioskDeviceAdmin` |
| `mise run ota [version]` | `scripts/ota.sh` : installe une GitHub Release par OTA (défaut : la dernière) |

## Réglages locaux : `mise.local.toml`

Fichier **non versionné** (`.gitignore`), lu automatiquement par mise en plus de `mise.toml`.
Ses variables **priment sur celles du shell** : pour viser une autre tablette, modifier le
fichier plutôt que d'exporter une variable.

```toml
[env]
KIOSK_URL = "http://192.168.1.42:8080"
KIOSK_TOKEN = "<token HTTP de la tablette>"
# TABKIOSK_REPO = "TanguyBaudrin/tabkiosk"
```

| Variable | Rôle | Défaut |
|---|---|---|
| `KIOSK_URL` | URL de l'API de la tablette | — (obligatoire pour `ota`) |
| `KIOSK_TOKEN` | Token HTTP (`X-Token`) | — (obligatoire pour `ota`) |
| `TABKIOSK_REPO` | Dépôt GitHub des Releases | `TanguyBaudrin/tabkiosk` |
| `OTA_FORCE` | `1` : réinstaller la version déjà présente | `0` |

## `scripts/ota.sh`

Utilisé par `mise run ota`. Étapes :

1. Version : argument (`0.3.3` ou `v0.3.3`) ou dernière Release (redirection de
   `github.com/<repo>/releases/latest`, sans API GitHub).
2. Empreinte lue dans `tabkiosk-<version>.apk.sha256` de la Release (64 hex exigés).
3. `GET /api/state` : arrêt sans rien faire si la version est déjà installée.
4. `POST /api/command` `{"cmd":"update","url":…,"sha256":…}`.
5. Suivi de `state.update` toutes les 3 s (3 min max) jusqu'à la nouvelle `version`.

| Sortie | Cause |
|---|---|
| `Déjà à jour` (code 0) | Version identique ; `OTA_FORCE=1` pour forcer |
| `Tablette injoignable … ou token refusé` | `KIOSK_URL` faux, tablette hors ligne, `401`/`429` |
| `Release vX introuvable` | Tag inexistant ou Release sans `.sha256` |
| `Échec : …` | Étape `failed` : `lastError` de la tablette (signature, empreinte, version) |
| `Pas de confirmation après 3 min` | Voir `/api/state` et `/api/logs` |

## `scripts/build.sh`

```bash
scripts/build.sh [args gradle…]
```

Équivalent de `mise run build`. Produit :

```
app/build/outputs/apk/release/app-release.apk
```

## `scripts/install.sh`

```bash
scripts/install.sh
```

- build si l'APK est absent ;
- `adb install -r` sur l'appareil connecté.

## `scripts/setup-device.sh`

```bash
scripts/setup-device.sh
```

À lancer sur une tablette **réinitialisée, sans compte** :

1. affiche les appareils et les comptes présents ;
2. installe l'APK release ;
3. exécute `dpm set-device-owner` ;
4. applique les réglages d'écran (stay-on, timeout, animations).

Échoue volontairement si des comptes sont présents.

## `scripts/kioskctl.sh`

Client curl de l'API HTTP.

```
kioskctl.sh <hôte[:port]> <token> state
kioskctl.sh <hôte[:port]> <token> show <url>
kioskctl.sh <hôte[:port]> <token> page <status|offline|screensaver|alert>
kioskctl.sh <hôte[:port]> <token> cmd '<json>'
kioskctl.sh <hôte[:port]> <token> shot [fichier.png]
```

Le port par défaut est `8080` si `hôte` ne contient pas de `:`.

## Signature

| Fichier | Rôle | Versionné |
|---|---|---|
| `keystore/tabkiosk.jks` | clé de signature release | non |
| `keystore.properties` | mots de passe de la clé | non |

Sans eux, Gradle signe en debug. Voir [Mettre à jour l'application](../how-to/mettre-a-jour-lapplication.md).

## Intégration continue (GitHub Actions)

Workflow `.github/workflows/build.yml`, runner `ubuntu-24.04`, outils installés par mise
(`jdx/mise-action`) puis `sdkmanager` (`platforms;android-35`, `build-tools;35.0.0`) dans
`.android-sdk/`.

| Déclencheur | Tests JVM + APK release | Artefact (90 j) | GitHub Release |
|---|---|---|---|
| push sur `main` | oui | oui | non |
| pull request | oui | oui (signé en debug si fork) | non |
| tag `v*` poussé à la main | oui | oui | créée, si signé avec la clé attendue |
| appel par `release-please.yml` (input `tag`) | oui | oui | APK ajouté à la Release créée par release-please |
| manuel (`workflow_dispatch`) | oui | oui | non |

`release-please.yml` (push sur `main`) : `googleapis/release-please-action@v4`, type `simple`,
configuration `release-please-config.json`, version courante `.release-please-manifest.json`.
Il maintient la PR « chore: publier vX.Y.Z » et, à sa fusion, crée le tag et la Release puis
appelle `build.yml`. Avant 1.0.0 : `feat` et `fix` incrémentent le correctif, un changement
cassant la mineure.

### Version

| Fichier | Rôle |
|---|---|
| `version.txt` | Version unique (`X.Y.Z`), modifiée par release-please |
| `app/build.gradle.kts` | `versionName` = `version.txt` ; `versionCode` = `X × 10000 + Y × 100 + Z` (Y, Z ≤ 99) |
| `CHANGELOG.md` | Complété par release-please à chaque Release |

| Contrôle | Échec si |
|---|---|
| `aapt2 dump badging` | `minSdk` ≠ 26 ou `targetSdk` ≠ 27 |
| `apksigner verify` | secrets présents mais certificat ≠ `EXPECTED_CERT_SHA256` (`5a48c36e…43f5`) |
| Tag | tag publié ≠ `v<versionName>` |

| Secret | Contenu |
|---|---|
| `KEYSTORE_BASE64` | `keystore/tabkiosk.jks` encodé en base64 |
| `KEYSTORE_PASSWORD` | `storePassword` |
| `KEY_ALIAS` | `keyAlias` |
| `KEY_PASSWORD` | `keyPassword` |

Fichiers produits : `tabkiosk-<versionName>.apk` (`-debugsigned` sans secrets) et
`<apk>.sha256`. Le keystore reconstitué est effacé en fin de job. Procédure :
[Publier une version](../how-to/publier-une-version.md).

## Emplacements utiles

| Chemin | Contenu |
|---|---|
| `app/build/outputs/apk/release/` | APK release |
| `app/build/outputs/apk/debug/` | APK debug |
| `.android-sdk/` | SDK local (ignoré par Git) |
| `.android/` | AVD et préférences d'outils (ignoré par Git) |
| `app/src/main/assets/local/` | pages HTML embarquées |
