# Explication — Limites connues

Cette page liste ce que TabKiosk **ne fait pas** ou fait imparfaitement en v0.3.0.
Elle sert à éviter les fausses attentes et à cadrer les contributions.

## WebView figée

Android 8.1 ne recevra plus de mises à jour de WebView. La dernière version publiée pour cette
branche est **138.0.7204.181** (Chrome 139 et suivants exigent Android 10). La tablette de
référence a été mise à jour manuellement vers cette version ; une tablette qui n'a jamais été
mise à jour peut encore avoir un WebView bien plus ancien (Chrome 69 sur une installation 2019).
Le WebView est un composant système : il se met à jour sur l'appareil, pas via Gradle. Voir
[Mettre à jour le WebView](../how-to/mettre-a-jour-webview.md).

Conséquences :

- Les dashboards modernes (Home Assistant récent, applications React récentes) peuvent ne pas
  rendre ou être très lents.
- Les API web récentes (WebGPU, certaines API CSS) sont absentes.
- La sécurité du moteur n'est plus corrigée.

Recommandation : privilégier des pages légères, ou les pages locales embarquées.
Vérifier la version dans les réglages (`WebView : …`).

## Capture d'écran

`/api/screenshot` dessine le WebView dans un Bitmap (`webView.draw`). Cela ne capture pas :

- les surfaces vidéo protégées (DRM) ;
- certains contenus accélérés matériellement ;
- les dialogues système.

Une capture peut donc être noire ou partielle. Ce n'est pas un bug de transport.

## Réveil au mouvement / caméra

Non implémenté. Les permissions `CAMERA` et `RECORD_AUDIO` ne sont plus déclarées depuis la
v0.3.3 : elles seront ajoutées avec cette fonction. Le réveil se fait par `screenOn`/`wake` à distance.

Piste : `TYPE_SIGNIFICANT_MOTION` (si capteur présent) ou analyse d'images caméra frontale,
comme le fait WallPanel.

## Voix

Depuis la v0.4.0 : mot-clé « hey jarvis » et grammaire fermée, **Vosk seul**, hors ligne.

- **Un seul moteur pour le mot-clé et les phrases.** Vosk décode en continu avec une grammaire
  réduite (« hey jarvis », « hey jarvis + phrase », `[unk]`). C'est plus simple qu'un détecteur
  dédié (Porcupine, openWakeWord) mais plus coûteux en CPU et moins robuste au bruit. À mesurer
  sur la Tab A ; un détecteur dédié pourra s'ajouter devant Vosk si besoin.
- **Grammaire non stricte.** Vosk peut renvoyer un mélange de mots de la grammaire
  (« je hey ferme les volets »). L'app n'accepte que le texte exact « mot-clé » ou
  « mot-clé + phrase » ; tout le reste est ignoré.
- **Confiance par mot.** Un mot-clé entendu avec une confiance sous le seuil est ignoré sans
  réponse (une phrase ordinaire qui contient « Jarvis » ne doit rien déclencher). Seuil par
  défaut 70 %, à ajuster en recette.
- **Délai.** Vosk rend le résultat après un court silence (détection de fin de phrase en mode
  « court ») : le point rouge apparaît après « Hey Jarvis », pas pendant.
- **Vocabulaire fixe.** Les mots doivent exister dans le modèle ; pas de chiffres ni de noms
  propres absents du vocabulaire.
- **Micro de champ proche, pas d'annulation d'écho** : la musique ou la TTS de la tablette
  gênent la reconnaissance ; pas d'indicateur micro système sur Android 8.1, d'où le point de
  l'app.
- **Mémoire et taille.** Modèle ~66 Mo sur disque et plusieurs dizaines de Mo en mémoire quand la
  voix est active ; APK de ~7,5 Mo (bibliothèques natives ARM 32 et 64 bits) au lieu de ~0,8 Mo.
  Pas de voix sur émulateur x86.
- **Minuteurs : durées fixes à la voix.** Faute de reconnaissance de nombre libre, seules les
  durées de la grammaire intégrée sont comprises (secondes rondes, 1 à 60 minutes, quarts et
  demi-heures, 1 à 4 heures). Les nombres proches se confondent (« dix »/« onze »,
  « quinze »/« seize ») : la carte à l'écran et la réponse vocale permettent de le voir. Les
  ~320 phrases ajoutées rendent la grammaire plus large : à surveiller en recette (faux
  réveils, phrases acceptées à tort).
- **Minuteurs : sonnerie limitée.** Bips sur le flux alarme, 2 minutes au plus, puis le minuteur
  est retiré ; pas de sonnerie si l'app a été arrêtée de force (`force-stop` annule les alarmes).
  Le décompte affiché n'apparaît pas dans les captures (`/api/screenshot` ne dessine que la
  WebView).
- **Téléchargement du modèle.** Seul accès réseau de la voix : le zip, vérifié par SHA-256. Les
  modèles et Vosk sont sous licence Apache 2.0.

