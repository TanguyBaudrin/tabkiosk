# Référence — Configuration

Tous les réglages sont stockés dans les `SharedPreferences` du fichier **`kiosk`**,
privé à l'application.

## Champs de l'écran de réglages

Accès : 5 taps dans le coin supérieur gauche → PIN (défaut `1234`). Le PIN se change dans cet
écran, champ **PIN des réglages**.

| Libellé | Clé | Type | Défaut | Notes |
|---|---|---|---|---|
| Identifiant appareil | `device_id` | string | `tab-<6 hex>` | Généré au premier lancement ; `[A-Za-z0-9._-]`, 1-32 caractères, sinon refusé ; une valeur stockée invalide est régénérée |
| URL de démarrage | `start_url` | string | vide | Vide ⇒ page de statut locale |
| Serveur HTTP local | `http_enabled` | bool | `true` | |
| Port HTTP | `http_port` | int | `8080` | 1024-65535, sinon refusé avec message ; une valeur stockée hors plage retombe sur `8080` |
| Token HTTP | `http_token` | string | 16 hex | Généré au premier lancement ; jamais vide (régénéré) |
| Client MQTT | `mqtt_enabled` | bool | `false` | |
| URI du broker | `mqtt_uri` | string | vide | `tcp://` ou `ssl://` |
| Utilisateur MQTT | `mqtt_user` | string | vide | |
| Mot de passe MQTT | `mqtt_pass` | string | vide | Stocké en clair dans les prefs privées |
| Topic de base | `mqtt_base` | string | vide | Vide ⇒ `tabkiosk/<deviceId>` ; refusé s'il contient `+`, `#` ou un niveau vide |
| Découverte Home Assistant | `ha_discovery` | bool | `false` | Publie les entités HA à la connexion MQTT |
| Préfixe de découverte HA | `ha_prefix` | string | `homeassistant` | Mêmes règles que `mqtt_base` |
| CA du broker | `mqtt_ca` | string (PEM) | vide | `ssl://` uniquement |
| Certificat client | `mqtt_client_cert` | string (PEM) | vide | Avec `mqtt_client_key` |
| Clé privée client | `mqtt_client_key` | string (PEM PKCS#8) | vide | Secret : exporté seulement avec `?secrets=1` |
| Lancer au démarrage | `launch_on_boot` | bool | `true` | |
| Garder l'écran allumé | `keep_awake` | bool | `true` | `FLAG_KEEP_SCREEN_ON` |
| Verrouillage kiosque | `kiosk_lock` | bool | `false` | Nécessite device owner ; suspendable par PIN (`exitKiosk`), sans être modifié |
| Autoriser l'injection JS | `allow_js` | bool | `false` | Débloque la commande `js` |
| Luminosité | `brightness` | int 1-255 | `200` | Appliquée à la fenêtre |
| Raccourci n : URL | `shortcut_1_url` … `shortcut_5_url` | string | vide | Bouton n de la barre de gauche ; vide = bouton masqué. `http(s)` et liste blanche obligatoires |
| Raccourci n : libellé | `shortcut_1_label` … `shortcut_5_label` | string ≤ 24 car. | vide | Affiché sous l'icône ; vide = icône seule |
| Profil n : nom | `profile_1_name` … `profile_5_name` | string ≤ 16 car. | vide | Profil de navigation n ; vide = emplacement libre. Unique, différent de « Commun » |
| Profil n : PIN | `profile_1_pin` … `profile_5_pin` | string `sel:sha256` | vide | Haché, saisi comme 4 chiffres ; vide = sans PIN. Secret : exporté seulement avec `?secrets=1` |
| (interne) | `active_profile` | int 0-5 | `0` | Profil actif (0 = Commun) ; non exporté, conservé au redémarrage |
| Veille programmée : début | `sleep_start` | string `HH:MM` | vide | Vide = pas de plage ; avec `sleep_end` |
| Veille programmée : fin | `sleep_end` | string `HH:MM` | vide | La plage peut passer minuit (`23:00`–`07:00`) |
| Veille après inactivité | `idle_sleep_min` | int 0-1440 | `0` | Minutes sans toucher l'écran ; `0` = jamais |
| Liste blanche d'URLs | `url_whitelist` | string | vide | Un motif par ligne ; vide = tout `http(s)` autorisé |
| Requêtes HTTP par minute | `http_rate_limit` | int 0-10000 | `60` | Par IP ; `0` = illimité |
| Bloquer la désinstallation | `block_uninstall` | bool | `false` | Device owner requis ; réversible |
| PIN des réglages | `pin` | string | `1234` | Modifiable dans l'écran de réglages ; PIN vide ⇒ refusé, retombe sur `1234` |
| (interne) | `ha_published` | bool | `false` | Entités HA publiées ; non exporté |
| Écoute vocale | `voice_enabled` | bool | `false` | Micro ouvert en permanence quand actif (indicateur en haut à droite) ; commande `voice` |
| Mot-clé | `wake_word` | string | `hey jarvis` | 1 à 4 mots, lettres, `'` et `-` ; mis en minuscules. L'ancien défaut inutilisé `ok tablette` est remplacé au démarrage |
| Phrases reconnues | `voice_grammar` | string (multiligne) | 15 phrases | Une phrase par ligne, `\| {commande JSON}` facultatif ; `#` = commentaire ; 50 phrases, 64 caractères max ; voir [Voix](#voix) |
| Confiance minimale | `voice_confidence` | int 0-100 | `70` | Confiance Vosk minimale de chaque mot, en % |
| Répondre à voix haute | `voice_reply` | bool | `false` | Confirmation, échec ou incompréhension, tirées parmi une dizaine de variantes (« D'accord », « Ça n'a pas marché », « Tu peux répéter ? »…) sans répéter les 3 dernières ; pour un minuteur, la durée comprise (« C'est parti pour cinq minutes ») |
| Minuteurs à la voix | `voice_timers` | bool | `true` | Ajoute à la grammaire les phrases de minuteur intégrées (~320) ; voir [Voix](#voix) |
| URL du modèle Vosk | `voice_model_url` | string | modèle `vosk-model-small-fr-0.22` sur alphacephei.com | `http(s)` ; zip téléchargé une fois |
| SHA-256 du modèle | `voice_model_sha256` | string 64 hex | `cabf6180…12ad` | **Obligatoire** : un zip d'empreinte différente est refusé |

### Enregistrement

- Les champs sont **validés avant écriture** : un champ invalide est signalé et rien n'est
  enregistré, la configuration précédente reste active.
- Les transports (HTTP, MQTT) ne redémarrent que si un réglage qui les concerne a changé :
  activation, port, URI, identifiants, topic de base, identifiant appareil, découverte HA,
  préfixe HA ou certificats TLS. Modifier un raccourci republie la découverte HA sans reconnexion.
- Les heures, les motifs de liste blanche, le préfixe HA et les PEM sont validés : un PEM
  illisible est refusé avec le message de l'erreur. Un nouveau token
  est pris en compte immédiatement, sans redémarrage.

### Raccourcis (barre de gauche)

- 5 emplacements ; seuls ceux qui ont une URL donnent un bouton, dans l'ordre des emplacements.
  Aucun emplacement rempli ⇒ pas de barre, le WebView occupe tout l'écran.
- À l'enregistrement, une URL non `http(s)` ou hors liste blanche est refusée et rien n'est
  enregistré.
- Modifiables aussi à distance : commande `setShortcut`, et entités texte Home Assistant
  « Raccourci n : URL / libellé » (catégorie Configuration) si la découverte est active.
- Icône : favicon du site, mis en cache 7 jours (voir
  [Configurer les raccourcis](../how-to/configurer-les-raccourcis.md)).

### Profils de navigation

- 5 emplacements en plus de « Commun » (toujours présent, sans PIN, non supprimable). Chaque
  profil garde **ses propres données de navigation** (cookies, localStorage, IndexedDB) ; tous
  les autres réglages sont communs.
- Champ PIN : 4 chiffres ; vide = PIN inchangé ; case **Sans PIN** = retirer le PIN.
- Vider un nom supprime le profil **et ses données**, après confirmation. Si c'était le profil
  actif, l'app repasse sur « Commun » (redémarrage).
- Le bouton de profil n'apparaît dans la barre de gauche que s'il existe au moins un profil.
- Modifiables aussi à distance : `setProfile`, `deleteProfile` (voir
  [Utiliser des profils](../how-to/utiliser-des-profils.md)).
- Données sur disque : profil actif dans `app_webview/`, les autres dans
  `profiles/<n>/app_webview/` (sandbox de l'app) ; `profiles/live` indique le propriétaire du
  dossier actif.

### Réglages retirés (v0.3.1)

`playlist`, `playlist_dwell` et `playlist_autostart` n'existent plus : ils sont effacés des
préférences au démarrage et **ignorés sans erreur** à l'import d'un ancien export (`/api/config`).

### Liste blanche d'URLs

Un motif par ligne, sans schéma, insensible à la casse :

| Motif | Autorise |
|---|---|
| `ha.maison.lan` | cet hôte exactement, tout port |
| `*.example.com` | tout sous-domaine de `example.com` (pas `example.com` lui-même) |
| `192.168.1.10:8123` | cet hôte sur ce port uniquement |

S'applique à `showUrl`, `/api/show`, aux raccourcis (refusés à l'enregistrement), à l'URL de démarrage, ainsi qu'aux liens et
redirections de la frame principale. Les ressources chargées par une page autorisée (images,
scripts, iframes) ne sont pas filtrées. Pages embarquées et `about:` toujours autorisées.

### Veille programmée

Évaluée toutes les 30 s par le service :

- **Plage horaire** : écran éteint au début de la plage (ou au démarrage si l'app démarre
  dedans), rallumé à la fin. Un `screenOn` manuel pendant la plage est respecté jusqu'à la plage
  suivante.
- **Inactivité** : hors plage, écran éteint après `idle_sleep_min` minutes sans contact ni
  commande `screenOn`, une fois par période d'inactivité.
- L'extinction utilise `screenOff` : sans administrateur d'appareil, seule la luminosité baisse.

### Voix

Grammaire par défaut (`voice_grammar`) :

```text
recharge la page | {"cmd":"reload"}
page d'accueil | {"cmd":"home"}
éteins l'écran | {"cmd":"screenOff"}
coupe le son | {"cmd":"mute"}
remets le son | {"cmd":"unmute"}
allume la lumière
éteins la lumière
allume le salon
éteins le salon
ouvre les volets
ferme les volets
bonne nuit
je pars
je suis rentré
quelle heure est-il
```

- Une phrase sans commande est seulement publiée (événement `voice`) : c'est Home Assistant qui
  agit.
- Les mots doivent exister dans le vocabulaire du modèle : une phrase qui contient un mot
  inconnu est ignorée et listée dans `voice.missingWords` (état) et dans l'écran de réglages. Un
  mot-clé inconnu du modèle met la voix en `error`.
- Un changement de mot-clé, de grammaire, de seuil, de modèle ou de `voice_timers` relance
  l'écoute (le modèle n'est retéléchargé que si l'empreinte change).
- Avec `voice_timers` (défaut), des phrases de minuteur **intégrées** s'ajoutent à la grammaire,
  sans compter dans la limite de 50 : départ (« minuteur », « minuteur de », « lance un
  minuteur de », « mets un minuteur de » + une durée), pause, reprise, arrêt. Liste et durées :
  [Utiliser les minuteurs](../how-to/utiliser-les-minuteurs.md#phrases-reconnues). Une phrase de
  `voice_grammar` identique l'emporte sur la phrase intégrée.

### Export et import

Voir [API HTTP — Configuration](api-http.md#configuration-export--import). Toutes les clés
ci-dessus sont exportables sauf `ha_published` et `active_profile` ; les secrets (`http_token`,
`mqtt_pass`, `pin`, `mqtt_client_key`, `profile_N_pin`) seulement avec `?secrets=1`. Les données
de navigation des profils (cookies) ne sont **jamais** exportées. Avec `?defaults=1`, l'export
complète les clés jamais modifiées par leur valeur par défaut (tableau ci-dessus).

## Valeurs dérivées

| Valeur | Calcul |
|---|---|
| `baseTopic` | `mqtt_base` si non vide, sinon `tabkiosk/<device_id>` |
| `http` (état) | `http://<ip>:<port>` si HTTP activé et IP connue, sinon vide |
| `screen` (état) | `on`/`off`, état réel (`PowerManager.isInteractive`) |
| `kioskLock` (état) | `true` si l'app est en lock task |
| `mqttTopic` (état) | `baseTopic` |

## Persistance

- Fichier : `shared_prefs/kiosk.xml` dans le sandbox de l'application.
- Sauvegarde Android désactivée (`android:allowBackup="false"`) : pas de fuite vers le cloud.
- `adb shell pm clear com.tanguy.tabkiosk` efface tout (token, PIN, URL, raccourcis, profils et
  leurs cookies).
- Une mise à jour `adb install -r` conserve les préférences.

## Réinitialiser un réglage

L'écran de réglages écrit chaque champ à l'enregistrement. Pour repartir de valeurs saines :

1. Noter l'IP et le token.
2. `adb shell pm clear com.tanguy.tabkiosk`.
3. Relancer l'app : nouveau `deviceId` et nouveau token sont générés, PIN revient à `1234`.

Sur une tablette device owner, `pm clear` peut être bloqué : préférer une réinitialisation d'usine
si l'app doit être reconfigurée complètement.
