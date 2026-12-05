# Changelog

Les versions à partir de la 0.3.4 sont rédigées par release-please d'après les messages de
commit (Conventional Commits). Les entrées antérieures sont reconstituées depuis `specs/06-backlog.md`.

## [0.4.3](https://github.com/TanguyBaudrin/tabkiosk/compare/v0.4.2...v0.4.3) (2026-12-05)


### Fonctionnalités

* réponses parlées variées (FEAT-038) ([eba846c](https://github.com/TanguyBaudrin/tabkiosk/commit/eba846cb0d104f552da057f757844101f7ad19ff))

## [0.4.2](https://github.com/TanguyBaudrin/tabkiosk/compare/v0.4.1...v0.4.2) (2026-12-05)


### Fonctionnalités

* minuteurs à la voix en surimpression (FEAT-037) ([4fbaa8b](https://github.com/TanguyBaudrin/tabkiosk/commit/4fbaa8b64f2f239e56f0fd7685eadeeafad3d1d7))

## [0.4.1](https://github.com/TanguyBaudrin/tabkiosk/compare/v0.4.0...v0.4.1) (2026-12-05)


### Fonctionnalités

* interface d'administration web (/admin) ([d66fc24](https://github.com/TanguyBaudrin/tabkiosk/commit/d66fc24c378f2fa745f959ba846303ef2df4fbb8))


### Corrections

* garder le CPU et le Wi-Fi éveillés écran éteint (BUG-017) ([325db9c](https://github.com/TanguyBaudrin/tabkiosk/commit/325db9cd255f93a416a105d44fc6e2d0daa8222d))
* garder le CPU et le Wi-Fi éveillés écran éteint (BUG-017) ([10fb1be](https://github.com/TanguyBaudrin/tabkiosk/commit/10fb1be5b13763ea4e990dd3110b755730e371c3))

## [0.4.0](https://github.com/TanguyBaudrin/tabkiosk/compare/v0.3.3...v0.4.0) (2026-12-05)


### Fonctionnalités

* voix locale « hey jarvis » avec Vosk (v0.4.0) ([779552f](https://github.com/TanguyBaudrin/tabkiosk/commit/779552f639f9631cb163351853fb42506ea316e5))
* voix locale « hey jarvis » avec Vosk (v0.4.0) ([23220df](https://github.com/TanguyBaudrin/tabkiosk/commit/23220df1258f1730a5fefd03a6e058df0749e704))

## 0.3.3 (2026-12-05)

Build de recette de la mise à jour OTA.

### Sécurité

* Permissions `CAMERA` et `RECORD_AUDIO` retirées du manifeste, ainsi que les `uses-feature` caméra et micro (TD-008).

### CI

* Build, tests JVM et contrôle de signature sur GitHub Actions ; publication en GitHub Release sur tag (TD-003).

## 0.3.2 (2026-12-05)

### Fonctionnalités

* Profils de navigation : cookies et sessions séparés, PIN optionnel, bouton en bas de la barre, commandes `profile`, `setProfile`, `deleteProfile`, `select` Home Assistant (FEAT-034).

## 0.3.1 (2026-12-02)

### Fonctionnalités

* Barre de 5 raccourcis à gauche avec favicons, commandes `shortcut` et `setShortcut`, boutons et champs texte Home Assistant (FEAT-031, FEAT-033).

### Retraits

* Playlist supprimée : commandes, réglages, état et entité HA ; anciennes clés purgées (FEAT-032).

## 0.3.0 (2026-12-02)

### Fonctionnalités

* Mise à jour OTA par commande `update` (FEAT-015).
* Découverte MQTT Home Assistant (FEAT-016).
* Export et import de la configuration, `/api/config` (FEAT-003).
* Redémarrage distant, blocage de la désinstallation (FEAT-004, FEAT-005).
* Veille programmée par plage horaire et inactivité (FEAT-007).
* Paramètres de `showPage`, options de capture, volume et mute (FEAT-011, FEAT-012, FEAT-013).
* Liste blanche d'URLs, limitation de débit HTTP, TLS MQTT avec CA privée (FEAT-014, FEAT-017, FEAT-018).

## 0.2.0 (2026-12-02)

Fiabilité et sécurité, recettée sur la Tab A.

### Corrections

* API HTTP fail-closed, token comparé en temps constant (BUG-001).
* Validation centralisée des commandes : `400` en cas de refus, `500` en cas d'échec (BUG-002, BUG-011, BUG-016).
* Transports idempotents, arrêt MQTT asynchrone, watchdog qui relance aussi l'activité (BUG-004, BUG-009, BUG-010).
* État de l'écran réel, `appUptime` distinct de l'uptime de l'appareil (BUG-006, BUG-007).
* Chemins `/local/` par liste blanche, corps HTTP limité à 64 Ko, identifiants validés, moteur TTS unique (BUG-012 à BUG-015).

### Fonctionnalités

* Journaux consultables à distance, `/api/logs` (FEAT-002).
* Sortie du mode kiosque protégée par PIN (FEAT-006).

## 0.1.0

Socle : WebView plein écran, réglages protégés par PIN, API HTTP, MQTT, device owner, démarrage
au boot et watchdog, pages locales, bridge JS, capture d'écran, synthèse vocale.
