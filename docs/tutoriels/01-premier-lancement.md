# Tutoriel 01 — Premier lancement

**Objectif :** compiler l'application, l'installer sur la tablette et afficher une première URL.
**Durée :** 15 minutes.
**Prérequis :** macOS avec `mise`, tablette Galaxy Tab A sous Android 8.1, câble USB.

À la fin, la tablette affiche une page web en plein écran et répond à une requête HTTP.

---

## 1. Vérifier l'environnement

Le dépôt gère ses outils avec `mise` : Java 21, Gradle 8.10.2 et le SDK Android
(platform 27 et 35, build-tools 35, `adb`) sont déclarés dans `mise.toml`.

```bash
cd ~/Dev/perso/tab-kiosk
mise install
mise exec -- java -version
mise exec -- adb version
```

`adb` doit être trouvé. Le SDK vit dans `.android-sdk/` (ignoré par Git).

## 2. Compiler l'APK

```bash
mise run build
```

L'APK signé est produit ici :

```
app/build/outputs/apk/release/app-release.apk
```

La signature utilise `keystore.properties` et `keystore/tabkiosk.jks` (tous deux ignorés par Git).
Sans ces fichiers, Gradle signe avec la clé de debug — suffisant pour tester, pas pour les mises à jour.

## 3. Activer le débogage USB sur la tablette

1. **Paramètres → À propos de la tablette → Informations sur le logiciel**.
2. Taper **7 fois** sur **Numéro de version**.
3. Revenir, ouvrir **Options de développement**.
4. Activer **Débogage USB**.
5. Brancher la tablette, accepter l'empreinte RSA sur l'écran.

```bash
mise exec -- adb devices
# doit afficher une ligne "device" (pas "unauthorized")
```

## 4. Installer et lancer

```bash
mise run install
```

Ouvrir **TabKiosk** sur la tablette. La page de statut locale s'affiche : horloge, URL courante,
batterie, IP, version de WebView.

## 5. Configurer l'URL et le token

1. Taper **5 fois** dans le coin **supérieur gauche** de l'écran.
2. Saisir le PIN par défaut : `1234`. Il se change ensuite dans cet écran, champ **PIN des réglages**.
3. Renseigner :
   - **URL de démarrage** : la page à afficher (dashboard, page locale, etc.) ;
   - **Serveur HTTP local** : laissé activé ;
   - **Token HTTP** : généré automatiquement, note-le.
4. **Enregistrer et appliquer**.

La tablette recharge immédiatement l'URL configurée.

> Une URL vide affiche la page de statut locale.

## 6. Vérifier le pilotage HTTP

Depuis le Mac, sur le même réseau :

```bash
IP=$(mise exec -- adb shell ip route | awk '{print $9}' | head -1)   # IP de la tablette
TOKEN=le_token_affiché_dans_les_réglages

curl -s "http://$IP:8080/api/state?token=$TOKEN" | python3 -m json.tool
curl -s "http://$IP:8080/api/show?token=$TOKEN" \
     --get --data-urlencode "url=https://example.com"
```

La tablette change de page. Si l'appel échoue, voir [Dépanner](../how-to/depanner.md).

## Suite

- Verrouiller la tablette : [Tutoriel 02 — Mode kiosque](02-mode-kiosque-device-owner.md).
- Brancher la domotique : [Piloter en MQTT](../how-to/piloter-en-mqtt.md).
- Comprendre le fonctionnement : [Architecture](../explication/architecture.md).