## Raccourcis
## Raccourcis

- 5 boutons maximum, largeur de barre fixe (72 dp) prise sur la page affichée.
- Favicons : SVG non pris en charge (`BitmapFactory`), certificats auto-signés refusés par la
  récupération directe, première récupération impossible hors réseau ⇒ pastille avec une lettre
  jusqu'à la première visite de la page.
- Le surlignage compare l'origine (schéma, hôte, port) : deux raccourcis sur le même hôte
  surlignent le premier, sauf correspondance exacte de l'URL.
- Édition depuis HA : URL limitée à 255 caractères (limite des entités `text`) ; quiconque accède
  à HA ou au broker peut changer les raccourcis (la liste blanche s'applique toujours).
- La playlist (rotation automatique) a été retirée en v0.3.1.

## Profils de navigation

- **Changer de profil redémarre l'app** (~3 s) : page rechargée, MQTT `offline` puis `online`,
  API HTTP indisponible quelques secondes. C'est le prix d'une isolation complète sur Android 8.1
  (voir [Architecture](architecture.md#profils-de-navigation)).
- Le **PIN de profil** (4 chiffres) dissuade, il ne chiffre rien : les données des profils sont
  stockées en clair dans le sandbox de l'app, comme dans tout navigateur. Quiconque a le PIN des
  réglages, le token HTTP ou l'accès au broker peut changer de profil **sans PIN de profil**.
- Pas de retour automatique sur « Commun » : la session du dernier utilisateur reste ouverte
  jusqu'à la prochaine bascule.
- Isolés : cookies, localStorage, IndexedDB, cache HTTP. Partagés : favicons des raccourcis,
  réglages, journaux.
- Un site qui ne pose qu'un cookie de session (sans expiration) peut demander une reconnexion
  après une bascule ou un redémarrage.
- L'espace disque croît avec le nombre de profils (un dossier WebView chacun, quelques Mo à
  quelques dizaines de Mo).

## Mise à jour de l'application

- Pas d'OTA intégrée. Mise à jour par `adb install -r` ou installation manuelle.
- Une mise à jour pilotée par MQTT/HTTP (téléchargement + `PackageInstaller`) est sur la feuille
  de route, mais complexe avec le device owner.

## Device owner

- Irréversible sans réinitialisation d'usine.
- `adb uninstall` échoue tant que l'app est device owner.
- Si le keystore est perdu, plus aucune mise à jour n'est possible.

## Performances

- 2 Go de RAM : une seule WebView, pas de multi-onglets.
- Les pages très riches (cartes 3D, animations lourdes) saccadent.
- Le screenshot et le heartbeat passent par le thread principal : éviter les commandes en rafale.

## Réseau et transports

- HTTP en clair, sans HTTPS. À réserver au LAN.
- Pas de découverte mDNS : l'IP doit être connue ou réservée.
- Pas de découverte MQTT Home Assistant (`homeassistant/.../config`).
- Un seul broker, une seule connexion.
- Écran éteint, le service garde le **CPU et le Wi-Fi éveillés** (wake lock partiel et verrou
  Wi-Fi, depuis la correction BUG-017) : la tablette reste joignable et disponible dans Home
  Assistant, et le mot-clé vocal peut rallumer l'écran. Contrepartie : plus de consommation
  qu'une tablette en veille profonde ; prévu pour un écran mural sur secteur.

## Interface

- Orientation forcée `sensorLandscape`.
- Une seule activité kiosque ; les réglages s'ouvrent par-dessus.
- Les pages locales sont en français, sans internationalisation.

## Robustesse

- Le watchdog est une alarme **inexacte** de 5 minutes : la reprise n'est pas immédiate.
- Le watchdog relance l'activité seulement si **Lancer au démarrage** est actif, et ne peut rien
  après un `force-stop` (alarmes annulées par Android).
- La veille programmée est évaluée toutes les 30 s : précision d'environ une demi-minute.
- Sans administrateur d'appareil, la veille (programmée ou par inactivité) ne fait que baisser
  la luminosité.
- La liste blanche ne filtre que la navigation de la frame principale, pas les sous-ressources.
- Mise à jour OTA : pas de reprise d'un téléchargement interrompu ; sans device owner, une
  confirmation à l'écran est nécessaire.
- Clés client MQTT : PKCS#8 non chiffré uniquement.
- La découverte HA expose un jeu fixe d'entités ; l'URL affichée est tronquée à 255 caractères
  dans l'entité texte.
- Les journaux de `/api/logs` sont en mémoire (200 lignes) et perdus au redémarrage du processus.
- Samsung peut appliquer des optimisations batterie qui retardent la relance.
- Aucun test automatisé : la validation se fait sur l'appareil.

## Sécurité

Voir [Sécurité](securite.md) : token stocké en clair, pas de limitation de débit, WebView non corrigée, PIN non chiffré,
permissions caméra/micro déclarées mais inutilisées.
