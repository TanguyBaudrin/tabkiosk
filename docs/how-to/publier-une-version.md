# Publier une version (GitHub Actions)

**Problème :** construire l'APK signé sur un runner GitHub et le publier en GitHub Release, sans
dépendre de son poste ni choisir les numéros de version à la main.

Deux workflows : `.github/workflows/release-please.yml` prépare et crée les Releases,
`.github/workflows/build.yml` construit et contrôle l'APK. Détail des déclencheurs et contrôles :
[Référence des scripts](../reference/scripts.md#intégration-continue-github-actions).

---

## 1. Une seule fois : enregistrer la clé de signature

Le runner doit signer avec **la même clé** que la tablette (device owner). Elle est stockée en
secrets du dépôt, chiffrés par GitHub, jamais affichés dans les journaux, et non transmis aux
pull requests venant d'un fork.

Depuis la racine du dépôt, sur le Mac :

```bash
base64 -i keystore/tabkiosk.jks | gh secret set KEYSTORE_BASE64
gh secret set KEYSTORE_PASSWORD     # saisie masquée : valeur storePassword de keystore.properties
gh secret set KEY_ALIAS             # valeur keyAlias
gh secret set KEY_PASSWORD          # valeur keyPassword
gh secret list
```

> Garder la sauvegarde hors ligne de `keystore/` et `keystore.properties` : les secrets GitHub
> ne sont pas relisibles, ils ne remplacent pas une sauvegarde.

Toujours une seule fois : **Settings → Actions → General → Workflow permissions**, cocher
**Allow GitHub Actions to create and approve pull requests** (release-please ouvre une PR).

## 2. Publier une version (release-please)

1. Écrire les messages de commit en [Conventional Commits](https://www.conventionalcommits.org/fr/) :

   | Préfixe | Effet sur la version (avant 1.0.0) | Rubrique du changelog |
   |---|---|---|
   | `fix:` | correctif `0.3.3 → 0.3.4` | Corrections |
   | `feat:` | correctif aussi `0.3.3 → 0.3.4` | Fonctionnalités |
   | `feat!:` ou pied `BREAKING CHANGE:` | mineure `0.3.3 → 0.4.0` | — |
   | `perf:`, `revert:` | correctif | Performances, Annulations |
   | `docs:`, `chore:`, `ci:`, `build:`, `test:`, `refactor:` | aucune Release, absents du changelog | masquées |

   Seuls les commits qui figurent au changelog déclenchent une PR de release : un changement de
   doc ou de specs ne produit pas de nouvel APK.

   Pour imposer une version (ex. ouvrir la v0.4.0 voix), ajouter au commit le pied
   `Release-As: 0.4.0`.
2. Pousser sur `main`. Chaque push construit et teste l'APK (artefact 90 jours, onglet
   **Actions**) et met à jour la PR **« chore: publier vX.Y.Z »** : `version.txt`,
   `.release-please-manifest.json` et `CHANGELOG.md`.
3. Fusionner cette PR quand la version est prête. release-please crée le tag `vX.Y.Z` et la
   Release avec le changelog ; le job `apk` construit l'APK (dont `versionCode` est dérivé de
   `version.txt`), vérifie le certificat et attache `tabkiosk-X.Y.Z.apk` et son `.sha256`.
   L'empreinte est ajoutée aux notes.

> La PR de release est créée avec le jeton intégré de GitHub : la CI `build` ne s'y déclenche
> pas. Le build complet a lieu juste après la fusion, avant que l'APK soit attaché.

### Sans release-please

Pousser à la main un tag égal à `v<contenu de version.txt>` (`git tag v0.3.3 && git push origin
v0.3.3`) : `build.yml` crée la Release et y attache l'APK. Ne pas mélanger les deux pour une même
version.

## 3. Installer la Release sur la tablette (OTA)

Le dépôt étant public, l'APK se télécharge sans authentification. Le plus simple :

```bash
mise run ota            # dernière Release
mise run ota 0.3.3      # version précise
```

La tâche lit `KIOSK_URL` et `KIOSK_TOKEN` dans `mise.local.toml` (non versionné, voir
[Référence des scripts](../reference/scripts.md#réglages-locaux--miselocaltoml)), récupère
l'empreinte de la Release, lance `update` et suit l'installation. Équivalent manuel :

```bash
V=0.3.3
URL=https://github.com/TanguyBaudrin/tabkiosk/releases/download/v$V/tabkiosk-$V.apk
SHA=$(curl -sL "$URL.sha256" | cut -d' ' -f1)
curl -s -H "X-Token: $TOKEN" -H "Content-Type: application/json" \
     -d "{\"cmd\":\"update\",\"url\":\"$URL\",\"sha256\":\"$SHA\"}" "$KIOSK/api/command"
```

Suite et vérifications : [Mettre à jour l'application](mettre-a-jour-lapplication.md#mise-à-jour-à-distance-ota-depuis-la-v030).

## En cas d'échec

| Message dans le job | Cause | Solution |
|---|---|---|
| `Secrets de signature absents` (avertissement) | Secrets non définis, ou PR depuis un fork | Étape 1 ; aucune Release n'est publiée sans eux |
| `Certificat inattendu` | Secrets d'une autre clé | Réenregistrer `KEYSTORE_BASE64` depuis `keystore/tabkiosk.jks` |
| `Tag vX ≠ versionName Y` | Tag et `version.txt` différents | Supprimer le tag (`git push origin :refs/tags/vX`), corriger, retaguer |
| Aucune PR de release | Option « Allow GitHub Actions to create… » décochée, ou aucun commit `feat`/`fix` depuis la dernière version | Étape 1 ; vérifier le journal du job `release-please` |
| `version.txt : mineure et correctif doivent être ≤ 99` | Version comme `0.3.100` | Passer à la mineure suivante (`Release-As:`) |
| `minSdk ≠ 26` / `targetSdk ≠ 27` | SDK modifié dans `build.gradle.kts` | Revenir aux valeurs imposées (voir `AGENTS.md`) |
| `Keystore was tampered with, or password was incorrect` | Mot de passe erroné | Réenregistrer `KEYSTORE_PASSWORD` / `KEY_PASSWORD` |
| `release already exists` | Tag déjà publié | Publier une nouvelle version, ne pas réécrire une Release installée |
