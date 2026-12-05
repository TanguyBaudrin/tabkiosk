# Explication — Choix techniques

Chaque choix ci-dessous est un compromis assumé pour la cible réelle : une Galaxy Tab A (2016),
2 Go de RAM, Android 8.1 (API 27).

## Pourquoi une application maison plutôt que Fully Kiosk ?

Fully Kiosk fait déjà beaucoup, avec une API REST. Les raisons de réécrire :

- **Contrôle total** de l'UX et des pages locales, sans licence ni fonctionnalité verrouillée.
- **Code auditable** et modifiable : on sait exactement ce qui tourne sur la tablette.
- **Intégration MQTT native** au contrat domotique, sans passer par un serveur intermédiaire.
- **Pas de dépendance** à un éditeur pour les mises à jour.

Le coût : il faut maintenir le code, et certaines fonctions avancées de Fully (réveil caméra,
injection JS poussée, admin web complet) ne sont pas encore là. Voir [Limites](limites.md).

## Pourquoi Kotlin sans AndroidX ni Compose ?

- Compose exige des versions d'AndroidX et un runtime lourd : sur 2 Go avec un WebView, c'est
  du gaspillage.
- AndroidX apporte peu ici : une seule activité, un service, des vues simples.
- Résultat : **~760 Ko d'APK**, démarrage quasi instantané, aucune méthode de désugaring exotique.

Conséquence : les widgets sont ceux du framework (`android.widget.*`), les thèmes sont
`Theme.Material`, et il n'y a ni ViewBinding ni Navigation.

## Pourquoi `targetSdk 27` et pas 35 ?

L'application ne sera pas publiée sur le Play Store : rien n'oblige à cibler un SDK récent.
Rester en `targetSdk 27` évite d'hériter des restrictions ajoutées après Android 8.1 :

- pas de restrictions d'export des receivers/activities ;
- pas de scoped storage ;
- pas de restrictions de démarrage d'activité en arrière-plan (Android 10+) ;
- pas de foreground service types (Android 14+).

Le `compileSdk 35` reste utilisé pour compiler avec des outils modernes. C'est un choix
délibéré, pas un oubli : **ne pas monter `targetSdk` sans tester le device owner et le boot**.

## Pourquoi NanoHTTPD ?

- ~50 Ko, zéro dépendance transitive, API stable.
- Suffisant pour quelques routes JSON et des fichiers statiques.
- Ktor/Netty serait plus élégant mais ajouterait plusieurs Mo et des threads de plus.

Le serveur tourne dans le service foreground ; il n'est pas exposé hors du LAN.

## Pourquoi Paho plutôt que HiveMQ ?

- Paho `MqttAsyncClient` est un client Java léger (~300 Ko), sans Netty.
- HiveMQ apporte plus de confort (API réactive) mais embarque Netty : trop lourd pour 2 Go.
- Paho gère reconnexion automatique, LWT, QoS 1, TLS — tout ce dont on a besoin.

## Pourquoi le device owner plutôt que le screen pinning ?

Le screen pinning (API 21) peut être quitté par l'utilisateur (combinaison de touches, redémarrage).
Le device owner + lock task est le seul mécanisme réellement verrouillant sur Android 8.1.
Il impose une réinitialisation d'usine, ce qui est acceptable pour une tablette dédiée.

## Pourquoi `file:///android_asset/` pour les pages locales ?

- Aucune dépendance au serveur HTTP : la page de statut s'affiche même si le service n'est pas prêt.
- `addJavascriptInterface` fonctionne sur ce schéma.
- Le bridge vérifie l'URL courante pour n'autoriser que les pages locales.

L'API HTTP expose aussi `/local/<page>` pour la consultation externe, mais le WebView n'en dépend pas.

## Pourquoi Vosk seul pour la voix ?

- **Hors ligne et sans compte** : Porcupine exige une clé Picovoice et une vérification de
  licence en ligne ; Vosk (Apache 2.0) n'a besoin que d'un modèle téléchargé une fois.
- **Un seul moteur** : le modèle français contient « hey » et « jarvis » ; une grammaire réduite
  suffit pour le mot-clé, et le même modèle comprend ensuite la phrase.
- **Grammaire fermée** : quelques dizaines de phrases connues se reconnaissent bien mieux qu'une
  dictée libre avec un petit modèle, et rien d'imprévu n'est exécuté.
- **Coût** : ~7 Mo d'APK en plus (bibliothèques natives ARM) et un décodage continu. Si le CPU ou
  les faux déclenchements posent problème sur la Tab A, openWakeWord (modèle `hey_jarvis` déjà
  entraîné) pourra filtrer le mot-clé devant Vosk.
- **Modèle hors APK** : 41 Mo téléchargés à la demande, pour que l'APK et les mises à jour OTA
  restent légers et que la voix ne coûte rien tant qu'elle est désactivée.

## Pourquoi un service foreground ?

Sur Android 8+, une app en arrière-plan ne peut pas garder un serveur HTTP et une connexion MQTT
de façon fiable. Le service foreground (notification `IMPORTANCE_MIN`) garantit la survie quand
l'écran est éteint ou l'activité en pause.

La notification est quasi invisible : la barre d'état est de toute façon désactivée par le
device owner.

## Pourquoi un watchdog par AlarmManager ?

`START_STICKY` suffit souvent, mais Samsung peut tuer le processus. Une alarme inexacte toutes
les 5 minutes relance le service s'il a disparu. Ce n'est pas un mécanisme temps réel : le délai
de reprise peut atteindre plusieurs minutes.

## Alternatives écartées

| Alternative | Raison de l'écart |
|---|---|
| Flutter / React Native | Runtime lourd, WebView moins intégrée, APK > 20 Mo |
| WallPanel (fork) | Base intéressante, mais dépendances AndroidX récentes et maintenance incertaine |
| Serveur HTTP dans l'activité | Meurt avec l'écran éteint |
| MQTT seul | Impossible de tester sans broker ; HTTP est indispensable au debug |
| Captures via MediaProjection | Consentement utilisateur à chaque session, service dédié, surdimensionné |

## Dette technique assumée

- Pas de tests automatisés (l'appareil est le test).
- Pas de gestion de la rotation portrait (l'activité est `sensorLandscape`).
- `HttpApiServer` et `MqttManager` partagent l'état via des singletons (`UiHolder`, `KioskRuntime`).
- Le screenshot logiciel peut être noir sur du contenu protégé.
