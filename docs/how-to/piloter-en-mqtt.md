# Piloter la tablette en MQTT (Mosquitto)

**Problème :** intégrer la tablette à une installation domotique pilotée par un broker MQTT
auto-hébergé, sans exposer de port sur la tablette.

L'application se connecte **en client** au broker : elle n'ouvre aucun port entrant.
C'est le canal recommandé si la tablette n'est pas sur le même réseau que le contrôleur.

---

## 1. Créer un utilisateur Mosquitto

Sur la machine qui héberge Mosquitto :

```bash
sudo mosquitto_passwd -c /etc/mosquitto/passwd tabkiosk
# saisir un mot de passe
```

`/etc/mosquitto/mosquitto.conf` :

```
listener 1883
allow_anonymous false
password_file /etc/mosquitto/passwd
```

Redémarrer le service, puis tester :

```bash
mosquitto_sub -h 192.168.1.10 -u tabkiosk -P 'motdepasse' -t 'tabkiosk/#' -v
```

## 2. Configurer l'application

Sur la tablette : 5 taps en haut à gauche → PIN.

| Champ | Valeur |
|---|---|
| Client MQTT | activé |
| URI du broker | `tcp://192.168.1.10:1883` (ou `ssl://…:8883`) |
| Utilisateur | `tabkiosk` |
| Mot de passe | celui créé ci-dessus |
| Topic de base | vide (⇒ `tabkiosk/<deviceId>`) |

**Enregistrer et appliquer**. Le topic exact est affiché dans la ligne d'état
et dans `/api/state` (`mqttTopic`).

## 3. Écouter l'état

L'état est **retenu** : un nouvel abonné reçoit immédiatement la dernière valeur.

```bash
mosquitto_sub -h 192.168.1.10 -u tabkiosk -P 'motdepasse' \
  -t 'tabkiosk/+/state' -v
```

```json
tabkiosk/tab-a1b2c3/state {"state":"online","url":"...","battery":87,"charging":true,...}
```

Le **Last Will** publie `{"state":"offline"}` sur le même topic si la tablette disparaît.

## 4. Envoyer une commande

```bash
TOPIC=tabkiosk/tab-a1b2c3/cmd

mosquitto_pub -h 192.168.1.10 -u tabkiosk -P 'motdepasse' -t "$TOPIC" \
  -m '{"cmd":"showUrl","url":"https://example.com/dashboard"}'

mosquitto_pub -h 192.168.1.10 -u tabkiosk -P 'motdepasse' -t "$TOPIC" \
  -m '{"cmd":"brightness","value":140}'

mosquitto_pub -h 192.168.1.10 -u tabkiosk -P 'motdepasse' -t "$TOPIC" \
  -m '{"cmd":"screenOff"}'
```

Chaque commande produit un accusé sur `<base>/event` :

```json
{"ok":true,"event":"ack","ts":1733000000}
```

## 5. Automatiser sans Home Assistant

Un simple script ou un cron suffit :

```bash
#!/usr/bin/env bash
# affiche le dashboard météo tous les matins
mosquitto_pub -h "$BROKER" -u "$USER" -P "$PASS" \
  -t "tabkiosk/tab-a1b2c3/cmd" \
  -m '{"cmd":"showUrl","url":"http://ha.local:8123/meteo"}'
```

Dans Node-RED : nœud `mqtt out`, topic `tabkiosk/<id>/cmd`, payload JSON.

## 6. Home Assistant (optionnel)

Aucune découverte automatique n'est publiée pour l'instant (pas de `homeassistant/.../config`).
Deux options :

- créer des entités MQTT manuelles dans `configuration.yaml` ;
- piloter via `mqtt.publish` dans une automatisation.

Exemple d'entité d'état :

```yaml
mqtt:
  sensor:
    - name: "TabKiosk URL"
      state_topic: "tabkiosk/tab-a1b2c3/state"
      value_template: "{{ value_json.url }}"
```

## Dépannage

- Rien ne se connecte → tester `mosquitto_pub` depuis un autre poste avec les mêmes identifiants.
- `ssl://` échoue → le certificat du broker doit être valide (pas d'auto-signé sans configuration).
- Les commandes arrivent mais rien ne change → vérifier `<base>/event` pour le message d'erreur.

Référence complète : [MQTT](../reference/mqtt.md).
