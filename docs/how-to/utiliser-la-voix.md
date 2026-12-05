# Utiliser la voix

**Problème :** dire « Hey Jarvis, allume la lumière » à la tablette et faire agir Home Assistant
ou la tablette elle-même, sans envoyer de son à l'extérieur.

Depuis la v0.4.0. La reconnaissance (Vosk, modèle français) tourne entièrement sur la tablette :
le son est analysé en mémoire, jamais enregistré ni envoyé. Seul le modèle (~41 Mo) est
téléchargé, une fois.

---

## 1. Activer l'écoute

Sur la tablette : 5 taps → PIN → réglages → section **Voix (hors ligne)**.

1. Cocher **Écoute vocale**.
2. Laisser **Mot-clé** à `hey jarvis` et les champs du modèle à leurs valeurs par défaut.
3. **Enregistrer et appliquer**.

Ou à distance :

```bash
curl -s -H "X-Token: $TOKEN" "$KIOSK/api/command?cmd=voice&enabled=true"
```

Au premier lancement, la tablette télécharge le modèle depuis `alphacephei.com` (accès Internet
nécessaire, ~1 min), le vérifie (SHA-256) puis le charge (~10 s). Suivre l'avancement dans
`/api/state` → `voice.status` : `downloading` → `unpacking` → `loading` → `listening`.

Sans device owner, Android demande l'autorisation du micro à l'écran : toucher **Autoriser**.
En device owner, elle est accordée sans dialogue.

## 2. Vérifier l'indicateur

Un **point blanc** en haut à droite signale que le micro est ouvert. Il devient **rouge** après
« Hey Jarvis » dit seul : la tablette attend une phrase pendant 6 secondes.

## 3. Parler

Deux façons, au choix :

- d'une traite : « Hey Jarvis, recharge la page » ;
- en deux temps : « Hey Jarvis » → point rouge → « recharge la page ».

Les phrases reconnues sont celles du champ **Phrases reconnues** (grammaire fermée). Tout le
reste est ignoré. Si le mot-clé est bien entendu mais la phrase inconnue, un événement
`rejected` est publié (et « Je n'ai pas compris », « Tu peux répéter ? »… est prononcé si **Répondre à voix haute** est
coché).

Des phrases de **minuteur** sont aussi reconnues sans rien ajouter (« Hey Jarvis, minuteur cinq
minutes ») : voir [Utiliser les minuteurs](utiliser-les-minuteurs.md).

## 4. Faire agir Home Assistant

Chaque phrase reconnue publie un événement sur `<base>/event` :

```json
{"type":"command","text":"allume la lumière","conf":0.97,"event":"voice","ts":1733000000}
```

Automatisation :

```yaml
automation:
  - alias: TabKiosk — voix : lumière du salon
    triggers:
      - trigger: mqtt
        topic: tabkiosk/tab-a1b2c3/event
    conditions:
      - condition: template
        value_template: >-
          {{ trigger.payload_json.event == 'voice'
             and trigger.payload_json.type == 'command'
             and trigger.payload_json.text == 'allume la lumière' }}
    actions:
      - action: light.turn_on
        target:
          entity_id: light.salon
```

Avec la découverte HA, l'appareil a aussi un interrupteur **Écoute vocale** (couper le micro
depuis HA) et un capteur **Dernière phrase**.

## 5. Ajouter des phrases

Une phrase par ligne dans **Phrases reconnues**. Après `|`, une commande facultative exécutée
sur la tablette (même format qu'en HTTP/MQTT) :

```text
affiche la météo | {"cmd":"shortcut","index":2}
bonne nuit | {"cmd":"screenOff"}
ouvre le portail
```

- Lettres, apostrophe et trait d'union uniquement : pas de chiffres (« volume trente », pas
  « volume 30 »).
- Chaque mot doit exister dans le vocabulaire du modèle français. Un mot inconnu fait ignorer la
  phrase : il apparaît dans l'écran de réglages et dans `voice.missingWords`.
- Des phrases courtes et bien distinctes se reconnaissent mieux.

## 6. Régler la sensibilité

**Confiance minimale** (défaut 70 %) s'applique à chaque mot :

- déclenchements intempestifs ⇒ monter à 80-85 % ;
- mot-clé souvent manqué ⇒ descendre à 60 %, et parler à moins de 2 m.

Les événements `rejected` (avec `conf`) aident à régler la valeur.

## Couper le micro

Décocher **Écoute vocale**, l'interrupteur HA, ou `{"cmd":"voice","enabled":false}` : le micro
se ferme et le point disparaît aussitôt. Le modèle reste sur la tablette (pas de nouveau
téléchargement).

## Héberger le modèle sur le LAN

Pour ne pas dépendre d'`alphacephei.com`, servir le zip sur le LAN et changer **URL du modèle
Vosk**. L'empreinte reste celle du zip :

```bash
sha256sum vosk-model-small-fr-0.22.zip
# cabf6180e177eb9b3a9a9d43a437bd5e549f3a7d09525e5d69a3fed787be12ad
```

Un autre modèle Vosk (autre langue, autre taille) fonctionne de la même façon : changer l'URL
**et** l'empreinte.

## En cas d'échec

| `voice.status` / `voice.error` | Cause | Solution |
|---|---|---|
| `no_permission` | Micro refusé | Sans device owner : **Paramètres Android → Applications → TabKiosk → Autorisations → Micro** |
| `error` · `HTTP 403`, délai | Modèle injoignable | Vérifier l'accès Internet ou héberger le modèle sur le LAN ; nouvel essai automatique toutes les 5 min |
| `error` · `sha256 mismatch` | Zip différent de l'empreinte | Corriger **SHA-256 du modèle** |
| `error` · `wake word not in model` | Mot-clé hors du vocabulaire | Choisir d'autres mots |
| `error` · `microphone unavailable` | Micro pris par une autre app | Fermer l'autre app ; nouvel essai dans 5 min ou réenregistrer les réglages |
| `error` · `…libvosk…` | Processeur non ARM (émulateur x86) | La voix n'existe que sur ARM |
| Rien ne se passe | Phrase hors grammaire ou confiance trop basse | Regarder les événements `voice` et `/api/logs` |
