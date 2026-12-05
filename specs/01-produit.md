# 01 — Produit

## Problème

Une Galaxy Tab A 2016 (Android 8.1, 2 Go de RAM) doit servir d'écran mural domotique :
afficher un dashboard web en permanence, rester allumée, et changer de page selon les événements
de la maison. Fully Kiosk fonctionne mais impose ses limites, son ergonomie et sa licence.

## Vision

Une application **légère, auditable et pilotable** qui transforme la tablette en borne d'affichage
fiable, intégrée au réseau local, sans cloud ni compte Google, et qui reste utilisable même quand
le serveur domotique est indisponible.

## Objectifs

| ID | Objectif | Mesure |
|---|---|---|
| O1 | Afficher une URL en plein écran, sans interaction | Aucune barre système visible ; reprise après reboot |
| O2 | Piloter à distance sans dépendre d'un cloud | Commande exécutée en < 1 s sur le LAN, via HTTP ou MQTT |
| O3 | Résister aux coupures réseau et aux redémarrages | Service et activité relancés ; état `offline` détectable |
| O4 | Verrouiller la tablette en usage mural | HOME, RECENT, barre d'état et keyguard neutralisés (device owner) |
| O5 | Rester maintenable sur un appareil ancien | APK < 2 Mo, pas d'AndroidX, build reproductible avec `mise` |

## Non-objectifs

- Publication sur le Play Store ou distribution à des tiers.
- Support d'Android récent, de tablettes autres que la cible, ou du mode portrait.
- Remplacement complet de Fully Kiosk (réveil caméra avancé, admin web riche, multi-onglets).
- Cloud, compte utilisateur, télémétrie, mise à jour automatique depuis un serveur tiers.
- Traitement du langage naturel en ligne : la voix, si elle arrive, reste **locale**.

## Rôles

| Rôle | Description | Besoins |
|---|---|---|
| Administrateur | Tanguy | Installer, configurer, dépanner, mettre à jour |
| Habitant | Personnes à la maison | Voir l'écran, éventuellement parler à la tablette (phase 4) |
| Système domotique | Mosquitto, scripts, Node-RED | Publier des commandes, lire l'état, détecter l'absence |

## Cas d'usage

| ID | Cas | Acteur | Scénario | Succès |
|---|---|---|---|---|
| UC-01 | Afficher le dashboard au démarrage | Système | La tablette boote, TabKiosk se lance, charge l'URL de démarrage | Dashboard visible sans intervention |
| UC-02 | Changer de page depuis la domotique | Système | Publication MQTT `showUrl` ou appel HTTP `/api/show` | La page change en < 1 s |
| UC-03 | Passer d'un tableau de bord à l'autre | Occupant | Raccourcis configurés, appui sur un bouton de la barre de gauche (ou commande `shortcut`) | Page affichée, bouton surligné (la rotation par playlist est retirée en v0.3.1) |
| UC-09 | Retrouver ses sessions web | Occupant | Appui sur le bouton de profil en bas de la barre, choix de son profil, PIN éventuel | App relancée sur son profil, déjà connecté à ses sites (cookies propres au profil) |
| UC-04 | Éteindre l'écran la nuit | Système | Commande `screenOff`, puis `screenOn` le matin | Écran éteint/allumé, activité intacte |
| UC-05 | Ajuster la luminosité | Système | Commande `brightness` | Luminosité appliquée et mémorisée |
| UC-06 | Afficher une alerte | Système | `showUrl` vers `alert.html?title=…&msg=…` | Message lisible en plein écran |
| UC-07 | Vérifier l'état | Admin | `GET /api/state` ou topic `state` | URL, écran, batterie, IP, erreurs |
| UC-08 | Redémarrer après plantage | Système | Watchdog ou reboot | Application revenue au premier plan |
| UC-09 | Configurer sans réinstaller | Admin | 5 taps + PIN → réglages | Nouvelle config appliquée |
| UC-10 | Parler à la tablette (v0.4.0) | Habitant | Mot-clé « hey jarvis » puis phrase d'une grammaire fermée | Commande locale et/ou texte reconnu publié en MQTT |

## Périmètre

### Inclus en v1

