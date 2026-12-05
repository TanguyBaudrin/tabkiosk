# Sortir du mode kiosque

Objectif : reprendre la main sur une tablette verrouillée (lock task) pour une intervention,
sans désactiver le device owner ni le réglage **Verrouillage kiosque**.

> La suspension dure jusqu'au prochain redémarrage de l'app ou de la tablette : ensuite, le lock
> task reprend tout seul si `kiosk_lock` est actif.

## Sur la tablette

1. 5 taps rapides dans le coin supérieur gauche.
2. Saisir le PIN des réglages.
3. Appuyer sur **Quitter le kiosque**.

Le lock task est levé et la barre d'état réapparaît. Un PIN faux affiche « PIN incorrect » et
laisse le kiosque verrouillé.

Pour reverrouiller sans redémarrer : 5 taps → PIN → **Reverrouiller le kiosque**.

## À distance (HTTP)

```bash
curl -s -H "X-Token: $TOKEN" -H "Content-Type: application/json" \
     -d '{"cmd":"exitKiosk","pin":"1234"}' "$KIOSK/api/command"
# {"ok":true,"lockTask":false}

curl -s -H "X-Token: $TOKEN" "$KIOSK/api/command?cmd=enterKiosk"
```

## À distance (MQTT)

```bash
mosquitto_pub -h "$BROKER" $CREDS -t "$BASE/cmd" -m '{"cmd":"exitKiosk","pin":"1234"}'
mosquitto_pub -h "$BROKER" $CREDS -t "$BASE/cmd" -m '{"cmd":"enterKiosk"}'
```

## Vérifier

- `GET /api/state` → `"kioskLock": false` après la sortie, `true` après le reverrouillage.
- `GET /api/logs` → `kiosk: lock task levé par PIN`.

## Si ça ne suffit pas

- Désactiver durablement : réglages → décocher **Verrouillage kiosque** → enregistrer, puis
  redémarrer l'app.
- Le PIN est envoyé en clair sur le LAN en HTTP : préférer la méthode sur la tablette, ou MQTT
  sur `ssl://`.
- Retirer le device owner reste impossible sans réinitialisation d'usine : voir le
  [tutoriel 02](../tutoriels/02-mode-kiosque-device-owner.md#8-revenir-en-arrière).
