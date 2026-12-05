# Documentation TabKiosk

Cette documentation suit la méthode **Diátaxis** : chaque page répond à un besoin différent,
et une page ne mélange pas plusieurs besoins.

> La **spécification normative** et le **backlog** ne sont pas ici : voir
> [`specs/`](../specs/README.md). Cette documentation décrit l'usage et les choix ; les specs
> disent ce qui doit être vrai et ce qui reste à faire.

| Section | Question à laquelle elle répond | Public | Contenu |
|---|---|---|---|
| [Tutoriels](tutoriels/) | « Je débute, montre-moi pas à pas » | Apprentissage | Parcours guidés, du premier build au mode kiosque |
| [How-to](how-to/) | « Comment faire X ? » | Résolution de problème | Recettes courtes et directes |
| [Référence](reference/) | « Quel est le paramètre exact de X ? » | Consultation | API, commandes, configuration, valeurs |
| [Explication](explication/) | « Pourquoi c'est fait comme ça ? » | Compréhension | Architecture, compromis, sécurité, limites |

## Parcours conseillé

1. **Découvrir** → [Premier lancement](tutoriels/01-premier-lancement.md)
2. **Verrouiller la tablette** → [Mode kiosque et device owner](tutoriels/02-mode-kiosque-device-owner.md)
3. **Brancher la domotique** → [Piloter en MQTT](how-to/piloter-en-mqtt.md) ou [en HTTP](how-to/piloter-en-http.md)
4. **Comprendre l'intérieur** → [Architecture](explication/architecture.md)

## Carte complète

### Tutoriels — apprendre en faisant

- [01 — Premier lancement](tutoriels/01-premier-lancement.md) : build, installation, première URL.
- [02 — Mode kiosque et device owner](tutoriels/02-mode-kiosque-device-owner.md) : verrouillage complet.

### How-to — résoudre un problème

- [Piloter en HTTP](how-to/piloter-en-http.md)
- [Administrer depuis un navigateur](how-to/administrer-depuis-un-navigateur.md)
- [Piloter en MQTT (Mosquitto)](how-to/piloter-en-mqtt.md)
- [Intégrer Home Assistant](how-to/integrer-home-assistant.md)
- [Configurer les raccourcis de la barre de gauche](how-to/configurer-les-raccourcis.md)
- [Utiliser des profils de navigation](how-to/utiliser-des-profils.md)
- [Utiliser les pages locales](how-to/utiliser-les-pages-locales.md)
- [Utiliser la voix](how-to/utiliser-la-voix.md)
- [Utiliser les minuteurs](how-to/utiliser-les-minuteurs.md)
- [Mettre à jour l'application](how-to/mettre-a-jour-lapplication.md)
- [Mettre à jour depuis Home Assistant](how-to/mettre-a-jour-depuis-home-assistant.md)
- [Publier une version (GitHub Actions)](how-to/publier-une-version.md)
- [Mettre à jour le WebView système](how-to/mettre-a-jour-webview.md)
- [Sortir du mode kiosque](how-to/sortir-du-mode-kiosque.md)
- [Dépanner](how-to/depanner.md)

### Référence — consulter un détail

- [Commandes](reference/commandes.md) : toutes les commandes, paramètres et réponses.
- [API HTTP](reference/api-http.md) : routes, authentification, codes de retour.
- [MQTT](reference/mqtt.md) : topics, payloads, LWT, QoS.
- [Configuration](reference/configuration.md) : chaque réglage, sa clé et sa valeur par défaut.
- [Scripts](reference/scripts.md) : build, install, setup-device, kioskctl.

### Explication — comprendre

- [Architecture](explication/architecture.md) : composants, flux, threading.
- [Choix techniques](explication/choix-techniques.md) : pourquoi Kotlin sans AndroidX, Paho, NanoHTTPD…
- [Sécurité](explication/securite.md) : modèle de menace, token, bridge JS, device owner.
- [Limites connues](explication/limites.md) : WebView figée, screenshot, réveil, voix.

## Règles de maintenance

- Une information « comment faire » ne doit pas vivre uniquement dans un tutoriel :
  la référence est la source de vérité, les autres pages y renvoient.
- Toute nouvelle commande doit être ajoutée dans **trois** endroits :
  `reference/commandes.md`, `reference/api-http.md` (si exposée) et `reference/mqtt.md` (si exposée).
- Tout nouveau réglage doit être ajouté dans `reference/configuration.md` avec sa clé
  `SharedPreferences`.
- Une évolution de contrat (route, commande, topic, clé) met aussi à jour
  [`specs/04-contrats-techniques.md`](../specs/04-contrats-techniques.md).
- Les chemins de fichiers et noms de classes cités doivent correspondre au code réel.
- Langue : français pour la prose, anglais pour les identifiants de code, topics et clés.
