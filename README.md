# OmniPad (Android)

Développée par **Adam SOUIKI**.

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

### Raccourcis et confort

- **Tuile OmniPad** dans les réglages rapides (volet du haut) : démarre / arrête avec les derniers réglages.
- **Démarrage automatique** (option) quand une manette Bluetooth se connecte ; si Android le refuse,
  une notification « Manette détectée » permet de démarrer en un appui.
- **Batterie** de chaque manette dans la carte Joueurs et la notification ; alerte sous 15 %.
- **Écran « Tester »** : boutons, sticks et gâchettes de chaque manette virtuelle en direct, et test de vibration.

### Gyroscope dans les émulateurs (DSU)

Option « Serveur DSU » (carte Gyroscope) : protocole Cemuhook sur `127.0.0.1:26760`, joueurs 1-4 = emplacements 1-4,
pour les émulateurs qui lisent le mouvement de cette façon.

### Remappage

Profils nommés (carte « Remappage ») : chaque bouton peut envoyer un autre bouton ou rien, les sticks peuvent être
échangés ou inversés. Le profil actif s'applique à chaud à toutes les manettes.

### Jouer à plusieurs

Jusqu'à 4 joueurs, chacun avec sa propre manette virtuelle :

- une manette complète (Xbox, PS, Stadia…) = un joueur ; une Joy-Con gauche + une droite = un joueur ;
- **deux joueurs avec une seule paire** : maintenir **SL+SR** 1,5 s sur une Joy-Con → chacune devient une petite
  manette horizontale ; maintenir **L+R** 1 s sur les deux → elles redeviennent une paire ;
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
| Vibrations (Joy-Con 2, Joy-Con 1, manettes réelles, téléphone) | ⏳ codées, à essayer sur matériel |
| Gyroscope (capteurs Android, profils PS5 / Switch Pro) | ⏳ codé ; orientation des axes Joy-Con à régler sur matériel |
| Plusieurs joueurs, gestes, voyants | ⏳ codés et testés en unitaire, à essayer sur matériel |
| Tuile, démarrage auto, batterie, écran de test | ⏳ codés, à essayer sur matériel |
| Remappage | ⏳ codé et testé en unitaire, à essayer sur matériel |
| Serveur DSU | ⏳ codé et testé en unitaire, à essayer avec un émulateur |
| Mises à jour depuis l'app, signature | ✅ signature vérifiée ; ⏳ mise à jour à essayer avec un jeton |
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

## Mises à jour et signature

- **Mises à jour depuis l'app** : carte « Mises à jour ». Le dépôt étant privé, collez un jeton GitHub *fine-grained*
  (dépôt `omnipad` seul, « Contents : read-only ») ; il est chiffré par le Keystore Android. Guide pas à pas dans le
  manuel de l'app. Sans jeton : bouton « Voir les releases ».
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
