# Spécifications — TabKiosk

Ce répertoire contient la **spécification normative** du projet et le **suivi du travail restant**.
Il complète la documentation Diátaxis (`docs/`) sans la remplacer.

| Registre | Emplacement | Répond à |
|---|---|---|
| **Spécifications** (ce dossier) | `specs/` | Que doit faire le système ? Quelles sont les règles ? Que reste-t-il à faire ? |
| **Documentation** | `docs/` | Comment l'utiliser ? Comment dépanner ? Pourquoi ces choix ? |
| **Contexte agents** | `AGENTS.md` | Contraintes, conventions et pièges pour contribuer |

En cas de contradiction : **la spécification fait foi**, puis le code et la documentation sont
corrigés. Une fonctionnalité non décrite ici n'est pas engagée.

## Conventions

- **RFC 2119** : `DOIT` (obligatoire), `NE DOIT PAS` (interdit), `DEVRAIT` (recommandé),
  `PEUT` (optionnel).
- **Identifiants stables** : `FR-<domaine>-<n°>` (fonctionnel), `NFR-<domaine>-<n°>`
  (non fonctionnel), `BUG-<n°>`, `FEAT-<n°>`, `TD-<n°>`, `DOC-<n°>`.
- **Statuts** : `Fait`, `Partiel`, `À faire`, `Planifié`, `Abandonné`.
- **Priorités** : `P0` sécurité ou perte de données, `P1` fiabilité ou usage quotidien,
  `P2` confort, `P3` plus tard.
- **Effort** : `S` (≤ 1/2 journée), `M` (1 à 3 jours), `L` (> 3 jours).

## Index

| Fichier | Contenu | Statut |
|---|---|---|
| [01-produit.md](01-produit.md) | Vision, objectifs, cas d'usage, périmètre, risques | Référence stable |
| [02-exigences-fonctionnelles.md](02-exigences-fonctionnelles.md) | Exigences `FR-*` et critères d'acceptation | Vivant |
| [03-exigences-non-fonctionnelles.md](03-exigences-non-fonctionnelles.md) | Performance, fiabilité, sécurité, compatibilité | Vivant |
| [04-contrats-techniques.md](04-contrats-techniques.md) | Threading, HTTP, MQTT, commandes, état, configuration | Vivant |
| [05-roadmap.md](05-roadmap.md) | Versions, jalons, critères de sortie | Vivant |
| [06-backlog.md](06-backlog.md) | Tâches actionnables : bugs, features, dette, docs | Vivant |

## État global

**Version courante : v0.4.2** (v0.2.0 et v0.4.x recettées ; recette v0.3.0 à v0.3.3 sur la Tab A en attente) — APK release signé, `minSdk 26` / `targetSdk 27`.

- Cœur kiosque, réglages PIN, HTTP, MQTT, device owner, boot/watchdog, pages locales,
  bridge JS, capture d'écran, TTS/bip : **faits**.
- v0.3.1 : barre de 5 raccourcis à gauche (FEAT-031, FEAT-033) ; playlist **retirée** (FEAT-032).
- v0.3.2 : profils de navigation, cookies et sessions séparés, PIN optionnel (FEAT-034).
- v0.3.3 : build de recette OTA, permissions caméra/micro retirées (TD-008).
- Mise à jour depuis Home Assistant : FEAT-035 abandonné, remplacé par un package HA sans code
  dans l'app ([how-to](../docs/how-to/mettre-a-jour-depuis-home-assistant.md)), à recetter.
- OTA et découverte Home Assistant : implémentées (v0.3.0), **à recetter**.
- v0.4.0 : voix locale (« hey jarvis », Vosk seul, grammaire fermée), **faite** (recettée le 2026-12-05).
- v0.4.1 : interface d'administration web `/admin` (FEAT-036) et CPU/Wi-Fi éveillés écran éteint (BUG-017), **faits**.
- v0.4.2 : minuteurs à la voix en surimpression (FEAT-037), **faits**.
- Réveil caméra/mouvement, tests instrumentés : **non faits** (voir [06-backlog.md](06-backlog.md)).
- Points critiques identifiés (P0/P1) : **authentification HTTP fail-open si le token est vide**,
  index de playlist `next`/`prev` incorrect, redémarrage des transports à chaque ouverture de
  l'activité, playlist non arrêtée à la destruction de l'activité.

## Cycle de vie d'une exigence

1. **Proposition** : ajouter la ligne `FR-*` avec statut `Planifié` et priorité.
2. **Acceptation** : critère d'acceptation testable + entrée `FEAT-*` dans le backlog.
3. **Implémentation** : coder, puis passer le statut à `Partiel` ou `Fait`.
4. **Vérification** : exécuter le critère d'acceptation sur la tablette (API 27) ou l'émulateur.
5. **Documentation** : répercuter dans `docs/` (référence + how-to/explication concernés).

Une tâche du backlog ne se ferme que si son critère d'acceptation est vérifié et si les docs
associées sont à jour.

## Règles de maintenance

- Ne pas créer d'exigence sans identifiant ni critère d'acceptation.
- Ne pas cocher `Fait` sans preuve (build + test sur appareil ou émulateur API 27).
- Toute nouvelle commande ou tout nouveau réglage doit apparaître dans
  [04-contrats-techniques.md](04-contrats-techniques.md) **et** dans la référence `docs/`.
- Les chemins de fichiers cités doivent exister ; les noms de classes doivent correspondre au code.
- Le backlog est ordonné : la première section « Prochaines actions » fait foi pour l'ordre.
