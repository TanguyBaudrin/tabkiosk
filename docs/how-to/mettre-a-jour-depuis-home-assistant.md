# Mettre à jour depuis Home Assistant

**Problème :** voir dans Home Assistant qu'une nouvelle version de TabKiosk est publiée et
l'installer d'un clic, sans saisir d'URL ni d'empreinte.

Tout se passe dans Home Assistant : la tablette n'a besoin que de la commande `update`
(depuis la v0.3.0). Home Assistant lit la dernière GitHub Release, compose la commande et
l'envoie sur `<base>/cmd` quand on touche **Installer**.

Prérequis :

- MQTT fonctionnel entre la tablette et Home Assistant (voir [Intégrer Home Assistant](integrer-home-assistant.md)).
- Home Assistant 2024.10 ou plus récent (syntaxe `triggers:` / `actions:`).
- Home Assistant peut joindre `api.github.com` et la tablette peut joindre `github.com`.

---

## 1. Activer les packages

Dans `configuration.yaml`, si ce n'est pas déjà fait :

```yaml
homeassistant:
  packages: !include_dir_named packages
```

## 2. Créer le package

Créer `packages/tabkiosk_maj.yaml` avec le contenu ci-dessous, puis remplacer partout
**`tabkiosk/tab-a1b2c3`** par le topic de base de la tablette (`mqtt_base`, ou
`tabkiosk/<device_id>` par défaut : visible dans `/api/state` → `deviceId`).

```yaml
# TabKiosk : mise à jour depuis Home Assistant.
# Topic de base de la tablette : tabkiosk/tab-a1b2c3 (à adapter, 4 occurrences).
# Topics propres à HA : tabkiosk-ha/tab-a1b2c3/… (la tablette ne les lit pas).

rest:
  - resource: https://api.github.com/repos/TanguyBaudrin/tabkiosk/releases/latest
    scan_interval: 21600 # 6 h ; l'API GitHub sans jeton tolère 60 requêtes/h
    headers:
      Accept: application/vnd.github+json
    sensor:
      - name: TabKiosk dernière version
        unique_id: tabkiosk_derniere_version
        icon: mdi:github
        value_template: "{{ value_json.tag_name | regex_replace('^v', '') }}"
        json_attributes:
          - html_url
          - body
          - published_at

mqtt:
  sensor:
    - name: TabKiosk version installée
      unique_id: tabkiosk_version_installee
      state_topic: tabkiosk/tab-a1b2c3/state
      value_template: "{{ value_json.version | default('') }}"
      availability:
        - topic: tabkiosk/tab-a1b2c3/state
          value_template: "{{ value_json.state }}"
      entity_category: diagnostic
    - name: TabKiosk étape de mise à jour
      unique_id: tabkiosk_etape_maj
      state_topic: tabkiosk/tab-a1b2c3/state
      value_template: "{{ value_json.update | default('') }}"
      entity_category: diagnostic
  update:
    - name: TabKiosk
      unique_id: tabkiosk_maj_app
      device_class: firmware
      state_topic: tabkiosk-ha/tab-a1b2c3/update
      command_topic: tabkiosk-ha/tab-a1b2c3/install
      payload_install: install

automation:
  - id: tabkiosk_maj_etat
    alias: TabKiosk — état de la mise à jour
    mode: queued
    triggers:
      - trigger: state
        entity_id:
          - sensor.tabkiosk_derniere_version
          - sensor.tabkiosk_version_installee
          - sensor.tabkiosk_etape_maj
      - trigger: homeassistant
        event: start
    conditions:
      - condition: template
        value_template: >-
          {{ states('sensor.tabkiosk_version_installee') not in ['unknown', 'unavailable', ''] }}
    actions:
      - action: mqtt.publish
        data:
          topic: tabkiosk-ha/tab-a1b2c3/update
          retain: true
          payload: >-
            {% set installed = states('sensor.tabkiosk_version_installee') %}
            {% set latest = states('sensor.tabkiosk_derniere_version') %}
            {% set src = 'sensor.tabkiosk_derniere_version' %}
            {{ {
                 'installed_version': installed,
                 'latest_version': latest if latest | regex_match('^\d+\.\d+\.\d+$') else installed,
                 'title': 'TabKiosk',
                 'release_url': state_attr(src, 'html_url') or '',
                 'release_summary': (state_attr(src, 'body') or '')[:255],
                 'in_progress': states('sensor.tabkiosk_etape_maj') in ['downloading', 'verified', 'installing']
               } | to_json }}

  - id: tabkiosk_maj_installer
    alias: TabKiosk — installer la mise à jour
    mode: single
    triggers:
      - trigger: mqtt
        topic: tabkiosk-ha/tab-a1b2c3/install
        payload: install
    variables:
      v: "{{ states('sensor.tabkiosk_derniere_version') }}"
      installed: "{{ states('sensor.tabkiosk_version_installee') }}"
      sha: >-
        {{ (state_attr('sensor.tabkiosk_derniere_version', 'body') or '')
           | regex_findall('[0-9a-f]{64}') | first | default('') }}
    conditions:
      - condition: template
        value_template: >-
          {{ v | regex_match('^\d+\.\d+\.\d+$') and sha | length == 64
             and installed | regex_match('^\d+\.\d+\.\d+$')
             and version(v) > version(installed) }}
    actions:
      - action: mqtt.publish
        data:
          topic: tabkiosk/tab-a1b2c3/cmd
          payload: >-
            {{ {
                 'cmd': 'update',
                 'url': 'https://github.com/TanguyBaudrin/tabkiosk/releases/download/v' ~ v ~ '/tabkiosk-' ~ v ~ '.apk',
                 'sha256': sha
               } | to_json }}
```

