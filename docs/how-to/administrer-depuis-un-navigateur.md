# Administrer depuis un navigateur

**Problème :** consulter l'état de la tablette, la piloter ou changer un réglage depuis un PC ou
un téléphone du LAN, sans `curl` ni Home Assistant, et sans toucher la tablette.

Depuis la v0.4.x (FEAT-036). La page est embarquée dans l'APK et servie par l'API HTTP : elle ne
fonctionne que si le **serveur HTTP** est actif.

---

## 1. Ouvrir la page

Dans un navigateur du même réseau :

```text
http://<ip-de-la-tablette>:8080/admin
```

L'IP et le token s'affichent dans les réglages de la tablette (5 taps en haut à gauche → PIN),
ligne `HTTP : http://<ip>:8080` et champ **Token HTTP**.

## 2. Se connecter

Coller le **token HTTP** puis **Se connecter**.

- Sans **Se souvenir**, le token est oublié à la fermeture de l'onglet.
- Avec **Se souvenir**, il reste dans le navigateur : à réserver à un poste personnel.
- Un mauvais token affiche une erreur ; 10 échecs en une minute bloquent l'IP pendant la minute
  (limitation de débit de l'API).

**Se déconnecter** efface le token du navigateur.

## 3. Onglets

| Onglet | Contenu |
|---|---|
| **État** | Version, écran, URL affichée, profil, batterie, réseau, MQTT, voix ; rafraîchi toutes les 5 s |
| **Pilotage** | Écran (allumer, éteindre), page (recharger, accueil, précédent, suivant, afficher une URL), luminosité, volume, bip, message parlé, voix, profil, raccourcis, mise à jour OTA, relance de l'app, redémarrage |
| **Capture** | Image de la page affichée (JPEG réduit), à la demande ou toutes les 10 s |
| **Journaux** | 200 dernières lignes de `/api/logs`, à la demande ou toutes les 5 s |
| **Réglages** | Toute la configuration, par section (Général, HTTP, MQTT et HA, Veille, Voix) |

Les actions qui coupent la tablette (bascule de profil, redémarrage, installation d'un APK)
demandent une confirmation.

## 4. Modifier des réglages

1. Onglet **Réglages** : changer les champs voulus (**Annuler les modifications** recharge les valeurs de la tablette).
2. **Enregistrer** : seules les clés modifiées sont envoyées, puis appliquées par la tablette
   environ une seconde plus tard.
3. Une valeur refusée (port hors plage, URL invalide…) affiche l'erreur et **rien** n'est
   modifié.

Points à savoir :

- **PIN des réglages, mot de passe MQTT, clé client** : la page ne les affiche jamais. Laisser
  vide pour les garder, saisir une valeur pour les remplacer.
- Le **token HTTP**, les raccourcis et les profils ne se règlent pas dans cet onglet : le token
  dans les réglages de la tablette, les raccourcis dans **Pilotage**, les profils par la commande
  `setProfile` ([API HTTP](../reference/api-http.md)).
- Changer le **port HTTP** ou désactiver le serveur HTTP coupe la page : rouvrir sur le nouveau
  port (une confirmation est demandée avant de désactiver).

## 5. Mettre à jour l'application

Onglet **Pilotage** → **Mise à jour (OTA)** : coller l'URL de l'APK et son **SHA-256** (fichier
`.sha256` de la Release GitHub), puis **Installer**. Même contrôle que la commande `update` :
la tablette refuse un APK d'une autre signature ou d'une version plus ancienne. Voir
[Mettre à jour l'application](mettre-a-jour-lapplication.md).

## En cas d'échec

| Symptôme | Cause | Solution |
|---|---|---|
| Page introuvable ou délai dépassé | Serveur HTTP coupé, mauvaise IP ou port | Vérifier `curl http://<ip>:8080/health` et les réglages de la tablette |
| « Token refusé » | Token faux ou changé | Recopier le token depuis les réglages de la tablette |
| « trop de requêtes » (`429`) | Limitation de débit | Attendre une minute ; relever `http_rate_limit` si plusieurs outils interrogent la tablette |
| Capture noire | Contenu accéléré ou protégé | Limite connue, voir [Limites](../explication/limites.md#capture-décran) |
| Retour à l'écran de connexion | La tablette a répondu `401` (token changé) | Se reconnecter avec le nouveau token |

## Sécurité

HTTP en clair : le token circule en clair sur le LAN, comme avec `curl`. Ne jamais exposer le
port 8080 sur Internet. Détails : [Sécurité](../explication/securite.md#interface-dadministration-admin-v04x).
