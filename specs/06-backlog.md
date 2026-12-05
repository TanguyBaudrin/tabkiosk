# 06 — Backlog

Tâches actionnables, ordonnées. Une tâche ne se ferme que si son **critère d'acceptation** est
vérifié et si `specs/` + `docs/` sont à jour.

## Légende

| Champ | Valeurs |
|---|---|
| Priorité | `P0` sécurité/perte de données, `P1` fiabilité/usage, `P2` confort, `P3` plus tard |
| Effort | `S` ≤ 1/2 j, `M` 1-3 j, `L` > 3 j |
| Statut | `À faire`, `En cours`, `À recetter` (code + docs + build OK, test API 27 restant), `Fait`, `Abandonné` |

Les identifiants ne sont jamais réutilisés. Les numéros `FEAT-001` et `FEAT-008` ont été fusionnés
dans `BUG-001` et `BUG-007` : ne pas les réattribuer.

## Prochaines actions (ordre recommandé)

La v0.2.0 est recettée et close. 0.3.2 est installée sur la Tab A (2026-12-05) et la bascule de
profil y fonctionne ; les autres critères v0.3.x restent à dérouler. Git est initialisé (TD-004).
La 0.3.3 est publiée par la CI (Release `v0.3.3`) et **installée par OTA sur la Tab A le 2026-12-05**
(`mise run ota`, depuis l'URL de la Release) : cas nominal validé. release-please est en place.

| # | Tâche | Pourquoi maintenant | Réf. |
|---|---|---|---|
| 1 | Recetter les cas de refus OTA : APK debug (`signature mismatch`), mauvais `sha256`, retour à 0.3.2 (`downgrade refused`) | Dernier critère de FEAT-015 | FEAT-015 |
| 2 | Recetter la découverte HA (entités, raccourcis, `select` profil) | Critère de sortie v0.3.0/v0.3.1 | FEAT-016, FEAT-031, FEAT-033 |
| 3 | Finir les critères FEAT-034 (PIN, 5 échecs, reboot, sessions « Commun ») et dérouler les autres recettes v0.3.x | Clore v0.3.x | 05-roadmap |
| 4 | Recetter la mise à jour depuis HA (package du how-to, carte « Mise à jour disponible », **Installer**) | Remplace FEAT-035, aucun code dans l'app | FR-SYS-12 |
| 5 | Compléter les tests JVM (routeur) | Base posée en v0.3.0 | TD-001 |

La v0.4.x est recettée sur la Tab A le 2026-12-05 : voix locale (FEAT-025 à FEAT-030), BUG-017,
interface d'administration web (FEAT-036, v0.4.1) et minuteurs (FEAT-037, v0.4.2). Restent les
recettes v0.3.x ci-dessus.

## Statut FEAT-037 (recetté le 2026-12-05)

| Réf. | Statut | Livré | Recette sur la Tab A |
|---|---|---|---|
| FEAT-037 | Fait | Commande `timer`, `TimerBook` (pur), `Timers` (alarme exacte, sonnerie, persistance), `TimerOverlay`, ~320 phrases intégrées (`TimerGrammar`, `voice_timers`), état `timers`, événement `timer`, carte et réglage dans `/admin`. Vérifié sur PC avec le vrai modèle FR et une voix de synthèse : tous les mots dans le vocabulaire, grammaire chargée en ~55 ms, 9 textes justes sur 12 (confiances basses dues à la synthèse), aucune régression sur les enregistrements de la v0.4.0 | « Hey Jarvis, minuteur cinq minutes » ⇒ carte `5 min` qui décompte ; pause/reprise/arrêt à la voix et au toucher ; 2 minuteurs en même temps ; écran éteint (`screenOff`) ⇒ réveil, phrase et bips à l'échéance ; « Hey Jarvis, stop » pendant la sonnerie ⇒ silence ; 2 min sans réponse ⇒ `expired` ; bascule de profil pendant un minuteur ⇒ minuteur restauré ; `timer` par HTTP et MQTT ; 10 min de conversation/TV sans faux départ de minuteur |
| TD-001 | Partiel | +9 tests JVM (`TimerBook`, `TimerGrammar`, fusion de grammaire) | `testReleaseUnitTest` vert (43 tests) |

## Statut v0.4.0 (recetté le 2026-12-05)

| Réf. | Statut | Livré | Recette sur la Tab A |
|---|---|---|---|
| FEAT-025 | Fait | Mot-clé « hey jarvis » par Vosk (grammaire `mot-clé`, `mot-clé + phrase`, `[unk]`), seuil par mot | Voix activée ⇒ point blanc ; « Hey Jarvis » ⇒ point rouge en ≤ 1 s ; 10 min de conversation/TV sans faux réveil ; « Hier soir, Jarvis et moi… » ⇒ rien |
| FEAT-026 | Fait | Vosk FR (`vosk-android` 0.3.75), modèle téléchargé et vérifié (`VoiceModel`), grammaire fermée, fenêtre de 6 s, vocabulaire contrôlé | 30 phrases à 1-2 m, taux noté ; phrase hors grammaire ⇒ `rejected` ; `find /data/data/com.tanguy.tabkiosk -name "*.wav" -o -name "*.pcm"` vide ; seul le zip passe sur le réseau |
| FEAT-027 | Fait | Point en haut à droite : blanc micro ouvert, rouge fenêtre de commande | Visible sur toutes les pages, y compris pendant une bascule de profil ; disparaît à `voice false` |
| FEAT-028 | Fait | Événement `voice` (`wake`, `command`, `rejected`) | `mosquitto_sub …/event` : un événement par phrase ; automatisation HA de l'how-to déclenchée |
| FEAT-029 | Fait | Réglages (écoute, mot-clé, grammaire, seuil, modèle), commande `voice`, `switch/voice` et `sensor/voice_text` HA, état `voice`, permission micro (device owner ou dialogue) | Off au premier lancement ; `voice false` ⇒ micro fermé < 1 s ; grammaire modifiée ⇒ relance sans retéléchargement ; mot inconnu ⇒ listé dans `missingWords` ; mauvais SHA ⇒ `error` |
| FEAT-030 | Fait | `voice_reply` : « D'accord », « Je n'ai pas pu le faire », « Je n'ai pas compris » | Réponse audible, aucune auto-détection du mot-clé par la TTS |
| TD-001 | Partiel | +9 tests JVM (`VoiceGrammar` : grammaire, décisions dont cas mesurés avec le vrai modèle, table de symboles) | `testReleaseUnitTest` vert (34 tests) |

## Statut v0.3.3

| Réf. | Statut | Livré | Recette sur la Tab A |
|---|---|---|---|
| TD-008 | Fait | `CAMERA`, `RECORD_AUDIO`, `uses-feature` caméra/micro retirés du manifeste | `aapt2 dump badging` sans ces permissions ; OTA 0.3.2 → 0.3.3 réussie sur la Tab A (2026-12-05) |
| TD-004 | Fait | Dépôt Git initialisé, poussé sur GitHub (public) ; `dist/` (APK de recette) ignoré | — |
| TD-003 | Fait | `.github/workflows/build.yml` : tests JVM + APK release à chaque push/PR, artefact 90 j ; tag `v*` ⇒ GitHub Release (APK + SHA-256) ; contrôles `minSdk`/`targetSdk`, certificat attendu, tag = `versionName` | Validé le 2026-12-05 : secrets enregistrés, `main` vert, tag `v0.3.3` ⇒ Release, certificat `5a48c36e…` identique, APK de la Release installé par OTA sur la Tab A |

## Statut v0.3.2

| Réf. | Statut | Livré | Recette sur la Tab A |
|---|---|---|---|
| FEAT-034 | À recetter | Profils de navigation : `Profiles` (validation, PIN haché, `swapDataDir`), `ProfileManager` (échange de `app_webview` au démarrage, bascule par redémarrage), bouton en bas de la barre, section des réglages, commandes `profile`/`setProfile`/`deleteProfile`, état `profile`/`profiles`, `select/profile` HA, événement `profile` | Sans profil ⇒ pas de bouton ; créer « Alice » (PIN) et « Bob » ; se connecter à TidyQuest dans Alice ⇒ déconnecté dans Bob ⇒ reconnecté au retour dans Alice ; PIN faux refusé, 5 échecs ⇒ 30 s ; après bascule : lock task actif, pas de lanceur, MQTT `offline` puis `online`, bascule ≤ 5 s ; `profile {"name":"Bob"}` ⇒ bascule, nom inconnu ⇒ `400` ; `setProfile`/`deleteProfile` par MQTT, option HA à jour ; `deleteProfile 0` ⇒ `400` ; suppression ⇒ `profiles/<n>` absent ; aucun PIN dans `/api/logs` ni dans `/api/config` sans `secrets=1` ; reboot ⇒ profil conservé ; sessions d'avant la mise à jour présentes dans « Commun » |
| TD-001 | Partiel | +4 tests JVM (`Profiles` : PIN, hachage, nom, échange de dossiers) | `testReleaseUnitTest` vert (25 tests) |

## Statut v0.3.1

| Réf. | Statut | Livré | Recette sur la Tab A |
|---|---|---|---|
| FEAT-031 | À recetter | Barre `ShortcutBar` (5 emplacements `shortcut_<n>_url`/`_label`), favicons `FaviconCache` (cache disque 7 j, `onReceivedIcon`), commande `shortcut`, état `shortcuts`, boutons HA `shortcut_<n>` | Aucun raccourci ⇒ pas de barre ; emplacements 1 et 4 ⇒ 2 boutons avec favicon (HA + site externe), appui ⇒ page affichée et surlignée ; hotspot 5 taps toujours fonctionnel ; URL hors liste blanche ⇒ refusée ; `shortcut index 2` ⇒ page ; emplacement vide ⇒ `400` ; boutons HA présents |
| FEAT-032 | À recetter | `Playlist` supprimée : commandes, réglages, `state.playlist`, entité HA ; clés `playlist*` purgées et ignorées à l'import | `{"cmd":"playlist",…}` / `next` ⇒ `400` ; `/api/state` sans `playlist` ; `switch.…_playlist` disparu de HA ; import d'un export 0.3.0 ⇒ `200` |
| FEAT-033 | À recetter | Commande `setShortcut` (partielle, validation partagée `Shortcuts.validate`), 10 entités texte HA (catégorie Configuration), republication HA sans reconnexion | Champ HA « Raccourci 2 : URL » modifié ⇒ bouton à jour sur la tablette, aucune reconnexion dans `/api/logs` ; URL vidée ⇒ bouton retiré (tablette et HA) ; URL hors liste ⇒ événement `error`, champ HA revenu à l'ancienne valeur |
| TD-001 | Partiel | +7 tests JVM (`Shortcuts` : icône, origine, initiale, validation) | `testReleaseUnitTest` vert (21 tests) |

## Statut v0.3.0

| Réf. | Statut | Livré | Recette sur la Tab A |
|---|---|---|---|
| FEAT-015 | À recetter | Commande `update {url, sha256}` : téléchargement, contrôle paquet/signature/version, `PackageInstaller` ; état `update`, événement MQTT `update` | Nominal **validé le 2026-12-05** (0.3.2 → 0.3.3 depuis la Release GitHub, sans confirmation, device owner conservé). Reste : APK debug ⇒ `signature mismatch`, mauvais `sha256`, 0.3.2 ⇒ `downgrade refused` |
| FEAT-016 | À recetter | `HaDiscovery` : 10 entités, disponibilité par `state`, retrait à la désactivation | Entités visibles dans HA ; interrupteur écran et luminosité effectifs ; désactivation ⇒ entités retirées |
| FEAT-003 | À recetter | `GET`/`POST /api/config`, validation tout ou rien, secrets avec `?secrets=1` | Export complet → `pm clear` → import ⇒ réglages restaurés ; clé inconnue ⇒ `400`, rien modifié |
| FEAT-004 | À recetter | Commande `reboot` (device owner, après 1 s) | Tablette redémarre, kiosque relancé |
| FEAT-005 | À recetter | Option `block_uninstall` via `applyPolicies` | Option on ⇒ `adb uninstall` refusé ; off ⇒ autorisé |
| FEAT-007 | À recetter | `SleepSchedule` : plage horaire (passe minuit) + inactivité | Plage dans 2 min ⇒ écran éteint puis rallumé ; inactivité 1 min ⇒ éteint |
| FEAT-009 | Abandonné | Retiré avec la playlist (FEAT-032) | — |
| FEAT-011 | À recetter | `showPage` `title`/`msg` (alert), `reason` (offline) | Alerte affichée avec accents et apostrophe |
| FEAT-012 | À recetter | `/api/screenshot?scale&format&quality` | `scale=0.5&format=jpeg` ⇒ JPEG de demi-taille, plus léger |
| FEAT-013 | À recetter | Commandes `volume`, `mute`, `unmute` ; état `volume`, `muted` | `volume 30` audible ; `mute` ⇒ `speak` muet |
| FEAT-014 | À recetter | `UrlPolicy` + option `url_whitelist` ; liens bloqués dans la page | Hôte hors liste ⇒ `400` ; lien vers un hôte non listé ⇒ toast, page inchangée |
| FEAT-017 | À recetter | `RateLimiter` : 10 échecs/min/IP, `http_rate_limit` (défaut 60) | 11 tokens faux ⇒ `429` ; 61 requêtes/min ⇒ `429` |
| FEAT-018 | À recetter | `MqttTls` : CA privée, certificat client PEM | Mosquitto TLS avec CA privée et `require_certificate` ⇒ connecté |
| TD-001 | Partiel | 14 tests JVM (liste blanche, plage horaire, validations) | `mise exec -- ./gradlew :app:testReleaseUnitTest` vert |

## Statut v0.2.0 (recette validée le 2026-12-02)

| Réf. | Statut | Livré | Recette sur la Tab A |
|---|---|---|---|
| BUG-001 | Fait | Fail-closed, comparaison en temps constant, token vide régénéré (démarrage et réglages) | Vider le token dans les prefs ⇒ `401` partout sauf `/health` |
| BUG-002 | Fait | `/api/show` passe par le routeur ; `400` refus, `500` échec, aucun crash ; URL d'intent prise en compte au démarrage à froid | `url=ftp://x` ⇒ `400` ; activité tuée puis `/api/show` ⇒ URL affichée |
| BUG-003 | Fait | Index courant ; `next`/`prev` en boucle, relance du `dwell` | A,B,C : next×3 ⇒ B,C,A ; prev depuis A ⇒ C ; pas de saut au tick |
| BUG-004 | Fait | `ensureTransports` par empreinte | Ouvrir/fermer les réglages ⇒ aucune reconnexion MQTT (`/api/logs`) |
| BUG-005 | Fait | `Playlist.stop()` dans `onDestroy` | `restart` pendant une playlist ⇒ `playlist:false`, plus de tick |
| BUG-006 | Fait | `appUptime` ajouté | `appUptime` < `uptime`, remis à 0 après redémarrage de l'app |
| BUG-007 | Fait | `isInteractive` + récepteur écran | Bouton power ⇒ `screen:"off"` publié aussitôt |
| BUG-008 | Fait | Port validé 1024-65535, valeur stockée bornée | Port 0 / 99999 ⇒ message, ancien port actif |
| BUG-009 | Fait | Watchdog relance service et activité (si `launch_on_boot`) | `am stop-service` ⇒ service relancé ≤ 5 min |
| BUG-010 | Fait | Connexion/arrêt Paho sur thread dédié | Enregistrer avec broker injoignable ⇒ pas de gel |
| BUG-011 | Fait | Liste blanche `LocalPages` | `showPage foo` ⇒ `400` / événement `error` |
| BUG-012 | Fait | `/local/` par liste blanche | `/local/..%2F..%2Fetc` ⇒ `404` |
| BUG-013 | Fait | `Content-Length` > 64 Ko ⇒ `413` ; JSON invalide ⇒ `400` | Corps de 1 Mo ⇒ `413` |
| BUG-014 | Fait | `device_id` et `mqtt_base` validés | Identifiant vide ou `a/b` ⇒ refusé |
| BUG-015 | Fait | Moteur TTS unique, `shutdown` à l'arrêt du service | 10 `speak` rapides ⇒ pas de crash, dernier prononcé |
| BUG-016 | Fait | `400` explicite pour paramètre non scalaire | `GET ?cmd=playlist&urls=a&urls=b` ⇒ `400` |
| FEAT-002 | Fait | `KioskLog` + `GET /api/logs` | 200 lignes max, aucun token/mot de passe/PIN |
| FEAT-006 | Fait | Bouton PIN **Quitter/Reverrouiller le kiosque**, `exitKiosk`/`enterKiosk` | PIN correct ⇒ lock task levé ; faux ⇒ refus |
| TD-016 | Fait | `pendingUrl` supprimé (corrige l'URL d'intent écrasée au démarrage) | Voir BUG-002 |
| DOC-003, DOC-004, DOC-006 | Fait | Schéma d'état, limites GET, fail-closed documentés | Relecture |

Hors périmètre initial mais livré : comparaison du token en temps constant (moitié de
`FEAT-017`, la limitation de débit reste à faire), publication `offline` retenue lors d'un arrêt
MQTT volontaire, champ d'état `kioskLock`.

Changement de contrat : une commande refusée en HTTP répond désormais `400` (auparavant `200`
avec `ok:false`). Les automatisations qui testaient uniquement `ok` ne sont pas affectées.

## Bugs

| ID | Prio | Zone | Eff. | Constat | Critère d'acceptation |
|---|---|---|---|---|---|
| BUG-001 | P0 | HTTP | S | `httpToken` vide ⇒ auth désactivée (`HttpApiServer`) | Token vide ⇒ `401` sur toutes les routes protégées ; `/health` reste `200` ; les réglages refusent ou régénèrent un token vide |
| BUG-002 | P1 | HTTP | S | `/api/show` répond `200` même pour un schéma refusé ; exception possible dans `runOnMain` si l'activité ne peut pas démarrer | Schéma refusé ⇒ `400` ; échec de démarrage ⇒ `500` propre, aucun crash |
| BUG-003 | P1 | Playlist | S | `next()` saute une page et `prev()` rejoue la page suivante (`Playlist`) | Depuis A : next→B, next→C, next→A ; prev depuis A→C ; aucun doublon au tick suivant |
| BUG-004 | P1 | Service | M | `onStartCommand` appelle `applyConfig()` à chaque `start()`, et l'activité appelle `start()` à chaque `onCreate` | Ouvrir/fermer les réglages ne coupe ni MQTT ni HTTP ; `start()` réutilise l'instance |
| BUG-005 | P1 | Playlist | S | `Playlist.stop()` n'est jamais appelé dans `onDestroy` | Destruction de l'activité ⇒ 0 tick, `playlistRunning=false` |
| BUG-006 | P2 | État | S | `uptime` est l'uptime de l'appareil, pas de l'app (`State`) | `appUptime` ajouté, `uptime` documenté comme uptime device, schéma aligné |
| BUG-007 | P2 | État | S | `screen` est approximé par les commandes ; faux après bouton power ou timeout | Utiliser `PowerManager.isInteractive` ; l'état change au plus tard au heartbeat |
| BUG-008 | P1 | Réglages | S | Port HTTP non validé (0, 99999 acceptés) | Port hors 1024-65535 refusé avec message ; ancienne valeur conservée |
| BUG-009 | P1 | Watchdog | M | Le watchdog ne vérifie que le service et ne relance pas l'activité ; la doc a été corrigée sur `force-stop` | Le watchdog relance le service après `am stop-service` ; la relance de l'activité est assurée ou documentée comme non garantie |
| BUG-010 | P2 | MQTT | S | `stop()` bloque le thread principal jusqu'à 1 s (`waitForCompletion`) | Arrêt asynchrone ; enregistrement des réglages sans jank ni ANR |
| BUG-011 | P1 | Commandes | S | `showPage` accepte n'importe quel nom ; page inconnue ⇒ page hors ligne | Whitelist `status`, `screensaver`, `offline`, `alert` ; nom inconnu ⇒ `400` |
| BUG-012 | P2 | HTTP | S | `local()` assainit par `replace("..", "")`, insuffisant | Whitelist de noms de fichiers ; tout chemin non canonique ⇒ `404` |
| BUG-013 | P2 | HTTP | S | Aucune limite de taille du corps POST | Corps > 64 Ko ⇒ `413`, mémoire bornée |
| BUG-014 | P2 | Config | S | `deviceId` peut être vide ⇒ topic `tabkiosk/` et client ID `tabkiosk-` | Identifiant vide refusé ou régénéré ; topic toujours valide |
| BUG-015 | P1 | Audio | M | TTS recréé à chaque `speak`, jamais libéré, course possible entre appels | Moteur unique, `shutdown` maîtrisé, 10 appels rapides sans crash, dernier message prononcé |
| BUG-016 | P2 | HTTP | S | `GET /api/command` ne peut pas exprimer `urls[]` ; échec ambigu | `400` explicite pour les paramètres non scalaires, ou support d'un paramètre `payload` JSON |
| BUG-017 | P1 | Service | S | Écran éteint ⇒ appareil « indisponible » dans HA (constaté le 2026-12-05 en 0.4.0). Cause probable : aucun wake lock, le CPU se suspend et le Wi-Fi s'économise, le keep-alive Paho (30 s) s'arrête, le broker publie le LWT `offline` ; commandes MQTT/HTTP et mot-clé vocal perdus jusqu'au réveil — **Fait** (recetté le 2026-12-05) : `PARTIAL_WAKE_LOCK` + `WifiLock` `FULL_HIGH_PERF` tenus par `KioskService` | Écran éteint 30 min : `state` reste `online` dans HA, `screenOn` depuis HA rallume l'écran, « Hey Jarvis » rallume l'écran, aucune « connexion perdue » dans `/api/logs` |

## Fonctionnalités — v0.2.0

| ID | Prio | Eff. | Description | Critère d'acceptation |
|---|---|---|---|---|
| FEAT-002 | P1 | M | Journaux consultables : anneau mémoire + `GET /api/logs` | 200 dernières lignes, sans token ni mot de passe |
| FEAT-006 | P1 | M | Sortie de kiosque protégée par PIN (`stopLockTask`) | PIN correct ⇒ lock task levé ; mauvais PIN ⇒ refus |

## Fonctionnalités — v0.3.0

| ID | Prio | Eff. | Description | Critère d'acceptation |
|---|---|---|---|---|
| FEAT-003 | P2 | M | Export/import JSON de la configuration | Export puis import restaure tous les réglages |
| FEAT-004 | P2 | S | Redémarrage distant (device owner) | Commande `reboot` exécutée, appareil redémarre |
| FEAT-005 | P2 | S | Blocage de la désinstallation | `setUninstallBlocked` effectif, réversible |
| FEAT-007 | P2 | M | Veille programmable (plage horaire, idle) | Écran éteint/allumé selon la plage |
| FEAT-009 | P2 | S | ~~Démarrage automatique de la playlist~~ — Abandonné (FEAT-032) | — |
| FEAT-011 | P2 | S | Paramètres natifs de `showPage` (`title`, `msg`) | Alerte affichée sans URL `file://` complète |
| FEAT-012 | P2 | S | Options de capture (échelle, JPEG, qualité) | Paramètres respectés, taille réduite |
| FEAT-013 | P2 | S | Contrôle du volume et mute | Commandes volume/mute effectives |
| FEAT-014 | P2 | M | Liste blanche d'URLs configurable | URL hors liste refusée |
| FEAT-015 | P2 | L | Mise à jour APK pilotée par HTTP/MQTT | APK téléchargé, signature vérifiée, device owner conservé |
| FEAT-016 | P2 | M | Découverte MQTT Home Assistant | Entités découvertes sur une instance locale |
| FEAT-017 | P2 | M | Token en temps constant + limitation de débit | Pas de timing exploitable, 429 au-delà du seuil |
| FEAT-018 | P2 | M | CA personnalisée / certificat client MQTT | Broker TLS privé accepté |
| FEAT-019 | P3 | M | Profils de configuration | Deux profils commutables |
| FEAT-020 | P3 | M | File d'alertes avec priorité | Alertes ordonnées, non écrasées |
| FEAT-021 | P3 | S | Helper ADB Wi-Fi documenté et scripté | Script connecte et installe à distance |
| FEAT-022 | P3 | S | Vérification de synchronisation horaire | Alerte si dérive > 5 min |
| FEAT-023 | P3 | M | Comportement selon batterie | Luminosité/veille adaptées au niveau |
| FEAT-024 | P3 | M | Thème et libellés des pages locales | Thème clair/sombre, FR/EN |

## Fonctionnalités — v0.3.1

| ID | Prio | Eff. | Description | Critère d'acceptation |
|---|---|---|---|---|
| FEAT-031 | P2 | M | Barre de 5 raccourcis à gauche (URL + libellé, favicon), commande `shortcut`, boutons HA | FR-SC-01 à FR-SC-09 vérifiées sur la Tab A |
| FEAT-032 | P2 | S | Suppression de la playlist (carrousel) : code, commandes, réglages, état, entité HA | Plus aucune trace fonctionnelle ; anciennes commandes ⇒ `400` ; ancien export importable |
| FEAT-033 | P2 | S | Réglages des raccourcis exposés dans Home Assistant (entités texte) + commande `setShortcut` | FR-SC-10 vérifiée sur la Tab A |

## Fonctionnalités — v0.3.2

| ID | Prio | Eff. | Description | Critère d'acceptation |
|---|---|---|---|---|
| FEAT-034 | P2 | M | Profils de navigation (cookies/sessions séparés, PIN 4 chiffres, bouton en bas de la barre, gestion réglages + MQTT/HTTP, `select` HA) | FR-PRF-01 à FR-PRF-08 vérifiées sur la Tab A |

## Fonctionnalités — v0.3.4 (abandonnée)

| ID | Prio | Eff. | Description | Critère d'acceptation |
|---|---|---|---|---|
| FEAT-035 | P2 | M | **Abandonné (2026-12-05)** : remplacé par un package Home Assistant sans code dans l'app ([how-to](../docs/how-to/mettre-a-jour-depuis-home-assistant.md) : capteur REST sur la dernière GitHub Release, entité MQTT `update`, automatisation qui envoie `update {url, sha256}`). Périmètre initial : manifeste JSON (`ota_manifest_url`, vérifié toutes les `ota_check_hours`), commande `checkUpdate`, `update` sans argument, état `latestVersion`/`latestVersionCode`/`updateAvailable`/`updateNotes`/`updateChecked`, événement `update_available`, entités HA `update/app` et `button/check_update`, réglages, tâche mise qui écrit le manifeste à côté de l'APK, tests JVM de l'analyse du manifeste | FR-SYS-10 à FR-SYS-13 vérifiées sur la Tab A : manifeste 0.3.5 publié ⇒ carte HA « Mise à jour disponible » ; **Installer** ⇒ 0.3.5 installée, device owner conservé ; manifeste invalide ⇒ `lastError`, rien installé ; 24 h sans action ⇒ rien installé |

## Fonctionnalités — v0.4.0 (voix)

| ID | Prio | Eff. | Description | Critère d'acceptation |
|---|---|---|---|---|
| FEAT-025 | P2 | L | Mot-clé local « hey jarvis » (Vosk seul ; Porcupine écarté le 2026-12-05) | Mot-clé détecté ≤ 1 s, aucun réseau |
| FEAT-026 | P2 | L | Vosk FR à grammaire fermée | 30 phrases reconnues, aucune persistance audio |
| FEAT-027 | P0* | S | Indicateur d'écoute | Voyant visible pendant l'écoute |
| FEAT-028 | P2 | S | Publication des transcriptions | Événement `voice` horodaté sur `<base>/event` |
| FEAT-029 | P2 | M | Réglages voix (off par défaut, seuil, grammaire, modèle), commande `voice`, entités HA | Option off au premier lancement, réglages persistants |
| FEAT-030 | P3 | S | Réponses TTS optionnelles | Réponse activable, désactivable |

\* P0 dès que la voix est activée.

## Fonctionnalités — v0.4.x (administration web)

| ID | Prio | Eff. | Description | Critère d'acceptation |
|---|---|---|---|---|
| FEAT-036 | P2 | M | **Fait** (recetté le 2026-12-05) — Interface d'administration web `/admin` : page statique embarquée (état, pilotage, capture, journaux, réglages), token saisi dans la page, `GET /api/config?defaults=1` | Depuis un PC du LAN : connexion par token, mauvais token refusé, état à jour, `screenOff`/`screenOn`, URL, luminosité, raccourci modifié, capture, journaux, réglage modifié et appliqué, valeur invalide refusée sans effet ; token absent des URL (journaux du serveur) |

## Fonctionnalités — minuteurs

| ID | Prio | Eff. | Description | Critère d'acceptation |
|---|---|---|---|---|
| FEAT-037 | P2 | M | **Fait** (recetté le 2026-12-05) — Minuteurs à la voix affichés en surimpression : lancement (« Hey Jarvis, minuteur cinq minutes »), pause, reprise, arrêt (voix, toucher, HTTP, MQTT), sonnerie écran éteint, persistance, état `timers`, événement `timer` | FR-TIM-01 à FR-TIM-07 vérifiées sur la Tab A (voir « Statut FEAT-037 ») |
| FEAT-038 | P3 | S | **À recetter** — Réponses parlées variées : ≥ 10 formules par action (confirmation, échec, incompréhension, minuteurs), tirage sans répéter les 3 dernières, tutoiement, non configurable (`Replies`, tests JVM). Pause avant les bips de fin portée de 3 à 4 s pour les formules plus longues | Sur la Tab A, `voice_reply` coché : 5 commandes de suite ⇒ 5 réponses différentes ; « minuteur d'une minute » ⇒ durée bien prononcée ; fin de minuteur ⇒ phrase entendue en entier avant les bips |

## Dette technique

| ID | Prio | Eff. | Description | Critère d'acceptation |
|---|---|---|---|---|
| TD-001 | P1 | M | Tests unitaires : routeur, validation d'URL, raccourcis, état | Chemins critiques couverts, exécutables hors appareil |
| TD-002 | P1 | L | Tests instrumentés API 27 | Recette reproductible sur émulateur et Tab A |
| TD-003 | P1 | M | CI : build release + vérification de signature | Build vert à chaque push, APK artefact — **Fait** (2026-12-05) |
| TD-004 | P1 | S | Initialiser Git et une convention de branches | Dépôt versionné, `main` protégée — **Fait** (dépôt initialisé ; protection de `main` sans objet tant qu'il n'y a pas de remote) |
| TD-005 | P2 | M | Journalisation structurée (niveaux, ring buffer) | Logs exploitables sans `adb` |
| TD-006 | P2 | M | Modèle de commandes typé (sealed classes) | Validation centralisée, pas de `when` sur strings |
| TD-007 | P2 | M | Interfaces de transport + injection légère | Routeur testable sans HTTP/MQTT |
| TD-008 | P1 | S | Retirer `CAMERA`/`RECORD_AUDIO` tant que la voix n'existe pas (`RECORD_AUDIO` revenue avec la voix en v0.4.0) | Manifest sans permission inutilisée — **Fait** (v0.3.3) |
| TD-009 | P2 | S | Licences tierces (NanoHTTPD BSD, Paho EPL/EDL) | `THIRD-PARTY.md` présent |
| TD-010 | P2 | S | Versioning et `CHANGELOG.md` | Chaque version documentée — **À recetter** (release-please, `version.txt`, `CHANGELOG.md` ; première PR de release à observer) |
| TD-011 | P2 | M | Passe accessibilité des réglages | Libellés, focus, tailles tactiles |
| TD-012 | P3 | M | R8/proguard si minification souhaitée | APK réduit, règles testées |
| TD-013 | P3 | M | Stratégie de migration des clés de préférences | Version de schéma + migration |
| TD-014 | P3 | S | Captures d'écran dans la documentation | Docs illustrées |
| TD-015 | P2 | S | `ipAddress()` préfère `wlan0` | IP LAN correcte même avec VPN |
| TD-016 | P3 | S | Supprimer la redondance `pendingUrl` | Code simplifié, comportement identique |
| TD-017 | P2 | S | Audit des timeouts et limites NanoHTTPD | Pas de thread bloqué sur requête lente |

## Documentation

| ID | Prio | Eff. | Description | Critère d'acceptation | Statut |
|---|---|---|---|---|---|
| DOC-001 | P1 | S | Lier `specs/` depuis README, AGENTS et docs | Liens valides | Fait |
| DOC-002 | P1 | S | Corriger la promesse de reprise après `force-stop` | Tutoriel 02 et dépannage alignés sur BUG-009 | Fait |
| DOC-003 | P2 | S | Schéma d'état : `uptime`, `screen`, `brightness` | Référence et specs identiques | Fait |
| DOC-004 | P2 | S | Limites de `GET /api/command` | Tableau des paramètres scalaires | Fait |
| DOC-005 | P2 | S | Procédure de sortie de kiosque / reset | Étapes testées | Fait (recette FEAT-006, `how-to/sortir-du-mode-kiosque.md`) |
| DOC-006 | P1 | S | Comportement fail-closed du token | Référence HTTP et dépannage à jour | Fait |
| DOC-007 | P2 | S | `THIRD-PARTY.md` | Licences reproduites | À faire |
| DOC-008 | P2 | S | `CHANGELOG.md` | v0.1.0 et suivantes | Fait (historique reconstitué, suite par release-please) |
| DOC-009 | P3 | S | Fiabiliser la récupération d'IP dans le tutoriel 01 | Commande testée sur API 27 | À faire |

## Réalisé en v0.1.0 (traçabilité)

| Domaine | Livré |
|---|---|
| Affichage | WebView plein écran, immersif, pages locales, hors ligne |
| Configuration | Réglages PIN, persistance, token généré, playlist |
| HTTP | `/health`, `/api/state`, `/api/ping`, `/api/show`, `/api/command`, `/api/screenshot`, `/local` |
| MQTT | `cmd`, `state` retenu, LWT, `event`, reconnexion |
| Commandes | 20 commandes (affichage, navigation, écran, playlist, audio, admin) |
| Écran | keep-awake, luminosité, `screenOff`/`screenOn` |
| Kiosque | device owner, lock task, HOME, barre d'état, keyguard, boot, watchdog |
| Pages locales | statut, veille, hors ligne, alerte + bridge JS |
| Documentation | Diátaxis complet, `AGENTS.md`, `specs/` |

## Icebox (non engagé)

- Multi-écrans / multi-WebView.
- Mode portrait.
- HTTPS sur l'API locale.
- Synchronisation cloud ou compte utilisateur.
- Application compagnon mobile.
- Support e-ink ou autres tablettes.
