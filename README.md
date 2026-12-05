# TabKiosk

Application Android maison de type **kiosque web** pour transformer une Galaxy Tab A (2016)
sous Android 8.1 en tablette domotique pilotable à distance — une alternative légère et
open source à Fully Kiosk.

> État : **v0.4.2**. v0.2.0 et v0.4.x recettées ; recette v0.3.x sur la Tab A en attente : voir
> [specs/06-backlog.md](specs/06-backlog.md).
> Voix locale : « Hey Jarvis » + phrases d'une grammaire fermée, reconnues hors ligne par Vosk — voir
> [Utiliser la voix](docs/how-to/utiliser-la-voix.md). Minuteurs à la voix en surimpression — voir
> [Utiliser les minuteurs](docs/how-to/utiliser-les-minuteurs.md).

## Ce que fait l'application

- **WebView plein écran** immersive, avec keep-awake, luminosité réglable et page de secours hors ligne.
- **Deux canaux de pilotage** : API HTTP locale protégée par token et client **MQTT** (Mosquitto auto-hébergé).
- **Barre de raccourcis** à gauche : jusqu'à 5 boutons vers des URL fixes, avec favicon et libellé,
  réglés dans les réglages (pas de barre si aucun raccourci).
- **Profils de navigation** : chacun garde ses cookies et sessions (plus besoin de ressaisir ses
  identifiants), PIN à 4 chiffres optionnel, bouton en bas de la barre ; réglages communs.
- **Commandes distantes** : afficher une URL, revenir/avancer, ouvrir un raccourci, écran on/off,
  luminosité, injection JavaScript (optionnelle), synthèse vocale, bip, capture d'écran.
- **Mode kiosque dur** via *device owner* : lock task, HOME forcé sur l'app, barre d'état et
  keyguard désactivés, relance au boot.
- **Pages locales** : statut, veille, hors ligne, alerte.
- **Voix hors ligne** (désactivée par défaut) : « Hey Jarvis » puis une phrase d'une grammaire
  fermée, reconnue sur la tablette par Vosk ; commande locale et/ou événement MQTT pour Home
  Assistant, point d'écoute visible à l'écran.
- **Réglages protégés par PIN**, accessibles en tapant 5 fois dans le coin supérieur gauche ;
  sortie temporaire du kiosque par le même PIN.
- **Interface d'administration web** (`http://<ip>:8080/admin`) : état, pilotage, capture, journaux
  et réglages depuis un navigateur du LAN, avec le token HTTP.
- **Journaux consultables à distance** (`GET /api/logs`, 200 dernières lignes).
- **Exploitation sans câble** : mise à jour OTA de l'APK (même signature), export/import de la
  configuration, redémarrage distant, découverte **Home Assistant**, volume, veille programmée,
  liste blanche d'URLs, MQTT TLS avec CA privée.

## Contraintes assumées

| Sujet | Choix | Pourquoi |
|---|---|---|
| Android | `minSdk 26`, `targetSdk 27`, `compileSdk 35` | Cible réelle : Android 8.1 (API 27), sans les contraintes des SDK récents |
| UI | Views XML, **pas d'AndroidX ni Compose** | 2 Go de RAM, APK < 1 Mo, démarrage rapide |
| WebView | WebView système | Dernière version disponible pour Android 8.1, à vérifier sur l'appareil |
| Transport | HTTP local + MQTT | Pas de cloud, pas de port forwarding, intégration domotique simple |

## Démarrage rapide

```bash
cd ~/Dev/perso/tab-kiosk
mise install                 # Java 21, Gradle 8.10.2, SDK Android (déjà provisionné)
mise run build               # APK signé : app/build/outputs/apk/release/app-release.apk
mise run install             # adb install -r sur la tablette branchée en USB
```

Ensuite, sur la tablette :

1. Ouvrir **TabKiosk**.
2. Taper **5 fois** dans le coin supérieur gauche → PIN par défaut `1234`.
3. Renseigner l'**URL de démarrage**, éventuellement le broker MQTT, puis *Enregistrer*.

Le mode kiosque dur (device owner) se prépare une seule fois sur une tablette réinitialisée :
voir le tutoriel [Mode kiosque et device owner](docs/tutoriels/02-mode-kiosque-device-owner.md).

## Documentation

La documentation suit la méthode [Diátaxis](https://diataxis.fr/) : quatre sections, quatre usages.

| Je veux… | Section | Point d'entrée |
|---|---|---|
| Apprendre pas à pas | **Tutoriels** | [Premier lancement](docs/tutoriels/01-premier-lancement.md) |
| Résoudre un problème précis | **How-to** | [Piloter en MQTT](docs/how-to/piloter-en-mqtt.md) |
| Connaître un détail exact | **Référence** | [Commandes](docs/reference/commandes.md) |
| Comprendre les choix | **Explication** | [Architecture](docs/explication/architecture.md) |

Index complet : [docs/README.md](docs/README.md).

La **spécification normative** (exigences, contrats techniques, roadmap) et le **backlog** vivent
dans [`specs/`](specs/README.md). Les docs expliquent l'usage ; les specs disent ce qui doit être
vrai et ce qui reste à faire.

## Structure du dépôt

```
tab-kiosk/
├── mise.toml                  # environnement de dev (Java, Gradle, SDK Android)
├── app/                       # application Android (Kotlin)
│   └── src/main/
│       ├── java/com/tanguy/tabkiosk/
│       │   ├── core/          # config, état, routeur de commandes, raccourcis, profils
│       │   ├── net/           # serveur HTTP (NanoHTTPD) + client MQTT (Paho)
│       │   ├── service/       # service foreground (HTTP + MQTT)
│       │   ├── admin/         # device admin / device owner
│       │   ├── boot/          # boot + watchdog
│       │   └── ui/            # activité kiosque + réglages
│       └── assets/local/      # pages HTML locales
├── scripts/                   # build, install, setup-device, kioskctl
├── docs/                      # documentation Diátaxis (usage)
├── specs/                     # spécifications, contrats, roadmap, backlog
└── AGENTS.md                  # contexte projet pour les agents IA
```

## Feuille de route

| Phase | Contenu | État |
|---|---|---|
| 0 | Environnement mise + SDK | ✅ |
| 1 | WebView kiosque + réglages + API HTTP | ✅ |
| 2 | Device owner, écran, boot, watchdog, MQTT | ✅ |
| 3 | Pages locales, JS, screenshot, TTS (playlist retirée en v0.3.1) | ✅ |
| 3.1 | Barre de 5 raccourcis avec favicons, commandes `shortcut` / `setShortcut` | ✅ (recette en attente) |
| 3.2 | Profils de navigation (cookies séparés, PIN), commandes `profile` / `setProfile` / `deleteProfile` | ✅ (recette en attente) |
| 4 | Voix locale (Vosk FR, « Hey Jarvis »), minuteurs, administration web `/admin` | ✅ |
| — | Réveil caméra/mouvement, découverte MQTT HA, MAJ APK embarquée | ⏳ |

Détail des versions, critères de sortie et tâches : [specs/05-roadmap.md](specs/05-roadmap.md) et
[specs/06-backlog.md](specs/06-backlog.md).

## Sécurité en une ligne

L'API HTTP n'écoute que sur le LAN et exige un token ; MQTT utilise les identifiants du broker
(TLS possible via `ssl://`) ; l'injection JS est désactivée par défaut ; le bridge JavaScript
n'est accessible que depuis les pages locales. Voir [Sécurité](docs/explication/securite.md).
