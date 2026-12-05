# Utiliser les pages locales

**Problème :** afficher un écran de veille, un message d'alerte ou une page hors ligne sans dépendre
d'un serveur web externe.

Les pages sont embarquées dans l'APK, sous `app/src/main/assets/local/`. Elles sont accessibles
en `file:///android_asset/local/<page>.html` et via l'API HTTP `/local/<page>`.

---

## Pages fournies

| Page | Rôle | Contenu dynamique |
|---|---|---|
| `status.html` | Écran de statut | Horloge, état complet via le bridge JS |
| `screensaver.html` | Écran de veille | Horloge ; un tap renvoie vers `home` |
| `offline.html` | Page d'erreur réseau | Raison de l'erreur, bouton « Réessayer » |
| `alert.html` | Message d'alerte | `title` et `msg` en paramètres d'URL |

## Afficher une page

```bash
curl -s -H "X-Token: $TOKEN" -d '{"cmd":"showPage","page":"screensaver"}' \
  "$BASE/api/command"
```

Le nom peut être donné avec ou sans `.html`.

## Afficher une alerte personnalisée

`showPage` n'accepte que les quatre pages embarquées (`status`, `screensaver`, `offline`,
`alert`) : tout autre nom est refusé (`400` en HTTP, événement `error` en MQTT).

Depuis la v0.3.0, `showPage` transmet le titre et le message ; les caractères spéciaux sont
encodés par l'app :

```json
{ "cmd": "showPage", "page": "alert", "title": "Fuite d'eau", "msg": "Cuisine à vérifier" }
```

Paramètres acceptés : `title` et `msg` pour `alert`, `reason` pour `offline` ; les autres sont
ignorés. L'ancienne forme, `showUrl` avec l'URL complète et encodée du fichier local, reste
valable :

```json
{
  "cmd": "showUrl",
  "url": "file:///android_asset/local/alert.html?title=Fuite%20d%27eau&msg=Cuisine%20%C3%A0%20v%C3%A9rifier"
}
```

L'URL doit commencer par `file:///android_asset/` pour être autorisée.

## Le bridge JavaScript

Depuis une page locale uniquement, l'objet `window.TabKiosk` expose :

| Méthode | Retour | Usage |
|---|---|---|
| `state()` | JSON string | Même contenu que `/api/state` |
| `version()` | string | Version de l'app |
| `isKiosk()` | boolean | Vrai si device owner |
| `openSettings()` | — | Ouvre la boîte PIN |
| `command(json)` | — | Envoie une commande au routeur |

Exemple : un bouton qui éteint l'écran.

```html
<button onclick="TabKiosk.command('{"cmd":"screenOff"}')">Éteindre</button>
```

> Le bridge refuse les appels si la page courante n'est pas locale
> (`file:///android_asset/…`, `127.0.0.1`). C'est volontaire : une page distante ne doit pas
> pouvoir piloter la tablette.

## Modifier une page

1. Éditer le fichier dans `app/src/main/assets/local/`.
2. Rebuilder : `mise run build`.
3. Réinstaller : `mise run install`.

Les pages sont servies par l'API HTTP (`/local/<page>`) et par le WebView (`file://`).
Aucune des deux ne met en cache entre deux versions : rebuilder suffit.

Référence : [API HTTP — /local](../reference/api-http.md#local).
