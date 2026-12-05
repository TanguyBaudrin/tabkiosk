# 05 — Feuille de route

## Principes

1. **Sécurité et intégrité d'abord** : aucun `P0` ouvert ne passe une version.
2. **Petites versions** : une version = un thème, testée sur la Tab A avant la suivante.
3. **Pas de montée de `targetSdk`** sans campagne dédiée (boot, device owner, transports).
4. **La doc et les specs font partie de la livraison**, pas d'un lot ultérieur.
5. **La voix ne commence pas** tant que la stabilité v0.2 n'est pas acquise.

## Vue d'ensemble

| Version | Thème | Objectif | Dépend de |
|---|---|---|---|
| **v0.1.0** | Socle | Kiosque, HTTP/MQTT, device owner, pages locales | — |
| **v0.2.0** | Fiabilité et sécurité | Fermer les P0/P1, supprimer les crashes et reconnexions | v0.1.0 |
| **v0.3.0** | Exploitation | OTA, supervision, découverte HA, confort terrain | v0.2.0 |
| v0.3.1-v0.3.3 | Raccourcis, profils, recette OTA (v0.3.4 abandonnée : package HA) | Voir sections | v0.3.0 |
| **v0.4.0** | Voix locale | Mot-clé + commandes hors-ligne | v0.2.0 |
| **v1.0.0** | Stable | Tests, CI, licences, soak 7 jours, release | v0.3.0, v0.4.0 |

## v0.1.0 — Socle (fait)

**Livré :** WebView plein écran, réglages PIN, API HTTP, MQTT, device owner, boot/watchdog,
écran/luminosité, playlist, pages locales, bridge JS, capture, TTS/bip, docs Diátaxis,
spécifications et backlog.

**Limites assumées :** WebView figée, capture logicielle, watchdog inexact, HTTP en clair,
voix/OTA/HA absents.

## v0.2.0 — Fiabilité et sécurité (fait)

