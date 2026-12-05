# Mettre à jour le WebView système

**Problème :** une page moderne affiche « navigateur trop ancien » ou reste blanche, parce que
la tablette utilise un WebView trop vieux.

Le WebView n'est **pas** une dépendance Gradle : c'est un composant système, fourni soit par
Chrome, soit par l'application *Android System WebView*. Il se met à jour sur l'appareil, pas
dans `app/build.gradle.kts`.

---

## Ce qu'il faut savoir

- Android 8.1 / API 27 : la dernière version compatible est **138.0.7204.181**
  (Chrome 139 et suivants exigent Android 10). C'est donc la version maximale, et la dernière
  à recevoir des correctifs pour cette branche.
- Le paquet est signé par Google (`CN=webview, OU=Android, O=Google Inc.`). Android refuse
  toute autre signature : un APK re-signé ne s'installe pas.
- Sur les tablettes Samsung, `com.google.android.webview` est un **stub désactivé** tant que
  Chrome fournit le WebView. Il faut autoriser les paquets redondants pour pouvoir l'activer.
- Vérifier l'architecture de la tablette : `armeabi-v7a` (32 bits) sur la Galaxy Tab A 2016.
  Prendre la variante **Android 8.0+ / armeabi-v7a** (ou l'universelle arm64+armv7).

## Procédure

1. Vérifier le fournisseur actuel :

   ```bash
   mise exec -- adb shell dumpsys webviewupdate | grep -E "Current WebView|Valid package"
   ```

2. Se procurer l'APK officiel `Android System WebView 138.0.7204.181` (variante Android 8.0+,
   `armeabi-v7a`) et vérifier sa signature :

   ```bash
   mise exec -- apksigner verify --print-certs webview-138.apk
   # attendu : Signer #1 certificate DN: CN=webview, OU=Android, O=Google Inc.
   ```

3. Autoriser le paquet de secours (sinon le système le re-désactive) :

   ```bash
   mise exec -- adb shell cmd webviewupdate enable-redundant-packages
   ```

4. Installer, activer et sélectionner le WebView :

   ```bash
   mise exec -- adb install -r webview-138.apk
   mise exec -- adb shell pm enable --user 0 com.google.android.webview
   mise exec -- adb shell cmd webviewupdate set-webview-implementation com.google.android.webview
   ```

5. Vérifier que le fournisseur a bien changé :

   ```bash
   mise exec -- adb shell dumpsys webviewupdate | grep "Current WebView"
   # Current WebView package (name, version): (com.google.android.webview, 138.0.7204.181)
   ```

6. Recréer le WebView de l'application :

   ```bash
   mise exec -- adb shell am force-stop com.tanguy.tabkiosk
   mise exec -- adb shell am start -n com.tanguy.tabkiosk/.ui.KioskActivity
   ```

La version utilisée par l'application est visible dans les réglages (`WebView : …`) et dans le
champ `webview` de `GET /api/state`.

## Pièges

| Symptôme | Cause | Solution |
|---|---|---|
| `adb install -r` répond `Success` mais la version ne change pas | Stub Samsung désactivé, paquet « redondant » | `enable-redundant-packages` puis `pm enable` |
| `Failed to switch … now provided by com.android.chrome` | Le paquet WebView n'est pas activé | Enchaîner installation → `pm enable` → `set-webview-implementation` |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | Signature différente de Google | Reprendre l'APK officiel non modifié |
| Une page reste blanche après mise à jour | Cache ou WebView non recréé | `force-stop` + relancer l'activité |

## Ne pas confondre avec le User-Agent

Les sites récents testent des **API** (`CSSLayerBlockRule`, `Object.hasOwn`, syntaxe ES moderne),
pas la chaîne User-Agent. Changer l'UA ne répare pas un moteur trop ancien : la page peut passer
le contrôle puis casser au chargement du bundle.

## Limite

138 est la **dernière** version pour Android 8.1. Au-delà, le moteur ne reçoit plus de correctifs
de sécurité. Voir [Limites connues](../explication/limites.md).
