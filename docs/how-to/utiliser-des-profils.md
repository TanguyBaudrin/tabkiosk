# Utiliser des profils de navigation

**Problème :** plusieurs personnes utilisent la tablette et chacune veut rester connectée à ses
sites (TidyQuest, etc.) sans retaper identifiant et mot de passe sur l'écran tactile.

Un **profil** garde ses propres données de navigation : cookies, localStorage, IndexedDB. Tout le
reste (raccourcis, URL de démarrage, MQTT, luminosité…) est **commun** à tous les profils.

---

## 1. Créer les profils

5 taps en haut à gauche → PIN des réglages → section **Profils de navigation (5 max)**.

| Emplacement | Nom | PIN | Sans PIN |
|---|---|---|---|
| 1 | `Alice` | `4321` | ☐ |
| 2 | `Bob` | *(vide)* | ☑ |

**Enregistrer et appliquer** : un bouton de profil apparaît **en bas de la barre de gauche**.

- « **Commun** » existe toujours (profil par défaut, sans PIN) : c'est celui en place avant la
  création des profils, ses cookies sont conservés.
- Nom : 16 caractères max, unique, différent de « Commun ».
- PIN : exactement 4 chiffres. Champ vide = PIN inchangé ; case **Sans PIN** = retirer le PIN.

## 2. Changer de profil sur la tablette

1. Appuyer sur le bouton de profil (pastille bleue, nom du profil actif) en bas de la barre.
2. Choisir un profil dans la liste (le profil actif est coché).
3. Si le profil a un PIN, le saisir.

L'app **redémarre** (~3 s) puis revient sur la page de démarrage avec les sessions du profil
choisi. Se connecter une fois à chaque site dans son profil : la session reste ensuite mémorisée,
comme dans un navigateur.

- PIN faux 5 fois de suite ⇒ attente de 30 s.
- Le profil actif est conservé après un redémarrage de la tablette.
- Il n'y a **pas de retour automatique** sur « Commun » : penser à rebasculer, ou automatiser
  depuis Home Assistant (§ 4).

## 3. Gérer les profils à distance

Par HTTP ou MQTT (mêmes règles que l'écran de réglages) :

```bash
mosquitto_pub -h broker -t tabkiosk/tab-a1b2c3/cmd \
  -m '{"cmd":"setProfile","index":3,"name":"Carla","pin":"4321"}'   # créer / modifier
mosquitto_pub -h broker -t tabkiosk/tab-a1b2c3/cmd \
  -m '{"cmd":"setProfile","index":3,"clearPin":true}'               # retirer le PIN
mosquitto_pub -h broker -t tabkiosk/tab-a1b2c3/cmd -m '{"cmd":"profile","name":"Carla"}'
mosquitto_pub -h broker -t tabkiosk/tab-a1b2c3/cmd -m '{"cmd":"deleteProfile","index":3}'
```

Le changement de profil à distance **ne demande pas de PIN** : le token HTTP ou l'accès au broker
suffit. Détails : [Référence — Commandes](../reference/commandes.md#profile).

## 4. Depuis Home Assistant

Avec la découverte active, l'entité **Profil** (`select`) affiche le profil actif et permet d'en
changer. Exemple : revenir sur « Commun » chaque soir.

```yaml
automation:
  - alias: "Tablette : profil commun la nuit"
    trigger:
      - platform: time
        at: "22:00:00"
    action:
      - service: select.select_option
        target:
          entity_id: select.tabkiosk_tab_a1b2c3_profil
        data:
          option: Commun
```

L'appareil est indisponible quelques secondes pendant le redémarrage.

## 5. Supprimer un profil

Vider son nom dans les réglages (confirmation demandée) ou `deleteProfile`. Les cookies et
sessions du profil sont **effacés**. Si c'était le profil actif, l'app repasse sur « Commun ».

## En cas de problème

| Symptôme | Cause probable | Action |
|---|---|---|
| Pas de bouton de profil | Aucun profil en plus de « Commun » | Créer un profil |
| Toujours déconnecté après bascule | Site qui ne garde pas la session (cookie de session seul) | Cocher « Se souvenir de moi » sur le site |
| L'app revient sur le lanceur après bascule | Relance bloquée | `/api/logs`, catégorie `profile` ; relancer l'app |
| Profil inchangé après bascule | Erreur de déplacement des données | `/api/logs` : « bascule de profil impossible » |

Limites : [Explication — Limites](../explication/limites.md#profils-de-navigation).
