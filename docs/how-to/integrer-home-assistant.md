# Intégrer Home Assistant

**Problème :** voir et piloter la tablette dans Home Assistant sans écrire de configuration YAML.

Prérequis : MQTT fonctionnel (voir [Piloter en MQTT](piloter-en-mqtt.md)) et l'intégration MQTT
de Home Assistant connectée au **même** broker, avec la découverte activée (c'est le défaut).

## 1. Activer la découverte

Sur la tablette : 5 taps → PIN → réglages.

1. Cocher **Découverte Home Assistant**.
2. Laisser **Préfixe de découverte HA** à `homeassistant`, sauf si la découverte MQTT de Home
   Assistant utilise un autre préfixe.
3. **Enregistrer et appliquer**.

Le client MQTT se reconnecte et publie les entités. À distance, même résultat par import :

```bash
curl -s -H "X-Token: $TOKEN" -H "Content-Type: application/json" \
     -d '{"ha_discovery":true}' "$KIOSK/api/config"
```

## 2. Vérifier côté broker

```bash
mosquitto_sub -h "$BROKER" $CREDS -t 'homeassistant/+/tabkiosk_#' -v | head
```

Une ligne `…/config` par entité, retenue.

## 3. Retrouver l'appareil dans Home Assistant

**Paramètres → Appareils et services → MQTT → Appareils** : « TabKiosk tab-a1b2c3 ».

Entités disponibles : batterie, en charge, écran (interrupteur), luminosité, volume,
URL affichée (texte modifiable), boutons Recharger et Accueil, un bouton par raccourci configuré,
uptime de l'app, le profil de navigation actif (`select` « Profil », s'il existe au moins un
profil, voir [Utiliser des profils](utiliser-des-profils.md#4-depuis-home-assistant)), et dans **Configuration** l'URL et le libellé des 5 raccourcis (modifiables, voir
[Configurer les raccourcis](configurer-les-raccourcis.md#4-modifier-les-raccourcis-sans-toucher-la-tablette)). L'ancien interrupteur « Playlist » (avant v0.3.1) disparaît à la reconnexion.
Liste exacte : [Référence MQTT](../reference/mqtt.md#découverte-home-assistant).

## 4. Exemple d'automatisation

Éteindre l'écran quand la maison est vide :

```yaml
automation:
  - alias: Tablette — veille en absence
    trigger:
      - platform: state
        entity_id: zone.home
        to: "0"
    action:
      - service: switch.turn_off
        target:
          entity_id: switch.tabkiosk_tab_a1b2c3_ecran
```

L'`entity_id` exact dépend du nom de l'appareil : le relever dans la fiche de l'entité.

Pour une commande sans entité dédiée (alerte, synthèse vocale), publier directement sur
`<base>/cmd` :

```yaml
    action:
      - service: mqtt.publish
        data:
          topic: tabkiosk/tab-a1b2c3/cmd
          payload: '{"cmd":"showPage","page":"alert","title":"Sonnette","msg":"Quelqu''un à la porte"}'
```

## 5. Mises à jour de l'application

La découverte ne publie pas d'entité de mise à jour. Pour une carte « Mise à jour disponible »
avec un bouton **Installer**, ajouter le package de
[Mettre à jour depuis Home Assistant](mettre-a-jour-depuis-home-assistant.md).

## Désactiver

Décocher **Découverte Home Assistant** puis enregistrer : à la reconnexion, l'app publie des
configurations vides retenues et Home Assistant retire les entités.

## En cas de problème

| Symptôme | Vérification |
|---|---|
| Aucun appareil | Préfixe identique des deux côtés ; HA et tablette sur le même broker ; `/api/logs` contient `découverte HA publiée` |
| Entités « indisponibles » | `<base>/state` doit contenir `"state":"online"` ; vérifier la connexion MQTT de la tablette |
| Une commande n'a pas d'effet | Lire l'événement `error` sur `<base>/event` (ex. URL hors liste blanche) |
