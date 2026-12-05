# Publier une version (GitHub Actions)

**Problème :** construire l'APK signé sur un runner GitHub et le publier en GitHub Release, sans
dépendre de son poste.

Le workflow est `.github/workflows/build.yml`. Détail des déclencheurs et contrôles :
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

## 2. Publier une version

1. Incrémenter `versionCode` et `versionName` dans `app/build.gradle.kts`.
2. Committer et pousser sur `main` : le workflow construit et teste, l'APK est disponible
   90 jours en artefact (onglet **Actions** → l'exécution → **Artifacts**).
3. Créer le tag **identique** à `versionName`, préfixé de `v` :
   ```bash
   git tag v0.3.3
   git push origin v0.3.3
   ```
4. Le workflow publie la Release `TabKiosk 0.3.3` avec `tabkiosk-0.3.3.apk` et
   `tabkiosk-0.3.3.apk.sha256`. L'empreinte figure aussi dans les notes de la Release.

## 3. Installer la Release sur la tablette (OTA)

Le dépôt étant public, l'APK se télécharge sans authentification :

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
| `Tag vX ≠ versionName Y` | Tag et `versionName` différents | Supprimer le tag (`git push origin :refs/tags/vX`), corriger, retaguer |
| `minSdk ≠ 26` / `targetSdk ≠ 27` | SDK modifié dans `build.gradle.kts` | Revenir aux valeurs imposées (voir `AGENTS.md`) |
| `Keystore was tampered with, or password was incorrect` | Mot de passe erroné | Réenregistrer `KEYSTORE_PASSWORD` / `KEY_PASSWORD` |
| `release already exists` | Tag déjà publié | Nouvelle version (`versionCode` + 1), ne pas réécrire une Release installée |
