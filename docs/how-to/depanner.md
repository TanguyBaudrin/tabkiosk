# Dépanner

**Problème :** quelque chose ne fonctionne pas et il faut identifier la cause rapidement.

---

## Réflexes de base

```bash
cd ~/Dev/perso/tab-kiosk
mise exec -- adb devices
mise exec -- adb logcat -s AndroidRuntime:E TabKiosk:V | tail -50
mise exec -- adb shell dumpsys device_policy | grep -i -A2 "Device Owner"
```

L'application n'écrit pas de logs applicatifs verbeux : les erreurs remontent dans
`/api/state` (`lastError`) et dans l'événement MQTT `error`.

---

## La tablette n'est pas détectée

| Symptôme | Cause | Solution |
|---|---|---|
| `unauthorized` | Empreinte RSA non acceptée | Débrancher/rebrancher, accepter la popup |
| `offline` | Débogage USB désactivé ou câble data | Réactiver, changer de câble |
| Aucun appareil | Mode MTP seulement | Choisir « Transfert de fichiers » |

```bash
mise exec -- adb kill-server
mise exec -- adb start-server
```

## L'application ne se lance pas

1. Vérifier l'installation : `mise exec -- adb shell pm list packages | grep tabkiosk`.
2. Lancer à la main :
   ```bash
   mise exec -- adb shell am start -n com.tanguy.tabkiosk/.ui.KioskActivity
   ```
3. Lire le crash :
   ```bash
   mise exec -- adb logcat -s AndroidRuntime:E
   ```
4. Si elle a été installée avec une clé différente : désinstaller puis réinstaller.

## La page est blanche

- L'URL est-elle joignable depuis la tablette ? Tester avec le navigateur système.
- La page utilise-t-elle du HTTP en clair ? `usesCleartextTraffic` est activé, donc ce n'est pas la cause.
- La page dépend-elle d'un WebView récent ? Vérifier la version dans les réglages.
  Android 8.1 est figé au WebView 138 maximum : certains dashboards modernes ne rendront pas.
  Voir [Mettre à jour le WebView système](mettre-a-jour-webview.md).
- Tester une page locale : `showPage status` doit toujours fonctionner.
- `lastError` dans `/api/state` donne souvent la raison.

## Le plein écran saute

L'activité réapplique le mode immersif à chaque reprise de focus. Si la barre revient :

- vérifier que le device owner est actif (`isKiosk()` dans `status.html`) ;
- sinon, c'est le comportement normal d'Android : l'utilisateur peut toujours sortir avec HOME.

## Impossible d'ouvrir les réglages

- Les 5 taps doivent tenir dans une fenêtre de **4 secondes**.
- La zone est le coin **supérieur gauche** (56 dp).
- Le PIN se change dans les réglages, champ **PIN des réglages**.
- Si le PIN est perdu : effacer les données de l'app (`adb shell pm clear`) — perte de la configuration.
- Sur une tablette device owner, `pm clear` peut être refusé ; prévoir un reset.

## HTTP ne répond pas

| Symptôme | Vérification |
|---|---|
| `Connection refused` | Serveur désactivé dans les réglages, ou mauvais port |
| `Connection timed out` | Mac et tablette ne sont pas sur le même réseau |
| `401 unauthorized` | Token absent ou faux (`X-Token` ou `?token=`). L'API est **fail-closed** : un token serveur vide refuse tout. Rouvrir les réglages : le champ token est rempli (un token vide est régénéré à l'enregistrement et au démarrage) |
| `400` | Commande refusée : lire le champ `error` (URL interdite, page inconnue, JSON invalide, tableau en GET…) |
| `404` | Mauvaise route ou page locale inconnue (voir [API HTTP](../reference/api-http.md)) |
| `413` | Corps de plus de 64 Ko |
| `429` | Trop de requêtes, ou plus de 10 tokens faux en une minute depuis cette IP : attendre une minute, corriger le token ou augmenter **Requêtes HTTP par minute** |
| `400 url not in whitelist` | Hôte absent de la **Liste blanche d'URLs** |
| Rien sur le nouveau port | Le port doit être entre 1024 et 65535 ; sinon l'enregistrement est refusé et l'ancien port reste actif |

```bash
mise exec -- adb shell "curl -s http://127.0.0.1:8080/health"   # si curl existe sur la tablette
```