- Affichage WebView plein écran, navigation de base, page hors ligne.
- Réglages persistants protégés par PIN.
- API HTTP locale authentifiée et client MQTT.
- Commandes d'affichage, d'écran, de raccourci, d'audio et d'administration.
- Barre de 5 raccourcis à gauche, avec favicons.
- Profils de navigation (cookies/sessions séparés, PIN optionnel), réglages communs.
- Device owner : lock task, HOME, barre d'état, keyguard, relance au boot.
- Pages locales embarquées : statut, veille, hors ligne, alerte.
- Capture d'écran à la demande.
- Documentation Diátaxis et spécifications.

### Exclu (assumé)

- Voix, réveil caméra/mouvement, OTA de l'APK, découverte Home Assistant : **hors v0.1.0**,
  planifiés ou non engagés (voir [05-roadmap.md](05-roadmap.md)).
- Multi-écrans, multi-WebView, mode portrait.
- HTTPS sur l'API locale, comptes multi-utilisateurs avec réglages propres, chiffrement des
  préférences et des données des profils.

## Hypothèses

1. La tablette est dédiée, réinitialisable, et le device owner est acceptable.
2. Le broker Mosquitto est joignable sur le LAN, avec identifiants dédiés.
3. Le réseau local est de confiance ; l'API n'est jamais exposée sur Internet.
4. Le dashboard cible reste compatible avec le WebView d'Android 8.1.
5. L'administrateur dispose d'un Mac avec `mise` et d'un câble USB.

## Contraintes

| Contrainte | Impact |
|---|---|
| Android 8.1 / API 27 | Pas de foreground service types, pas de restrictions Android 12+ ; WebView figée |
| 2 Go de RAM | Une seule WebView, pas de dépendance lourde, captures économes |
| Non rootée | Device owner est le seul levier de verrouillage fort |
| Écran mural | Lisibilité, contraste, pas de dialogue système intempestif |
| Réseau local | HTTP en clair acceptable, TLS MQTT optionnel |
| Langue française | Interface, doc et messages d'erreur en français |

## Indicateurs de succès

| Indicateur | Cible |
|---|---|
| Démarrage à froid jusqu'au dashboard | ≤ 10 s sur la Tab A |
| Latence commande LAN | ≤ 1 s (p95) |
| Fonctionnement sans intervention | ≥ 7 jours (hors mise à jour) |
| Reprise après coupure réseau | ≤ 30 s après retour du broker/Wi-Fi |
| Taille APK release | ≤ 2 Mo |
| Fuite de wake lock | 0 après 24 h |

## Risques

| Risque | Impact | Mitigation |
|---|---|---|
| WebView d'Android 8.1 obsolète | Pages modernes cassées, failles | Pages légères, pages locales, réseau de confiance |
| Perte du keystore | Plus de mise à jour possible | Sauvegarde hors dépôt, documentée |
| Device owner irréversible | Tablette verrouillée à vie | Décision explicite avant activation, reset documenté |
| Token HTTP divulgué | Prise de contrôle sur le LAN | Token long, rotation, VLAN IoT, pas d'exposition WAN |
| Broker MQTT indisponible | Pas de pilotage distant | HTTP local en secours, état `lastError` |
| Optimisation batterie Samsung | Watchdog retardé | Test terrain, réglages batterie documentés |
| Pages distantes malveillantes | Attaque du WebView | Bridge limité aux pages locales, navigation surveillée |

## Glossaire

| Terme | Définition |
|---|---|
| Kiosque | Application plein écran qui empêche l'utilisateur d'en sortir |
| Device owner | Propriétaire de l'appareil Android, seul rôle autorisé à verrouiller HOME/barre d'état |
| Lock task | Mode Android de verrouillage d'une application (screen pinning renforcé) |
| Base topic | Préfixe MQTT `tabkiosk/<deviceId>`, surchargeable |
| LWT | Last Will and Testament MQTT : message `offline` publié par le broker si le client disparaît |
| Bridge JS | Objet `window.TabKiosk` exposé aux pages locales |
| Raccourci | Bouton de la barre de gauche ouvrant une URL fixe (5 emplacements) |
| Playlist | Rotation d'URLs à durée fixe — retirée en v0.3.1 |
| Profil | Jeu de données de navigation (cookies, localStorage) propre à une personne ; « Commun » par défaut |
| Page locale | Page HTML embarquée dans l'APK (`assets/local/`) |