## 3. Recharger et vérifier

1. **Outils de développement → YAML → Vérifier la configuration**, puis redémarrer Home
   Assistant (une nouvelle intégration `rest` ne se recharge pas à chaud).
2. Dans **Outils de développement → États** :
   - `sensor.tabkiosk_derniere_version` = numéro de la dernière Release (ex. `0.3.3`) ;
   - `sensor.tabkiosk_version_installee` = `version` de la tablette ;
   - `update.tabkiosk` = `off` si elles sont égales, `on` si une version plus récente existe.
3. Quand une Release plus récente est publiée, **Paramètres** affiche « Mise à jour
   disponible » avec les notes de version. **Installer** lance l'OTA : `update.tabkiosk` passe
   « en cours », la tablette redémarre, puis l'entité revient à `off`.

Pour vérifier tout de suite sans attendre 6 h : **Outils de développement → Actions →
`homeassistant.update_entity`** sur `sensor.tabkiosk_derniere_version`.

## Comment c'est sûr

- **Rien ne s'installe tout seul** : seul le bouton **Installer** (ou un `mqtt.publish` explicite
  sur `tabkiosk-ha/…/install`) déclenche l'automatisation.
- L'empreinte vient des notes de la Release (ligne `SHA-256 de l'APK : …` écrite par la CI).
  La vraie garantie reste celle de la tablette : même paquet, **même certificat**,
  `versionCode` non inférieur. Un APK signé par une autre clé est refusé quoi qu'en dise HA.
- Une version plus ancienne ou égale n'est jamais proposée (`version(v) > version(installed)`).

## En cas d'échec

| Symptôme | Cause | Solution |
|---|---|---|
| `sensor.tabkiosk_derniere_version` = `unavailable` | `api.github.com` injoignable ou limite de débit (60/h par IP) | Vérifier l'accès Internet de HA ; ne pas descendre `scan_interval` sous 300 |
| `update.tabkiosk` = `unknown` | Aucun message sur `tabkiosk-ha/…/update` | Vérifier le topic de base (4 occurrences) ; lancer l'automatisation « état » à la main |
| **Installer** sans effet | Empreinte absente des notes, version non plus récente | Trace de l'automatisation « installer » (condition fausse) ; notes de la Release |
| Installation refusée | Voir le message dans `/api/logs` ou l'événement `update` | [Mettre à jour l'application](mettre-a-jour-lapplication.md#en-cas-déchec) |
| Plusieurs tablettes | Un package par tablette | Dupliquer le fichier, changer topics, `unique_id` et noms |
