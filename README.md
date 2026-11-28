# OmniPad (Android)

Une manette pour tous vos jeux. OmniPad prend vos manettes et les expose à Android et aux jeux comme
**une seule manette virtuelle** de type **Xbox**, **PS5 (DualSense)** ou **Switch Pro** :

- 2 Joy-Con **Switch 1** et/ou **Switch 2** (mélange possible) fusionnées en une manette complète ;
- une vraie manette **Xbox / PS / autre** ré-exposée sous une autre identité (ex. Xbox → PS5) ;
- profil PS5 : **pavé tactile** DualSense émulé.

## Prérequis

- Android 13+
- [Shizuku](https://shizuku.rikka.app/) : l'app contient un **guide pas à pas** (bouton « Manuel »)
  avec un bouton pour chaque étape (installer, mode développeur, Wi-Fi, débogage sans fil,
  appairage, démarrage, autorisation). Les étapes se cochent automatiquement.
  Shizuku est à relancer après chaque redémarrage si le téléphone n'est pas rooté.

## Utilisation

1. Ouvrir l'app → suivre le guide Shizuku si besoin.
2. Choisir le type de manette émulée (Xbox / PS5 / Switch Pro).
3. Choisir les manettes sources :
   - **Joy-Con Switch 1** : les appairer d'abord dans Paramètres › Bluetooth ;
   - **Joy-Con Switch 2** : rien à appairer ; après « Démarrer », maintenir SYNC sur chaque Joy-Con ;
   - **Manettes Xbox / PS / autres** : les appairer normalement (Bluetooth ou USB).
4. « Démarrer ». Une notification reste affichée tant qu'OmniPad est actif.

### Pavé tactile (profil PS5)

- **Capture** : clic du pavé.
- **Maintenir C** (Joy-Con 2 droite) **ou SR** : un doigt est posé ; le stick droit le déplace, ainsi
  que le capteur optique des Joy-Con 2 glissées sur une table.

## État des tests (Galaxy S25 Ultra, Android 17, kernel 6.6 GKI)

| Fonction | État |
|---|---|
| Joy-Con 2 → Xbox / PS5 / Switch Pro (boutons, sticks, croix, gâchettes) | ✅ testé |
| Pavé tactile DualSense (doigt via C + stick) | ✅ testé |
| Clic du pavé (Capture), capteur optique Joy-Con 2 | ⏳ à confirmer |
| Joy-Con Switch 1 | ⏳ non testé (pas de matériel) |
| Manette Xbox / PS ré-exposée | ⏳ non testé (pas de matériel) |
| Guide Shizuku (détection automatique des étapes) | ✅ testé |

## Fonctionnement

| Partie | Où | Rôle |
|---|---|---|
| `shell/BridgeService.kt` | Service utilisateur Shizuku (uid shell) | Crée la manette via `/dev/uinput` |
| `shell/EvdevReader.kt` | idem | Lit et capture (`EVIOCGRAB`) Joy-Con Switch 1 et manettes réelles dans `/dev/input` |
| `shell/KeyLayout.kt` | idem | Décode une manette réelle avec le même fichier `.kl` qu'Android |
| `shell/VirtualPad.kt`, `shell/Profiles.kt` | idem | Fusion des sources, pavé tactile, codes evdev conformes aux `.kl` AOSP (`045e:0b12`, `054c:0ce6`, `057e:2009`) |
| `cpp/bridge.c` | JNI | ioctl uinput / evdev |
| `ble/Switch2JoyCons.kt` | Process de l'app | Client BLE GATT des Joy-Con 2 (protocole Nintendo propriétaire) |
| `ui/Guide.kt` | Process de l'app | Manuel et guide d'installation de Shizuku |

uinput est utilisé (et non uhid) : aucun driver HID du noyau (hid-nintendo, hid-playstation) ne se lie
au périphérique, ce qui permet de reprendre les vrais identifiants vendeur/produit.

## Limites connues

- Pas de vibration ni de gyroscope pour l'instant ; le pavé tactile et le gyroscope d'une vraie DualSense ne sont pas transmis.
- Joy-Con 2 : il faut maintenir SYNC à chaque connexion (Android ne peut pas se reconnecter en tant qu'hôte mémorisé).
- ZL/ZR des Joy-Con sont numériques (0 ou 100 %).
- Profil Switch Pro : Home envoie la touche HOME d'Android (comme une vraie manette Pro).
- Joy-Con Switch 1 : nécessite le driver noyau `hid-nintendo` (présent sur le S25).

## Build

```sh
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
