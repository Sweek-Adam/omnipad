# OmniPad (Android)

Développée par **Adam SOUIKI**. · [English version below](#english)

Une manette pour tous vos jeux. OmniPad prend vos manettes et les expose à Android et aux jeux comme
**une seule manette virtuelle** de type **Xbox**, **PS5 (DualSense)** ou **Switch Pro** :

- 2 Joy-Con **Switch 1** et/ou **Switch 2** (mélange possible) fusionnées en une manette complète ;
- une vraie manette **Xbox / PS / autre** ré-exposée sous une autre identité (ex. Xbox → PS5) ;
- profil PS5 : **pavé tactile** DualSense émulé.

## Prérequis

- Android 13+
- [Shizuku](https://shizuku.rikka.app/) : l'app contient un **guide pas à pas** (bouton « Manuel », dans « Configurations »)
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

### Raccourcis et confort

- **Tuile OmniPad** dans les réglages rapides (volet du haut) : démarre / arrête avec les derniers réglages.
- **Démarrage automatique** (option) quand une manette Bluetooth se connecte ; si Android le refuse,
  une notification « Manette détectée » permet de démarrer en un appui.
- **Batterie** de chaque manette dans la carte Joueurs et la notification ; alerte sous 15 %.
- **Menu « Configurations »** (bouton en haut de l'écran principal) : curseur, vibrations, gyroscope, remappage,
  mises à jour, calibrations, et les boutons « Tester » et « Manuel ». L'écran principal garde Shizuku, le type
  émulé, les manettes sources et les joueurs.
- **Écran « Tester »** : boutons, sticks et gâchettes de chaque manette virtuelle en direct, et test de vibration.
- **Calibrations** (carte du menu Configurations, OmniPad démarré) : on choisit la manette en cliquant son stick.
  Gyroscope : 3 poses immobiles de 7 s (avec un dessin de chaque position) + un tour vers la gauche, l'orientation est enregistrée par type de manette.
  Sticks : relâchés puis grands cercles, centre et amplitude corrigés. Appliqué à chaud ; boutons « Réinitialiser ».

### Gyroscope dans les émulateurs (DSU)

Option « Serveur DSU » (carte Gyroscope) : protocole Cemuhook sur `127.0.0.1:26760`, joueurs 1-4 = emplacements 1-4,
pour les émulateurs qui lisent le mouvement de cette façon.

### Remappage

Profils nommés (carte « Remappage ») : chaque bouton peut envoyer un autre bouton ou rien, les sticks peuvent être
échangés ou inversés. Le profil actif s'applique à chaud à toutes les manettes.

### Jouer à plusieurs

Autant de joueurs que de manettes, chacun avec sa propre manette virtuelle :

- une manette complète (Xbox, PS, Stadia…) = un joueur ; une Joy-Con gauche + une droite = un joueur ;
- **deux joueurs avec une seule paire** : maintenir **SL+SR** 0,8 s sur une Joy-Con → chacune devient une petite
  manette horizontale ; maintenir **L+R** 0,5 s sur les deux → elles redeviennent une paire ;
- la carte **Joueurs** de l'app permet aussi de séparer, associer, passer à l'horizontale et changer l'ordre ;
- option **Tout sur le joueur 1** pour tout fusionner comme avant.

### Souris / curseur

Le curseur se pilote au stick comme une souris (vitesse et sensibilité réglables en direct) :

- **Joy-Con** : maintenir **C ou SL** → stick gauche = curseur, stick droit = défilement ; **SR** → l'inverse ;
  les Joy-Con 2 glissées sur une table déplacent aussi le curseur (capteur optique) ;
- **Xbox / PS / Stadia** : maintenir **Select / View** → stick gauche = curseur, stick droit = défilement
  (un appui bref sur Select reste envoyé au jeu) ; Stadia : Assistant = C ;
- pendant ce temps : **L, R, Capture/Partager, clic de stick = clic gauche ; ZL / ZR = clic droit**.

Mode **Pavé tactile PS5** (option) : pilote le pavé tactile DualSense émulé au lieu d'une souris, pour les
jeux qui le lisent.

## État des tests (Galaxy S25 Ultra, Android 17, kernel 6.6 GKI)

| Fonction | État |
|---|---|
| Joy-Con 2 → Xbox / PS5 / Switch Pro (boutons, sticks, croix, gâchettes) | ✅ testé |
| Pavé tactile DualSense (doigt via C + stick) | ✅ testé |
| Mode souris, clics, défilement, réglages | ⏳ à confirmer |
| Capteur optique Joy-Con 2 | ⏳ à confirmer |
| Vibrations Joy-Con 2 | ✅ testé |
| Vibrations (Joy-Con 1, manettes réelles, téléphone) | ⏳ codées, à essayer sur matériel |
| Gyroscope (capteurs Android, profils PS5 / Switch Pro) | ⏳ codé ; orientation des axes Joy-Con à régler sur matériel |
| Plusieurs joueurs, gestes, voyants | ⏳ codés et testés en unitaire, à essayer sur matériel |
| Tuile, démarrage auto, batterie, écran de test | ⏳ codés, à essayer sur matériel |
| Remappage | ⏳ codé et testé en unitaire, à essayer sur matériel |
| Serveur DSU | ⏳ codé et testé en unitaire, à essayer avec un émulateur |
| Mises à jour depuis l'app, signature | ✅ signature vérifiée ; ⏳ mise à jour à essayer depuis les releases publiques |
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
| `shell/PlayerHub.kt`, `shell/PlayerManager.kt` | Service shell | Joueurs 1-4, une manette virtuelle par joueur, gestes, mode horizontal |
| `shell/Rumble*.kt`, `shell/Motion*.kt`, `shell/Dsu*.kt` | Service shell | Vibrations, gyroscope (capteurs Android), serveur DSU |
| `shell/Remap.kt`, `shell/ShellText.kt` | Service shell | Remappage, textes du service (fr / en) |
| `ui/Guide.kt` | Process de l'app | Manuel et guide d'installation de Shizuku |
| `update/` | Process de l'app | Vérification, téléchargement et installation des mises à jour |

uinput est utilisé (et non uhid) : aucun driver HID du noyau (hid-nintendo, hid-playstation) ne se lie
au périphérique, ce qui permet de reprendre les vrais identifiants vendeur/produit.

## Limites connues

- Le pavé tactile d'une vraie DualSense source n'est pas transmis ; la vibration des Joy-Con 2 est une vibration simple (pas de HD Rumble fidèle).
- Joy-Con 2 : il faut maintenir SYNC à chaque connexion (Android ne peut pas se reconnecter en tant qu'hôte mémorisé).
- ZL/ZR des Joy-Con sont numériques (0 ou 100 %).
- Profil Switch Pro : Home envoie la touche HOME d'Android (comme une vraie manette Pro).
- Joy-Con Switch 1 : nécessite le driver noyau `hid-nintendo` (présent sur le S25).

## Mises à jour et signature

- **Mises à jour depuis l'app** : carte « Mises à jour ». OmniPad vérifie automatiquement les releases publiques du
  dépôt GitHub (au lancement, au plus une fois par jour) ; « Rechercher des mises à jour » vérifie tout de suite et
  « Télécharger et installer » installe la nouvelle version. Aucun compte ni jeton GitHub n'est nécessaire.
- **Clé de signature** : les builds release sont signés avec une clé personnelle stockée **hors du dépôt**
  (`~/.android/omnipad-release.jks`, mots de passe dans `~/.gradle/gradle.properties`, variables `OMNIPAD_*`).
  **Sauvegardez ces deux fichiers** : sans eux, impossible de publier une mise à jour installable par-dessus.
- **Passage de la v0.9.0 à la v1.0** : la v0.9.0 était signée avec la clé de développement. Désinstallez-la une fois,
  installez la v1.0, puis réautorisez OmniPad dans Shizuku. Les mises à jour suivantes s'installent par-dessus.

## Build

```sh
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

---

<a id="english"></a>

# OmniPad (Android) - English

Developed by **Adam SOUIKI**. The app follows the phone's language (English by default, French on French phones).

One controller for all your games. OmniPad takes your controllers and exposes them to Android and games as
**one virtual controller** of type **Xbox**, **PS5 (DualSense)** or **Switch Pro**:

- 2 **Switch 1** and/or **Switch 2** Joy-Cons (can be mixed) merged into one full controller;
- a real **Xbox / PS / other** controller re-exposed under another identity (e.g. Xbox → PS5);
- vibration, gyroscope, mouse / touchpad, any number of players, button remapping.

## Requirements

- Android 13+
- [Shizuku](https://shizuku.rikka.app/): the app includes a **step-by-step guide** ("Manual" button, in "Configurations") with a button
  for each step (install, developer options, Wi-Fi, wireless debugging, pairing, start, permission); steps are
  ticked automatically. Shizuku must be started again after each reboot unless the phone is rooted.

## Usage

1. Open the app and follow the Shizuku guide if needed.
2. Pick the emulated controller type (Xbox / PS5 / Switch Pro).
3. Pick the source controllers:
   - **Switch 1 Joy-Cons**: pair them first in Settings › Bluetooth;
   - **Switch 2 Joy-Cons**: nothing to pair; after "Start", hold SYNC on each Joy-Con;
   - **Xbox / PS / other controllers**: pair them normally (Bluetooth or USB).
4. Tap "Start". A notification stays while OmniPad runs.

## Features

- **Vibration** forwarded from games to the real controllers (intensity setting, optional phone fallback).
- **Gyroscope**: motion sensors on the virtual PS5 / Switch Pro controller (read by games and emulators through
  Android), plus an optional **DSU (Cemuhook) server** on `127.0.0.1:26760` for emulators that use it.
- **Mouse / cursor**: hold C or SL (Joy-Con) or Select / View (other controllers) to move a smooth cursor with a stick,
  scroll with the other one; L / R / Capture / stick click = left click, ZL / ZR = right click. Optional DualSense
  touchpad mode.
- **Several players** (up to 4): one full controller or one Joy-Con pair per player. With a single pair, hold
  **SL+SR** 0.8 s on a Joy-Con to split it into two sideways controllers, hold **L+R** 0.5 s on both to pair them again.
  "Players" card for split / pair / sideways / order, and an "Everything on player 1" option.
- **Remapping** profiles: any button can send another button or nothing; sticks can be swapped or inverted; applied live.
- **Shortcuts**: Quick Settings tile, optional auto-start when a Bluetooth controller connects, battery levels with a
  low-battery alert, live "Test" screen.
- **Configurations menu** (button at the top of the main screen): cursor, vibration, gyroscope, remapping, updates,
  calibrations, plus the "Test" and "Manual" buttons; the main screen keeps Shizuku, controller type, sources and players.
- **Calibrations** (while OmniPad runs): pick the controller by clicking its stick. Gyroscope: three still poses of
  7 s (with a drawing of each position) and one left turn give the sensor orientation, saved per controller type. Sticks: rest then big circles fix
  the centre and range. Applied live; reset buttons restore the defaults.
- **In-app updates**: "Updates" card. OmniPad checks the public GitHub releases automatically (at launch, at most
  once a day); "Check for updates" checks right away and "Download and install" installs the new version. No GitHub
  account or token is needed.

## Test status (Galaxy S25 Ultra, Android 17)

Tested on hardware: Joy-Con 2 → Xbox / PS5 / Switch Pro, Joy-Con 2 vibration, DualSense touchpad, Shizuku guide, release signature.
Coded and unit-tested, to be tried on hardware: vibration of other controllers, gyroscope, mouse mode, multiplayer, remapping, DSU,
tile / auto-start / battery / test screen, in-app updates. Not tested (no hardware): Switch 1 Joy-Cons, real Xbox / PS
controllers.

## How it works

| Part | Where | Role |
|---|---|---|
| `shell/BridgeService.kt` | Shizuku user service (shell uid) | Creates the virtual controllers through `/dev/uinput` |
| `shell/EvdevReader.kt`, `shell/KeyLayout.kt` | same | Reads and grabs (`EVIOCGRAB`) Switch 1 Joy-Cons and real controllers in `/dev/input`, decoded with Android's own `.kl` files |
| `shell/PlayerHub.kt`, `shell/PlayerManager.kt`, `shell/VirtualPad.kt` | same | Players 1-4, one virtual controller each, gestures, sideways mode, merging, mouse / touchpad |
| `shell/Rumble*.kt`, `shell/Motion*.kt`, `shell/Dsu*.kt`, `shell/Remap.kt` | same | Vibration, gyroscope (Android sensors), DSU server, remapping |
| `cpp/bridge.c` | JNI | uinput / evdev ioctls |
| `ble/Switch2JoyCons.kt` | App process | BLE GATT client for Switch 2 Joy-Cons (proprietary Nintendo protocol) |
| `update/`, `ui/` | App process | In-app updates, screens, manual |

uinput (not uhid) is used so that no kernel HID driver (hid-nintendo, hid-playstation) binds to the virtual device,
which lets OmniPad reuse the real vendor / product ids.

## Known limitations

- The touchpad of a real source DualSense is not forwarded; Joy-Con 2 vibration is simple rumble (not faithful HD Rumble).
- Switch 2 Joy-Cons: hold SYNC at every connection (Android cannot reconnect as their remembered host).
- Joy-Con ZL / ZR are digital (0 or 100 %).
- Switch Pro profile: Home sends Android's HOME key (like a real Pro Controller).
- Switch 1 Joy-Cons need the kernel `hid-nintendo` driver (present on the S25).

## Signing

Release builds are signed with a personal key stored **outside the repository** (`~/.android/omnipad-release.jks`,
passwords in `~/.gradle/gradle.properties`, `OMNIPAD_*` properties). **Back up both files.** Moving from v0.9.0
(debug key) to v1.0: uninstall once, install v1.0, then allow OmniPad again in Shizuku.

## Build

```sh
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
