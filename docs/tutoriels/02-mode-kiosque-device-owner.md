# Tutoriel 02 — Mode kiosque et device owner

**Objectif :** transformer la tablette en borne verrouillée : plus de HOME, plus de barre d'état,
relance automatique après redémarrage ou plantage.
**Durée :** 30 minutes + réinitialisation.
**Prérequis :** [Tutoriel 01](01-premier-lancement.md) terminé.

> ⚠️ **Le device owner est irréversible sans réinitialisation d'usine.**
> À faire uniquement sur une tablette dédiée, sans donnée à conserver.

---

## Pourquoi le device owner ?

Sur Android 8.1, une application ne peut pas bloquer HOME, la barre d'état ou la barre de navigation.
Ces pouvoirs sont réservés au **propriétaire de l'appareil** (device owner), un rôle attribué par
`adb` sur un appareil fraîchement réinitialisé.

Sans device owner, l'application reste un navigateur plein écran : l'utilisateur peut sortir avec HOME.
Avec device owner, le mode **lock task** est total.

## 1. Réinitialiser la tablette

1. Sauvegarder ce qui doit l'être (le reset efface tout).
2. **Paramètres → Gestion générale → Réinitialiser → Réinitialiser les données d'usine**.
3. Au redémarrage, **ne pas ajouter de compte Google** ni de compte Samsung.
   Un compte présent fait échouer `dpm set-device-owner`.
4. Terminer l'assistant sans connexion de compte (le Wi-Fi peut être configuré).

## 2. Réactiver le débogage USB

Comme au tutoriel 01 : 7 taps sur **Numéro de version**, puis **Débogage USB**.

```bash
mise exec -- adb devices
```

## 3. Installer puis attribuer le device owner

Le script fait les trois étapes : vérification des comptes, installation, `dpm set-device-owner`,
puis réglages d'écran.

```bash
mise run build
scripts/setup-device.sh
```

Sortie attendue :

```
Success: Device owner set to package ComponentInfo{com.tanguy.tabkiosk/...KioskDeviceAdmin}
Active admin set to component ...
```

Vérifier :

```bash
mise exec -- adb shell dpm list-owners
```

## 4. Activer le verrouillage dans l'application

1. Ouvrir **TabKiosk**.
2. 5 taps en haut à gauche → PIN `1234` (modifiable ensuite dans l'écran de réglages, champ **PIN des réglages**).
3. Activer **Verrouillage kiosque (device owner requis)**.
4. **Enregistrer et appliquer**.

L'application entre immédiatement en lock task : HOME et RECENT sont neutralisés.

## 5. Vérifier la robustesse

```bash
mise exec -- adb reboot
```

Après le redémarrage, la tablette doit :

- relancer TabKiosk automatiquement (si **Lancer au démarrage** est activé) ;
- rester sur l'application, sans barre d'état ni keyguard ;
- rester allumée si elle est branchée.

Tester la reprise du service (sans `force-stop`, qui place le paquet en état « stopped » et annule
ses alarmes) :

```bash
mise exec -- adb shell am stop-service com.tanguy.tabkiosk/.service.KioskService
```

Le watchdog (alarme inexacte de 5 minutes) relance le service et, si **Lancer au démarrage** est
actif, l'activité kiosque si elle a été détruite. Après un `am force-stop`, Android bloque les
diffusions et les alarmes : le watchdog ne peut pas relever l'application, il faut la relancer à
la main ou redémarrer la tablette.

## 6. Ce que le mode kiosque modifie

| Réglage | Effet |
|---|---|
| `setLockTaskPackages` | Seule l'app peut tourner en lock task |
| `setStatusBarDisabled` | Barre d'état masquée |
| `setKeyguardDisabled` | Pas de verrouillage après veille |
| `addPersistentPreferredActivity` | HOME pointe vers TabKiosk |
| `setGlobalSetting(STAY_ON_WHILE_PLUGGED_IN)` | Écran maintenu allumé sur secteur |
| `startLockTask()` | Verrouillage effectif à l'ouverture |
| `setUninstallBlocked` | Désinstallation bloquée si **Bloquer la désinstallation** est coché (v0.3.0) |

## 7. Sortir temporairement du kiosque

Pour une intervention sur la tablette sans désactiver le verrouillage : 5 taps → PIN → bouton
**Quitter le kiosque**. Le lock task est levé et la barre d'état réapparaît jusqu'au prochain
redémarrage de l'app. Détails et variante à distance :
[Sortir du mode kiosque](../how-to/sortir-du-mode-kiosque.md).

## 8. Revenir en arrière

Le device owner ne peut pas être retiré par `adb` : Android exige que l'application appelle
`clearDeviceOwnerApp()` elle-même, ou une réinitialisation d'usine.

Dans la pratique :

```bash
mise exec -- adb shell am force-stop com.tanguy.tabkiosk
mise exec -- adb uninstall com.tanguy.tabkiosk   # échoue si device owner actif
```

Le chemin fiable est **Réinitialisation d'usine**. Prévoir cette étape avant de verrouiller
définitivement une tablette.

## Suite

- Piloter depuis Mosquitto : [Piloter en MQTT](../how-to/piloter-en-mqtt.md).
- Comprendre les policies : [Sécurité](../explication/securite.md).