**État (2026-12-02) :** livrée et recettée sur la Tab A. Détail :
[06-backlog.md](06-backlog.md#statut-v020-recette-validée-le-2026-12-02).

**Objectif :** aucun `P0` ouvert, aucun crash connu sur entrée invalide, transports stables.

**Périmètre :**

- `BUG-001` authentification HTTP fail-closed (token vide refusé).
- `BUG-002` `/api/show` valide l'URL et ne crashe jamais.
- `BUG-003` index `next`/`prev` de playlist corrigé, sans saut ni doublon.
- `BUG-004` service idempotent (pas de reconnexion à l'ouverture des réglages).
- `BUG-005` playlist arrêtée à la destruction de l'activité.
- `BUG-006` uptime app distinct de l'uptime device.
- `BUG-007` état écran réel via `PowerManager.isInteractive`.
- `BUG-008` validation du port HTTP.
- `BUG-009` watchdog : périmètre réel et relance de l'activité.
- `BUG-010` arrêt MQTT non bloquant.
- `BUG-011` whitelist de `showPage`.
- `BUG-012` normalisation des chemins `/local/`.
- `BUG-013` limite de corps HTTP.
- `BUG-014` identifiant appareil non vide.
- `BUG-015` moteur TTS unique et libéré.
- `BUG-016` erreur claire pour les commandes non scalaires en GET.
- `FEAT-002` journaux consultables (`/api/logs`).
- `FEAT-006` sortie de kiosque protégée par PIN.

**Critères de sortie :**

1. Tous les `P0` sont `Fait`, aucun `P1` non justifié.
2. `mise run build` et installation propre sur la Tab A.
3. Test manuel : token vide, URL `ftp://`, page inconnue, port invalide, payload MQTT cassé,
   ouverture/fermeture des réglages, reboot, coupure Wi-Fi.
4. Aucune reconnexion MQTT lors de l'ouverture des réglages.
5. Docs et specs à jour ; `DOC-006` fermé.

## v0.3.0 — Exploitation (code livré, recette en attente)

**État (2026-12-02) :** tout le périmètre est implémenté, documenté et compile en release
(`versionName 0.3.0`). Statut `À recetter` : critères de sortie 1 à 3 à vérifier sur la Tab A
(OTA, découverte HA, export/import). Cas de test : [06-backlog.md](06-backlog.md#statut-v030).

**Objectif :** administrer la tablette sans USB et l'intégrer proprement à la domotique.

**Périmètre :**

- `FEAT-015` mise à jour de l'APK pilotée par HTTP/MQTT (`PackageInstaller`).
- `FEAT-016` découverte MQTT Home Assistant.
- `FEAT-003` export/import de configuration.
- `FEAT-004` redémarrage distant (device owner).
- `FEAT-005` blocage de la désinstallation.
- `FEAT-007` veille programmable.
- ~~`FEAT-009` démarrage automatique de la playlist~~ (abandonné en v0.3.1, FEAT-032).
- `FEAT-011` paramètres natifs de `showPage`.
- `FEAT-012` options de capture (échelle, JPEG).
- `FEAT-013` contrôle du volume.
- `FEAT-017` token en temps constant + limitation de débit.
- `FEAT-018` CA personnalisée pour MQTT TLS.
- `FEAT-014` liste blanche d'URLs configurable.

**Critères de sortie :**

1. Mise à jour OTA testée avec la même signature, device owner conservé.
2. Découverte HA validée sur une instance locale.
3. Export → reset logique → import restaure la configuration.
4. Les nouvelles routes et commandes sont dans les trois docs de référence.
5. Aucun `P0`/`P1` rouvert.

## v0.3.1 — Raccourcis (code livré, recette en attente)

**État (2026-12-02) :** implémenté, documenté, build release OK (`versionName 0.3.1`,
`versionCode 4`), 21 tests JVM verts. Statut `À recetter` sur la Tab A.

**Objectif :** remplacer la rotation automatique (playlist) par une navigation choisie.

**Périmètre :**

- `FEAT-031` barre de 5 raccourcis à gauche (URL + libellé, favicon), commande `shortcut`,
  état `shortcuts`, boutons Home Assistant.
- `FEAT-033` réglages des raccourcis modifiables depuis Home Assistant (`setShortcut`).
- `FEAT-032` suppression de la playlist : commandes, réglages, état, entité HA
  (`FEAT-009` abandonné, FR-PL-08 retirée).

**Critères de sortie :**

1. Barre conforme à FR-SC-01 à FR-SC-09 sur la Tab A.
2. Anciennes commandes playlist ⇒ `400` ; ancien export importé sans erreur.
3. Entité HA `switch/playlist` disparue, boutons `shortcut_<n>` fonctionnels, champs
   « Raccourci n : URL / libellé » modifiables sans reconnexion MQTT.

## v0.3.2 — Profils de navigation (code livré, recette en attente)

**État (2026-12-05) :** implémenté, documenté, build release OK (`versionName 0.3.2`,
`versionCode 5`), 25 tests JVM verts. Statut `À recetter` sur la Tab A.

**Objectif :** plusieurs personnes gardent chacune leurs sessions web (TidyQuest…) sans ressaisir
leurs identifiants ; tous les autres réglages restent communs.

**Périmètre :**

- `FEAT-034` profils (« Commun » + 5), PIN 4 chiffres optionnel, bouton en bas de la barre,
  bascule par redémarrage de l'app (échange du dossier `app_webview`), gestion par les réglages et
  par commande (`profile`, `setProfile`, `deleteProfile`), `select` Home Assistant.

**Critères de sortie :**

1. FR-PRF-01 à FR-PRF-08 vérifiées sur la Tab A.
2. Bascule ≤ 5 s, lock task conservé, aucun lanceur visible.
3. Sessions d'avant la mise à jour retrouvées dans « Commun ».

## v0.3.3 — Build de recette OTA (publiée, refus OTA à recetter)

**État (2026-12-05) :** build release OK (`versionName 0.3.3`, `versionCode 6`), 25 tests JVM
verts. Seul changement fonctionnel : `TD-008` (`CAMERA`, `RECORD_AUDIO` et les `uses-feature`
caméra/micro retirés du manifeste). Sert d'APK cible pour recetter FEAT-015 depuis 0.3.2.
Publiée par la CI (Release `v0.3.3`) et installée par OTA sur la Tab A le 2026-12-05.

**Critères de sortie :**

1. ✅ OTA 0.3.2 → 0.3.3 par `update` : installée sans confirmation, device owner et lock task conservés (2026-12-05).
2. Refus vérifiés : APK debug (`signature mismatch`), mauvais `sha256`, retour à 0.3.2 (`downgrade refused`).
3. ✅ `aapt2 dump badging` : aucune permission `CAMERA`/`RECORD_AUDIO`.

## v0.3.4 — Mise à jour depuis Home Assistant (abandonnée le 2026-12-05)

**Décision :** pas de code dans l'app. `FEAT-035` (manifeste, `checkUpdate`, entité `update`
publiée par la tablette) est remplacé par un package Home Assistant : capteur REST sur la
dernière GitHub Release, entité MQTT `update` déclarée dans HA, automatisation qui envoie
`update {url, sha256}` sur **Installer**. Voir
[Mettre à jour depuis Home Assistant](../docs/how-to/mettre-a-jour-depuis-home-assistant.md).

**Critères de recette (FR-SYS-12, FR-SYS-13) :**

1. Release plus récente publiée ⇒ carte HA « Mise à jour disponible » avec les notes.
2. **Installer** ⇒ OTA réussie, device owner conservé, entité revenue à `off`.
3. 24 h sans action ⇒ version installée inchangée.

## v0.4.0 — Voix locale (fait)

**État (2026-12-05) :** implémenté, documenté, build release OK (APK ~7,5 Mo), tests JVM verts
(34). Reconnaissance vérifiée sur PC avec le vrai modèle français et de la parole de synthèse
(mot-clé seul puis phrase, phrase d'une traite, phrase hors grammaire, phrase sans mot-clé,
« Jarvis » dans une phrase ordinaire). **Recettée sur la Tab A le 2026-12-05.**

**Objectif :** « hey jarvis » + commandes fermées, **100 % hors-ligne** (seul le modèle est
téléchargé, une fois).

**Décisions (2026-12-05) :** Vosk seul (Porcupine écarté : clé et vérification de licence en
ligne) ; mot-clé « hey jarvis » (au lieu de « ok tablette ») ; modèle téléchargé à la demande et
vérifié par SHA-256, hors APK. openWakeWord reste l'option si le CPU ou les faux déclenchements
posent problème.

**Périmètre :**

- `FEAT-025` mot-clé local (Vosk, grammaire réduite).
- `FEAT-026` reconnaissance Vosk FR à grammaire fermée.
- `FEAT-027` indicateur d'écoute visible.
- `FEAT-028` publication des transcriptions sur `<base>/event`.
- `FEAT-029` réglages voix (off par défaut, seuil, grammaire, modèle), commande `voice`, entités HA.
- `FEAT-030` réponses TTS optionnelles.

**Critères de sortie :**

1. Aucun paquet audio ne quitte l'appareil (vérification réseau : seul le zip du modèle).
2. Mot-clé détecté en ≤ 1 s, faux positifs acceptables en environnement calme.
3. 30 phrases de grammaire reconnues avec un taux utile en champ proche.
4. Voyant d'écoute visible et désactivation immédiate.
5. CPU/mémoire compatibles avec le heartbeat et le WebView.
6. Toutes les exigences `FR-VOI-*` vérifiées.

## Minuteurs (FEAT-037, fait)

**État (2026-12-05) :** livrés en v0.4.2, recettés sur la Tab A.

**Objectif :** minuteurs de cuisine à la voix, visibles par-dessus n'importe quelle page.

**Décisions (2026-12-05) :** pas de reconnaissance de nombre libre (grammaire fermée) : ~320
phrases générées, une par durée et formulation ; une seule commande `timer` pour tous les
canaux ; sonnerie de 2 min au plus ; aucune entité Home Assistant dédiée (état `timers` et
événement `timer` suffisent pour l'instant).

**Critères de sortie :** `FR-TIM-01` à `FR-TIM-07` vérifiées sur la Tab A ; pas de hausse
notable des faux réveils de la voix.

## v1.0.0 — Stable

**Objectif :** pouvoir oublier la tablette pendant des mois.

**Périmètre :**

- `TD-001` tests unitaires (routeur, validation d'URL, raccourcis, schéma d'état).
- `TD-002` tests instrumentés sur émulateur API 27 + Tab A.
- `TD-003` CI : build release + `apksigner verify`.
- `TD-004` dépôt Git initialisé, historique propre.
- `TD-005` journalisation structurée.
- `TD-006` modèle de commandes typé.
- `TD-009` licences tierces.
- `TD-010` versioning et changelog.
- `TD-011` passe accessibilité.
- `TD-014` captures d'écran dans la doc.

**Critères de sortie :**

1. Soak test de 7 jours sans intervention, 0 crash, mémoire stable.
2. Reprise après reboot, coupure réseau, mise à jour.
3. Couverture des chemins critiques par tests automatisés.
4. Build reproductible depuis un clone neuf (`mise install` + `mise run build`).
5. Documentation, specs et backlog alignés sur la version.

## Ordre indicatif des sprints (v0.2)

| Sprint | Thème | Tâches |
|---|---|---|
| 1 | Fermer l'accès | BUG-001, BUG-008, BUG-012, BUG-013, BUG-014 |
| 2 | Stabilité | BUG-004, BUG-005, BUG-002, BUG-010, BUG-009 |
| 3 | Cohérence | BUG-003, BUG-006, BUG-007, BUG-011, FEAT-002 |
| 4 | Terrain | FEAT-006, BUG-015, BUG-016, puis documentation et recette v0.2 |

## Définition de « terminé » (commune)

- Code compilé en release, installé et testé sur la Tab A (ou émulateur API 27).
- Critère d'acceptation de la tâche vérifié et noté dans le backlog.
- `specs/` mis à jour (statut, contrat si nécessaire).
- `docs/` mis à jour (référence + how-to/explication concernés).
- Aucun secret, keystore ou artefact de build ajouté au dépôt.

## Hors feuille de route

- Multi-écrans et multi-WebView.
- Mode portrait.
- HTTPS sur l'API locale.
- Application compagnon iOS/Android.
- Comptes utilisateurs et synchronisation cloud.
