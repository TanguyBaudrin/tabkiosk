# Utiliser les minuteurs

**Problème :** lancer un minuteur de cuisine à la voix (« Hey Jarvis, minuteur cinq minutes »),
le voir à l'écran par-dessus la page affichée, le mettre en pause ou l'arrêter.

Depuis FEAT-037. Les minuteurs fonctionnent aussi sans la voix : boutons à l'écran, HTTP, MQTT.

---

## 1. Prérequis

- La voix est activée et écoute (point blanc en haut à droite) : voir
  [Utiliser la voix](utiliser-la-voix.md).
- **Minuteurs à la voix** est coché dans la section **Voix (hors ligne)** des réglages (c'est le
  cas par défaut, clé `voice_timers`).
- Conseillé : cocher **Répondre à voix haute**. La tablette répète alors la durée comprise,
  avec une formule qui varie (« Minuteur de quinze minutes », « C'est parti pour quinze minutes ») ; une erreur de reconnaissance (« seize » au lieu de
  « quinze ») se voit tout de suite.

## 2. Lancer un minuteur

Dire, d'une traite ou en deux temps après « Hey Jarvis » :

- « Hey Jarvis, minuteur cinq minutes »
- « Hey Jarvis, mets un minuteur de vingt minutes »
- « Hey Jarvis, lance un minuteur d'une heure et demie »

Une carte apparaît en haut à droite, sous le point de la voix : le nom (la durée, ex. `5 min`),
le temps restant, un bouton **pause** et un bouton **arrêter**. Jusqu'à 5 minuteurs en même
temps, une carte chacun.

## 3. Pause, reprise, arrêt

À la voix (après « Hey Jarvis ») :

| Dire | Effet |
|---|---|
| « pause », « pause minuteur », « minuteur en pause », « mets le minuteur en pause » | Met en pause **tous** les minuteurs qui tournent |
| « reprends le minuteur », « relance le minuteur », « continue le minuteur » | Reprend tous les minuteurs en pause |
| « stop », « stop minuteur », « arrête le minuteur », « annule le minuteur » | Arrête le minuteur qui sonne ; si aucun ne sonne, arrête **tous** les minuteurs |

Pour agir sur un seul minuteur parmi plusieurs : toucher les boutons de sa carte.

## 4. Quand le minuteur sonne

À l'échéance, l'écran se rallume, la carte devient rouge et clignote, la tablette annonce
la fin (« Minuteur de 5 minutes terminé », « Ton minuteur de 5 minutes a sonné »…) puis bipe toutes les 2 secondes.

Pour arrêter : toucher la carte, ou dire « Hey Jarvis, stop ». Les bips se taisent dès
« Hey Jarvis » pour que la suite soit entendue.

Sans réponse, la sonnerie s'arrête au bout de **2 minutes** et le minuteur est retiré
(événement `expired`).

## 5. Depuis Home Assistant ou un script

```bash
curl -s -H "X-Token: $TOKEN" -H "Content-Type: application/json" \
     -d '{"cmd":"timer","action":"start","seconds":600,"label":"Thé"}' "$KIOSK/api/command"
```

`label` remplace le nom affiché et prononcé (« Minuteur Thé terminé », « Thé, c'est l'heure »…). Prévenir quand un
minuteur se termine, par exemple pour faire clignoter une lumière :

```yaml
automation:
  - alias: "Tablette : minuteur terminé"
    trigger:
      - platform: mqtt
        topic: tabkiosk/tab-a1b2c3/event
    condition:
      - condition: template
        value_template: "{{ trigger.payload_json.event == 'timer' and trigger.payload_json.type == 'finished' }}"
    action:
      - service: light.turn_on
        target: { entity_id: light.cuisine }
        data: { flash: short }
```

Toutes les options : [`timer`](../reference/commandes.md#timer). État : champ `timers` de
`/api/state`.

## Phrases reconnues

Une phrase de départ = un **début** suivi d'une **durée**, dans n'importe quelle combinaison.

Débuts : « minuteur », « minuteur de », « lance un minuteur de », « mets un minuteur de »
(« de une » devient « d'une » : « minuteur d'une minute »).

Durées :

- 10, 15, 20, 30, 40, 45 ou 50 secondes ;
- d'« une minute » à « soixante minutes », de minute en minute ;
- « un quart d'heure », « une demi-heure », « trois quarts d'heure » ;
- « une heure », « une heure et quart », « une heure et demie », « deux heures »,
  « deux heures et demie », « trois heures », « quatre heures ».

Une autre durée (« sept minutes trente ») n'est pas reconnue : la dire arrondie, ou lancer le
minuteur par HTTP/MQTT, qui accepte toute durée de 1 s à 24 h.

## Dépannage

| Symptôme | Piste |
|---|---|
| « Hey Jarvis, minuteur… » ne fait rien | Point blanc absent : la voix n'écoute pas. Point présent : parler plus près ; vérifier `voice.lastText` et les événements `rejected` |
| La durée lancée n'est pas celle dite | Erreur de reconnaissance (« dix » / « onze ») : cocher **Répondre à voix haute** pour l'entendre ; arrêter et redire |
| Une de mes phrases se déclenche à la place | Une phrase de **Phrases reconnues** identique (« stop ») l'emporte sur la phrase intégrée : la retirer |
| Le minuteur a disparu après un redémarrage | Les minuteurs sont restaurés au redémarrage de l'app ou de la tablette (changement de profil, plantage, reboot) ; un minuteur terminé depuis plus de 2 minutes est retiré |
| Pas de bip | Les bips passent par le flux **alarme** : vérifier son volume dans Android |
