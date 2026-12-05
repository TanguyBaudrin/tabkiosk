# Mettre à jour l'application

**Problème :** déployer une nouvelle version de TabKiosk sur la tablette sans repartir de zéro.

---

## Règle d'or : garder la même clé de signature

Android refuse d'installer une mise à jour si la signature diffère de la version installée.
Le dépôt signe avec `keystore/tabkiosk.jks` et `keystore.properties` (ignorés par Git).

> Si la clé est perdue et que l'app est **device owner**, il n'existe aucun moyen de la mettre à jour
> ni de la désinstaller : c'est la réinitialisation d'usine. Sauvegarder ces deux fichiers.

## Procédure

1. Modifier le code.
2. Pour un build local destiné à la tablette, changer la version dans `version.txt`
   (ex. `0.3.4`) : `versionName` en est lu et `versionCode` en est dérivé
   (`majeure × 10000 + mineure × 100 + correctif`, soit `304`). En temps normal, c'est
   release-please qui modifie ce fichier : voir [Publier une version](publier-une-version.md).
3. Rebuilder :
   ```bash
   mise run build
   ```
4. Mettre à jour sur la tablette :
   ```bash
   mise exec -- adb install -r app/build/outputs/apk/release/app-release.apk
   ```

`-r` conserve les données (réglages, token, URL). Le device owner et les policies sont conservés :
le système réapplique les préférences au redémarrage de l'app.

## Vérifier la signature d'un APK

```bash
mise exec -- apksigner verify --print-certs \
  app/build/outputs/apk/release/app-release.apk
```

Le certificat doit être identique à celui de la version déjà installée.

## Récupérer le device owner après une réinstallation

Une simple mise à jour ne le retire pas. En revanche, une désinstallation/réinstallation
sur une tablette **non** device owner repart de zéro (réglages perdus).

Sur une tablette device owner, `adb uninstall` échoue — c'est normal et protecteur.

## Mise à jour à distance (OTA, depuis la v0.3.0)

La tablette télécharge elle-même l'APK et l'installe. Il suffit d'un serveur HTTP sur le LAN.

1. Construire et publier l'APK :
   ```bash
   mise run build
   cd app/build/outputs/apk/release
   shasum -a 256 app-release.apk          # noter l'empreinte
   python3 -m http.server 8000            # ou tout serveur web du LAN
   ```
2. Lancer la mise à jour, en HTTP :
   ```bash
   curl -s -H "X-Token: $TOKEN" -H "Content-Type: application/json" \
        -d '{"cmd":"update","url":"http://192.168.1.20:8000/app-release.apk","sha256":"<empreinte>"}' \
        "$KIOSK/api/command"
   ```
   ou en MQTT :
   ```bash
   mosquitto_pub -h "$BROKER" $CREDS -t "$BASE/cmd" \
     -m '{"cmd":"update","url":"http://192.168.1.20:8000/app-release.apk","sha256":"<empreinte>"}'
   ```
3. Suivre l'avancement : `"update"` dans `/api/state`, événements `update` sur `<base>/event`,
   ou `/api/logs`. En device owner, l'installation est silencieuse et l'app redémarre seule.
4. Vérifier : `"version": "0.3.1"` dans l'état.

L'app refuse un APK d'un autre paquet, signé par une autre clé, ou de `versionCode` inférieur.
Le `sha256` est facultatif mais recommandé si l'URL est en `http://`.

Sans device owner, Android affiche une demande de confirmation : il faut alors toucher
**Installer** sur la tablette.

Avec la CI, l'APK d'une GitHub Release sert directement de source OTA (URL publique, empreinte
dans le fichier `.sha256`) : voir [Publier une version](publier-une-version.md#3-installer-la-release-sur-la-tablette-ota).

Depuis Home Assistant, une carte « Mise à jour disponible » avec un bouton **Installer** se
monte sans code dans l'app : voir [Mettre à jour depuis Home Assistant](mettre-a-jour-depuis-home-assistant.md).

### Alternatives

- **adb Wi-Fi** (Android 8.1 le supporte) :
  ```bash
  mise exec -- adb tcpip 5555
  mise exec -- adb connect 192.168.1.42:5555
  mise exec -- adb install -r app-release.apk
  ```
- Copier l'APK sur la tablette et l'installer manuellement (si elle n'est pas verrouillée).


## En cas d'échec

| Message | Cause | Solution |
|---|---|---|
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | Signatures différentes | Revenir à la clé d'origine |
| `INSTALL_FAILED_VERSION_DOWNGRADE` | `versionCode` plus petit | Augmenter la version dans `version.txt` |
| `INSTALL_FAILED_OLDER_SDK` | `minSdk` trop élevé | Garder `minSdk 26` |
| `Failure [DELETE_FAILED_DEVICE_POLICY_MANAGER]` | App device owner, ou **Bloquer la désinstallation** actif | Décocher l'option ; sinon réinitialisation d'usine |
| OTA `signature mismatch` | APK signé par une autre clé | Rebuilder avec `keystore/` |
| OTA `sha256 mismatch` | Fichier différent de l'empreinte | Recalculer l'empreinte, vérifier l'URL |
| OTA `downgrade refused` | `versionCode` plus petit | Augmenter la version dans `version.txt` |
| OTA `HTTP 404` / délai | URL fausse ou serveur injoignable depuis la tablette | Tester l'URL depuis le navigateur de la tablette |
