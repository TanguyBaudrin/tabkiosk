# Explication — Sécurité

TabKiosk est conçu pour un **réseau local de confiance**. Cette page décrit le modèle de menace,
les protections en place et ce qui reste à la charge de l'exploitant.

## Modèle de menace

| Menace | Réalité |
|---|---|
| Quelqu'un sur le LAN envoie des commandes | Possible si le token fuite : il peut changer l'URL affichée, éteindre l'écran, parler |
| Quelqu'un accède au broker MQTT | Peut piloter la tablette via `<base>/cmd` |
| Une page web distante tente de piloter la tablette | **Bloqué** : le bridge JS est réservé aux pages locales |
| Une page distante exploite le WebView | Dépend des vulnérabilités du WebView figé d'Android 8.1 |
| Vol physique de la tablette | Données non chiffrées au-delà du chiffrement de l'appareil |
| Fuite vers le cloud | Aucune : pas de backend, backup désactivé |

## Protections en place

### Token HTTP

- Généré aléatoirement (16 caractères hexadécimaux) au premier lancement.
- Exigé sur toutes les routes sauf `/health` et la page statique `/admin`.
- **Fail-closed** depuis la v0.2.0 : un token configuré vide refuse toutes les routes protégées
  (`401`) au lieu de les ouvrir ; un token vide est régénéré à l'enregistrement et au démarrage.
- Comparaison en temps constant (`MessageDigest.isEqual`). Pas encore de limitation de débit
  (FEAT-017) : un balayage du token reste théoriquement possible, mais 16 caractères
  hexadécimaux le rendent irréaliste sur un LAN.

### Surface HTTP bornée

- `/local/` ne sert que les quatre pages embarquées, par liste blanche : aucun chemin arbitraire.
- Corps de requête limité à 64 Ko (`413` au-delà).
- Journaux (`/api/logs`) en mémoire, sans token, mot de passe ni PIN, URL sans chaîne de requête.

### Interface d'administration `/admin` (v0.4.x)

- Publique comme `/health`, car elle ne contient **aucune donnée** et n'agit pas d'elle-même :
  c'est un fichier HTML embarqué (`assets/admin/index.html`). Tout ce qu'elle affiche ou modifie
  passe par `/api/*`, avec le token, la limitation de débit et la validation habituelles.
- Le token est saisi dans la page et envoyé **uniquement** dans l'en-tête `X-Token`, jamais dans
  l'URL (pas de fuite dans l'historique, les journaux ou un proxy). Il est gardé en
  `sessionStorage` (onglet), ou en `localStorage` si **Se souvenir** est coché : ne cocher que
  sur un poste de confiance. Un `401` déconnecte la page.
- En-têtes : CSP stricte (`default-src 'none'`, `connect-src 'self'`, aucun script ou style
  externe), `frame-ancestors 'none'` et `X-Frame-Options: DENY` (pas d'intégration dans une
  autre page), `Referrer-Policy: no-referrer`, `Cache-Control: no-store`, pas d'en-tête CORS.
- Les données reçues sont insérées en texte (`textContent`), jamais en HTML.
- Les secrets (PIN, mot de passe MQTT, clé client) sont en écriture seule : la page ne les lit
  pas (`/api/config` sans `secrets=1`). Le token HTTP ne s'y modifie pas.
- Limite : HTTP en clair. Le token circule en clair sur le LAN, comme avec `curl`.

### Limitation de débit (v0.3.0)

- 10 échecs d'authentification par minute et par IP, puis `429` pour cette IP jusqu'à la fin de
  la minute : deviner le token devient irréaliste.
- Requêtes authentifiées limitées (`http_rate_limit`, 60/min par défaut) : protège le thread
  principal d'une automatisation emballée.

### Liste blanche d'URLs (v0.3.0)

- Optionnelle (`url_whitelist`). Une fois remplie, la tablette n'affiche et ne suit que les hôtes
  listés, même si un tiers a le token ou si une page tente de rediriger ailleurs.
- Limite : les ressources d'une page autorisée (scripts, iframes) ne sont pas filtrées.

### Mise à jour OTA (v0.3.0)

- L'APK téléchargé doit être signé par **la même clé** que l'app installée : quelqu'un qui a le
  token ne peut pas installer une autre application ni une version trafiquée.
- Rétrogradation refusée ; empreinte SHA-256 vérifiable.
- Le risque résiduel est donc la fuite de `keystore/`, pas le canal de téléchargement.

### Export de configuration (v0.3.0)

- Par défaut sans secrets. `?secrets=1` renvoie token, mot de passe MQTT, PIN et clé privée en
  clair, journalisé dans `/api/logs` : traiter le fichier comme un mot de passe.

### Désinstallation bloquée (v0.3.0)

- Option `block_uninstall` (device owner) : empêche la désinstallation depuis les paramètres
  Android ou `adb uninstall`. Réversible en décochant l'option.

