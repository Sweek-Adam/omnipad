# OmniPad (Android)

Fusionne deux Joy-Con (Switch 1 ou Switch 2, mélange possible) en **une seule manette virtuelle**
qu'Android et les jeux voient comme une manette **Xbox**, **PS5 (DualSense)** ou **Switch Pro**.

## Prérequis

- Android 13+
- [Shizuku](https://shizuku.rikka.app/) démarré (débogage sans fil, ou root). À relancer après chaque redémarrage si le téléphone n'est pas rooté.

Testé sur Galaxy S25 Ultra (Android 17, kernel 6.6 GKI) avec des **Joy-Con 2**, profils Xbox, PS5 et Switch Pro.
Le chemin **Joy-Con Switch 1** n'a pas encore été testé sur du vrai matériel.

## Utilisation

1. Ouvrir l'app → autoriser Shizuku.
2. Choisir le type de manette émulée (Xbox / PS5 / Switch Pro).
3. **Joy-Con Switch 1** : les appairer d'abord dans Paramètres › Bluetooth.
   **Joy-Con Switch 2** : rien à appairer ; après « Démarrer », maintenir le bouton SYNC de chaque Joy-Con.
4. « Démarrer ». Une notification reste affichée tant que le pont est actif.

## Fonctionnement

| Partie | Où | Rôle |
|---|---|---|
| `shell/BridgeService.kt` | Service utilisateur Shizuku (uid shell) | Crée la manette via `/dev/uinput`, lit et capture (`EVIOCGRAB`) les Joy-Con Switch 1 dans `/dev/input` |
| `shell/VirtualPad.kt`, `shell/Profiles.kt` | idem | Fusion gauche/droite et codes evdev conformes aux `.kl` AOSP (`045e:0b12`, `054c:0ce6`, `057e:2009`) |
| `cpp/bridge.c` | JNI | ioctl uinput / evdev |
| `ble/Switch2JoyCons.kt` | Process de l'app | Client BLE GATT des Joy-Con 2 (protocole Nintendo propriétaire) |
| `BridgeForegroundService.kt` | Process de l'app | Service au premier plan qui relie tout |

uinput est utilisé (et non uhid) : aucun driver HID du noyau (hid-nintendo, hid-playstation) ne se lie
au périphérique, ce qui permet de reprendre les vrais identifiants vendeur/produit.

## Limites connues

- Pas de vibration ni de gyroscope pour l'instant.
- Joy-Con 2 : il faut maintenir SYNC à chaque connexion (Android ne peut pas se reconnecter en tant qu'hôte mémorisé).
- ZL/ZR sont numériques (0 ou 100 %) : les Joy-Con n'ont pas de gâchettes analogiques.
- Profil Switch Pro : Home envoie la touche HOME d'Android (comme une vraie manette Pro).
- Joy-Con Switch 1 : nécessite le driver noyau `hid-nintendo` (présent sur le S25).

## Build

```sh
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