La ligne d'état des réglages affiche l'IP réellement utilisée : c'est la référence.

## Indisponible dans Home Assistant quand l'écran est éteint

Avant la correction BUG-017 (versions ≤ 0.4.0), l'écran éteint laissait le CPU s'endormir : la
connexion MQTT tombait (`connexion perdue` dans `/api/logs`) et le broker publiait `offline`.
Mettre à jour l'app. Si le problème persiste :

- Paramètres Android → Wi-Fi → Avancé → **Wi-Fi actif en veille : Toujours**.
- Exclure TabKiosk de l'optimisation de la batterie (Paramètres → Batterie / Maintenance de
  l'appareil, selon la surcouche Samsung).

## Lire les journaux sans câble

```bash
curl -s -H "X-Token: $TOKEN" "$KIOSK/api/logs?limit=50" | python3 -m json.tool
```

Les 200 dernières lignes (démarrages, erreurs HTTP/MQTT, commandes refusées, PIN faux, relances
du watchdog) sont gardées en mémoire. Elles sont perdues si le processus redémarre : pour un
historique plus long, `adb logcat -s TabKiosk`.

## MQTT ne se connecte pas

1. Tester le broker depuis un autre poste avec les mêmes identifiants.
2. Vérifier le schéma de l'URI : `tcp://` pour 1883, `ssl://` pour 8883.
3. Vérifier que le topic de base ne contient ni espace ni slash final (les réglages refusent
   `+`, `#` et les niveaux vides).
4. `lastError` et `/api/logs` contiennent le message Paho (`mqtt: …`).

## Le device owner échoue

```
java.lang.IllegalStateException: Not allowed to set the device owner because there are already some accounts on the device
```

- La tablette doit être **réinitialisée** et **sans compte** (Google, Samsung, professionnel).
- Un seul utilisateur : pas de profil invité/secondaire.
- Vérifier : `adb shell dumpsys account | grep "Account {"`.
- `already has a device owner` → une autre app l'est ; reset obligatoire.

## L'écran ne s'éteint pas / ne se rallume pas

- `screenOff` exige l'**administrateur d'appareil** actif (Réglages → bouton Admin).
- Sans admin, la commande baisse seulement la luminosité.
- `screenOn`/`wake` utilise un wake lock + activité : sur certaines ROM Samsung, vérifier que
  l'activité est autorisée à démarrer en arrière-plan.

## La capture d'écran est noire

`/api/screenshot` dessine le WebView dans un Bitmap. Les contenus vidéo protégés ou
accélérés matériellement peuvent apparaître noirs. C'est une limite connue, pas un bug de transport.

## L'écran s'éteint tout seul

- Vérifier **Veille programmée** (début/fin) et **Veille après inactivité** dans les réglages.
- Les extinctions apparaissent dans `/api/logs` (`sleep: …`).

## L'état `screen` semble faux

Depuis la v0.2.0, `screen` lit l'état réel (`PowerManager.isInteractive`) et un changement est
publié immédiatement. Un `screenOff` sans administrateur ne fait que baisser la luminosité :
l'écran reste allumé et l'état reste `on`.

## Sortir du mode kiosque

Voir [Sortir du mode kiosque](sortir-du-mode-kiosque.md).

## Le watchdog ne relance pas après un arrêt

- Vérifier que l'alarme est planifiée : redémarrer l'app une fois après installation.
- Samsung peut appliquer une optimisation batterie : désactiver l'optimisation pour TabKiosk si
  l'option existe dans **Paramètres → Batterie**.
- Tester la reprise du service :
  `adb shell am stop-service com.tanguy.tabkiosk/.service.KioskService` puis attendre 5 minutes.
- Le watchdog relance aussi l'activité kiosque si elle a été détruite, **uniquement si
  Lancer au démarrage est actif**. Les relances apparaissent dans `/api/logs` (`watchdog: …`).
- `adb shell am force-stop com.tanguy.tabkiosk` place le paquet en état « stopped » et annule ses
  alarmes : aucun watchdog ne peut le relancer. Relancer l'application manuellement.

## Réinitialiser complètement

```bash
mise exec -- adb shell pm clear com.tanguy.tabkiosk
```

Sur une tablette device owner, préférer une **réinitialisation d'usine**.