### Sortie de kiosque

- La sortie du lock task (`exitKiosk`, bouton **Quitter le kiosque**) exige le PIN des réglages.
  Un PIN faux est refusé et journalisé.
- La suspension n'est pas persistée : un redémarrage reverrouille.
- Le PIN est court et transite en clair en HTTP : c'est une barrière contre un passant, pas contre
  quelqu'un qui a déjà le token.

### MQTT

- Connexion sortante uniquement : la tablette n'ouvre aucun port.
- Identifiants du broker (utilisateur/mot de passe) stockés dans les prefs privées.
- `ssl://` active TLS avec validation du certificat et du nom d'hôte ; CA privée et certificat
  client possibles (v0.3.0). La clé privée client est stockée en clair dans les prefs privées.
- ACL Mosquitto recommandées : l'utilisateur `tabkiosk` ne devrait pouvoir publier que sur
  `<base>/cmd` et s'abonner qu'à `<base>/#`.

### Injection JavaScript

- Désactivée par défaut (`allow_js = false`).
- La commande `js` répond une erreur explicite tant que l'option est off.
- Même activée, elle ne s'exécute que dans le WebView de la tablette, pas dans un contexte distant.

### Bridge JavaScript

`window.TabKiosk` est exposé à toutes les pages, mais chaque méthode sensible vérifie
`isLocalPage()` :

```kotlin
private fun isLocalPage(): Boolean {
    val url = webView.url ?: return false
    return url.startsWith("file:///android_asset/") ||
        url.startsWith("http://127.0.0.1:") ||
        url.startsWith("http://localhost:")
}
```

Une page distante peut lire `state()` et `version()` (non sensibles) mais pas envoyer de commandes.

### Réglages

- Accès par **5 taps** dans un coin discret + **PIN**.
- PIN par défaut `1234` : à changer dès le déploiement, dans cet écran (champ **PIN des réglages**).
- PIN stocké en clair, comme tous les réglages : ce n'est pas un secret cryptographique.

### Device owner

- Donne à l'app des pouvoirs étendus (lock task, keyguard, barre d'état, HOME).
- Ces pouvoirs sont révoqués par une réinitialisation d'usine, pas par l'utilisateur.
- C'est une protection **contre l'usage**, pas contre un attaquant avec accès physique et ADB.

### Divers

- `android:allowBackup="false"` : pas de sauvegarde cloud des réglages.
- Aucune permission de stockage, de localisation ou de contacts.
- Micro (`RECORD_AUDIO`, v0.4.0) : utilisé seulement quand **Écoute vocale** est active
  (désactivée par défaut). Le son reste en mémoire, découpé par blocs de 100 ms passés à Vosk ;
  rien n'est écrit sur disque ni envoyé. Un point à l'écran signale le micro ouvert ; la commande
  `voice` et l'interrupteur HA le ferment aussitôt. En device owner, la permission est accordée
  par politique, sans dialogue. Pas de permission caméra.
- Modèle vocal : analysé par du code natif, donc **empreinte SHA-256 obligatoire** ; zip borné
  (300 Mo, 600 Mo décompressé), chemins d'archive contrôlés (pas de « zip slip »).
- Les phrases reconnues passent par `CommandRouter` : elles ne peuvent rien faire de plus qu'une
  commande HTTP ou MQTT. Quiconque parle près de la tablette peut dire une phrase de la grammaire :
  n'y mettre que des commandes sans risque.

## Points de vigilance

1. **Ne jamais exposer le port 8080 sur Internet.** HTTP en clair, token en clair.
2. **Isoler la tablette** sur un VLAN IoT ou un SSID dédié avec filtrage vers le LAN.
3. **Réserver l'IP** (bail DHCP statique) et documenter l'adresse.
4. **Tourner le token** après un départ, un changement de réseau ou un doute.
5. **MQTT avec TLS** dès que le broker sort du LAN.
6. **Sauvegarder le keystore** : sans lui, aucune mise à jour n'est possible.
7. **Désactiver le débogage USB** après l'installation si le risque physique est réel
   (mais les mises à jour ADB deviennent manuelles).
8. **Changer le PIN par défaut** dans les réglages (champ **PIN des réglages**) et le noter hors de la tablette.

## Ce que la sécurité ne couvre pas

- Un attaquant qui a le token HTTP et l'accès réseau peut tout piloter : c'est le principe.
- Le WebView d'Android 8.1 ne reçoit plus de correctifs : une page malveillante peut viser des
  failles connues. Afficher des pages de confiance, pas de navigation libre.
- Le chiffrement au repos dépend du chiffrement de l'appareil, pas de l'application.
- `usesCleartextTraffic="true"` est nécessaire pour les dashboards HTTP locaux ; il autorise aussi
  toute page HTTP chargée.
