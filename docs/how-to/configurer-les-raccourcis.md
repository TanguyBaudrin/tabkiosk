# Configurer les raccourcis de la barre de gauche

**Problème :** passer d'un tableau de bord à l'autre (salon, météo, caméras…) d'un simple appui,
sans clavier ni barre d'adresse.

La barre de gauche affiche jusqu'à **5 boutons**, chacun ouvrant une URL fixe. Elle remplace la
playlist (rotation automatique), retirée en v0.3.1.

---

## 1. Renseigner les raccourcis

5 taps en haut à gauche → PIN → section **Raccourcis (barre de gauche, 5 max)**.

Chaque ligne = un emplacement : une **URL** et un **libellé** optionnel (24 caractères max).

| Emplacement | URL | Libellé |
|---|---|---|
| 1 | `http://ha.maison.lan:8123/lovelace/salon` | `Salon` |
| 2 | `http://ha.maison.lan:8123/lovelace/cameras` | `Caméras` |
| 3 | *(vide)* | |
| 4 | `https://www.meteo.fr/` | *(vide)* |

**Enregistrer et appliquer** : la barre se met à jour au retour sur le kiosque.

- Un emplacement **sans URL n'affiche pas de bouton** ; les boutons restants se resserrent.
- **Aucune URL** ⇒ pas de barre : la page occupe tout l'écran, comme avant.
- Seules les URL `http(s)` sont acceptées et, si une
  [liste blanche](../reference/configuration.md#liste-blanche-durls) est définie, leur hôte doit
  y figurer : sinon le champ est signalé et rien n'est enregistré.
- Libellé vide ⇒ icône seule.

## 2. Les icônes

Chaque bouton affiche le **favicon** du site :

1. l'app lit la page et cherche `<link rel="apple-touch-icon">` puis `<link rel="icon">` ;
2. à défaut, elle essaie `<origine>/favicon.ico` ;
3. l'icône est mise en cache (7 jours), puis rafraîchie en tâche de fond.

Sans icône exploitable, le bouton affiche une **pastille avec une lettre** (première lettre du
libellé, sinon de l'hôte). Dans ce cas :

- ouvrir une fois la page via le bouton : l'icône reçue par le WebView est mémorisée ;
- les icônes SVG seules et les certificats auto-signés empêchent la récupération directe
  (voir [Limites](../explication/limites.md#raccourcis)).

Le bouton de la page affichée est **surligné**.

## 3. Déclencher un raccourci à distance

```bash
curl -s -H "X-Token: $TOKEN" -d '{"cmd":"shortcut","index":2}' "$BASE/api/command"
curl -s -H "X-Token: $TOKEN" "$BASE/api/command?cmd=shortcut&index=2"
```

```bash
mosquitto_pub -h "$BROKER" -t "tabkiosk/tab-a1b2c3/cmd" -m '{"cmd":"shortcut","index":2}'
```

`index` est le numéro d'**emplacement** (1-5) dans les réglages. Emplacement vide ⇒ `400`.

Avec la découverte Home Assistant active, chaque raccourci configuré devient un **bouton** HA
(`button.…_shortcut_<n>`), nommé d'après son libellé.

## 4. Modifier les raccourcis sans toucher la tablette

**Depuis Home Assistant** (découverte active) : appareil « TabKiosk … » → carte **Configuration** →
champs « Raccourci n : URL » et « Raccourci n : libellé ». Les 5 emplacements y figurent, vides
compris. Vider l'URL retire le bouton. La barre de la tablette se met à jour aussitôt.

**Par commande** :

```bash
curl -s -H "X-Token: $TOKEN" \
  -d '{"cmd":"setShortcut","index":3,"url":"https://www.meteo.fr/","label":"Météo"}' \
  "$BASE/api/command"
```

Les règles sont celles de l'écran de réglages : une URL hors liste blanche est refusée (`400`,
ou champ HA remis à l'ancienne valeur).

> Toute personne ayant accès à Home Assistant ou au broker peut modifier les raccourcis. Éviter
> les URL contenant un jeton : elles seraient visibles dans l'historique HA.

Référence : [Commande `shortcut`](../reference/commandes.md#shortcut),
[Réglages](../reference/configuration.md#raccourcis-barre-de-gauche).
