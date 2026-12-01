# OmniPad : configurer les émulateurs Android en multijoueur local par fichier

Recherche du 2026-12-01. Méthode : lecture du code source (raw GitHub, révisions citées) dès qu'il est public, puis presse et forums pour l'état des projets. Tout ce qui n'a pas été vérifié dans une source porte la mention **non confirmé**.

Rappel : le shell Shizuku (uid 2000) peut écrire dans `/sdcard/Android/data/<pkg>/`, mais **pas** dans `/data/data/<pkg>/`, où vivent les SharedPreferences privées. Un réglage stocké en SharedPreferences ne peut donc pas être écrit par OmniPad.

---

## 0. Le point clé : les manettes identiques, vues par Android

Tous les émulateurs ci-dessous identifient une manette avec une des clés suivantes, toutes fournies par Android :

| Clé | Valeur pour deux pads virtuels OmniPad identiques |
|---|---|
| Nom (`InputDevice.getName()`) | identique |
| vid:pid | identique |
| `InputDevice.getDescriptor()` | **différent** : SHA-1 de `:vid:pid:` + `uniqueId` (si présent) + `nonce:N`. Si deux appareils donnent le même hash, Android incrémente un *nonce* jusqu'à ce qu'il soit unique. Le 1er pad créé a nonce 0, le 2e nonce 1, etc. Source : [AOSP EventHub.cpp, `generateDescriptor` / `assignDescriptorLocked`](https://android.googlesource.com/platform/frameworks/native/+/refs/heads/main/services/inputflinger/reader/EventHub.cpp) |
| `InputDevice.getControllerNumber()` | 1, 2, 3… : le plus petit numéro libre, attribué par EventHub à l'ouverture de chaque manette (`getNextControllerNumberLocked`, même fichier AOSP) |
| `InputDevice.getId()` | croissant à chaque nouvel appareil. Que `InputDevice.getDeviceIds()` les renvoie triés est vrai en pratique mais **non garanti par la doc (non confirmé)** |

**Constat dans le code d'OmniPad** : les pads sont créés en **uinput** (`app/src/main/cpp/bridge.c`, `UI_DEV_SETUP` + `UI_SET_PHYS`), sans `uniq`. uinput ne propose pas d'ioctl pour le `uniq` ; uhid le propose, via le champ `uniq` de `UHID_CREATE2`. Le descriptor d'un pad OmniPad ne dépend donc que de `vid:pid` et du nonce. Le nonce retenu est le **plus petit libre**. Si le pad de J1 est recréé alors que J2 existe encore, il retrouve le nonce 0 : rien ne s'inverse. Les descriptors ne s'échangent que si c'est le pad d'un **autre** joueur qui prend la place libérée. En revanche, toute recréation change l'`id` et donc l'ordre de `getDeviceIds()`, ce qui casse les ports d'Eden. Recréer **tous** les pads dans l'ordre J1→Jk reste la règle sûre.

**Les vraies manettes comptent aussi.** OmniPad lit les vraies manettes (Joy-Con, pads) en `EVIOCGRAB` (`EvdevReader.kt`). Une manette « grabbée » n'envoie plus d'événements à Android, mais **reste un InputDevice**. Elle occupe donc un `controllerNumber`, une place dans `getDeviceIds()` et la liste de pads de Lemuroid et d'Eden. Exemple : deux Joy-Con connectés avant les pads virtuels prennent les numéros 1 et 2, et le pad virtuel de J1 reçoit le 3. Les valeurs à écrire (controllerNumber, port, descriptor) doivent donc être **lues en direct au moment d'écrire** (`dumpsys input`), et non supposées valoir N-1. Les émulateurs qui attribuent au premier événement (RetroArch, ARMSX2, MAME4droid) ne sont pas gênés, puisque les manettes grabbées restent muettes.

Ce qu'OmniPad maîtrise, et qui suffit à épingler les joueurs :

1. L'**ordre de création** des pads. Il fixe à la fois le `controllerNumber`, l'ordre de `getDeviceIds()` et le nonce du descriptor (sous réserve des vraies manettes déjà présentes).
2. Il peut **forcer l'arrêt** de l'émulateur (`am force-stop <pkg>`) avant d'écrire le fichier, puis le relancer.
3. Il peut faire **émettre un événement à chaque pad dans l'ordre des joueurs** juste après le lancement. C'est utile pour les émulateurs qui attribuent les ports « au premier appui » (RetroArch sur Android, ARMSX2, MAME4droid).
4. (Option à étudier) Passer à **uhid avec un `uniq` par joueur** (`omnipad-p1`…) pour obtenir des descriptors stables quel que soit l'ordre de recréation. Effet de bord : un `uniq` au format MAC serait interprété comme une adresse Bluetooth.

Aucun émulateur ne distingue deux jumeaux par le nom ou par vid:pid. L'épinglage repose toujours sur l'ordre de création ou sur le descriptor.

---

## 1. Tableau de synthèse

| Émulateur | Statut 2026 | Joueurs max | Fichier écrivable par le shell ? | Identification de la manette | Auto-mapping Xbox/DualSense | Verdict multijoueur par fichier |
|---|---|---|---|---|---|---|
| **RetroArch** | actif (v1.22.2, nov. 2025 ; nightlies en 2026) | 16 (selon le core) | **Oui** : `/sdcard/Android/data/com.retroarch[.aarch64/.ra32]/files/retroarch.cfg` | `input_playerN_joypad_index` (port Android = ordre du 1er événement) + réservation `input_playerN_reserved_device` (« vid:pid » ou nom) | Oui (profils autoconfig Android, reconnus par nom ou vid:pid) | **Oui** (épinglage par l'ordre du 1er événement ; la réservation ne départage pas les jumeaux) |
| **Dolphin** | actif | 4 GC + 4 Wii | **Oui** : `/sdcard/Android/data/org.dolphinemu.dolphinemu/files/Config/GCPadNew.ini`, `WiimoteNew.ini`, `Dolphin.ini` | `Device = Android/<controllerNumber>/<nom>` | **Non** : il faut écrire chaque liaison | **Oui** (le meilleur cas) |
| **Eden** (Switch) | actif | 8 | **Oui** : `/sdcard/Android/data/dev.eden.eden_emulator/files/config/config.ini` (sous-chemin **non confirmé**) | `engine:android,guid:<pid><vid>,port:<index>` ; l'index vient de l'ordre de `getDeviceIds()`, vraies manettes comprises | Auto-map dans l'appli (`GetButtonMappingForDevice`) | **Partiel** (format fragile ; port lié à l'ordre des ids) |
| **Citron** (Switch) | vivant mais irrégulier (cité dans le DMCA de février 2026) | 8 | probablement comme Eden (fork de yuzu) | probablement comme Eden | — | **Partiel** (non confirmé) |
| **Flycast** (DC/Naomi) | actif | 4 | **Oui** : `emu.cfg` dans le dossier « home », par défaut `/sdcard/Android/data/com.flycast.emulator/files/` (fichier directement à la racine du home : **non confirmé**) | `[input] maple_<descriptor> = <port>` ; mapping `mappings/Android_<nom>[-<descriptor>].cfg` | Oui (mapping Android par défaut ; **non confirmé** dans le code) | **Oui** (par descriptor) |
| **ARMSX2** (PS2) | très actif (v3.0, 2026-12-01) | 2 (8 avec multitap) | **Non** : épinglages en SharedPreferences (`pad_router_pinned`) | descriptor → port, sinon premier appui | Oui (liaisons par keycode Android, globales) | **Non** (inutile : le premier appui suffit) |
| **NetherSX2 / AetherSX2** | AetherSX2 mort (2023) ; NetherSX2 = patch figé | 2 | ? (`Android/data/xyz.aethersx2.android/` contient sauvegardes et cartes mémoire) | ? | oui selon les guides | **Non** (non confirmé ; à abandonner) |
| **Lemuroid** | actif | 4 (selon le core) | **Non** (SharedPreferences) | port = rang dans la liste des pads triée par `controllerNumber`, vraies manettes comprises ; liaisons par descriptor | Oui | **Non** |
| **Mupen64Plus FZ** | dépôt inactif depuis 2024-04 | 4 | **Non** (`playerMapV2` en SharedPreferences privées par ROM) | `joueur$nom#deviceId` | Oui (profils intégrés) | **Non** |
| **MAME4droid 2024** | actif (sept. 2026) | 4 | **Non** (`mame4droid_prefs`, privé) | 1er événement → 1er slot libre ; ID persistant par descriptor | Oui | **Non** |
| **DuckStation** | abandon annoncé en mars 2026, puis réécriture Compose (nov. 2026) | 2 (8 avec multitap) | ? | ? | ? | **Non** (non confirmé ; à surveiller) |
| **Redream** | fermé, peu mis à jour | 4 | ? (probablement privé) | menu « Port A… → appareil » | ? | **Non** (non confirmé) |
| **ePSXe** | payant, figé (**non confirmé**) | 2 (4 avec multitap, écran partagé) | ? (probablement SharedPreferences) | ? | ? | **Non** (non confirmé) |
| **Winlator** (+ forks) | upstream actif ; forks cmod, GameNative… | 4 (XInput) selon un fork | ? (conteneurs probablement dans `/data/data`, **non confirmé**) | ? | oui (XInput) | **Non** (non confirmé) |
| **PPSSPP** | actif | **1** (PSP) | `PSP/SYSTEM/controls.ini` | `deviceId-keycode` | oui | **Non (hors sujet)** : une seule manette |
| **Azahar** (ex-Lime3DS / Citra) | actif | **1** (3DS) | — | — | — | **Non (hors sujet)** |
| **melonDS Android / DraStic** | statut non vérifié | **1** (DS) | — | — | — | **Non (hors sujet)** |
| **My Boy / John GBA** | statut non vérifié | **1** (le câble link passe par le réseau) | — | — | — | **Non (hors sujet)** |
| **Vita3K Android** | statut non vérifié | 1 en pratique (PS TV : plusieurs manettes, **non confirmé**) | — | — | — | **Non (hors sujet)** |
| **Skyline / yuzu / Sudachi / Citra MMJ / Lime3DS / Dolphin MMJR** | morts ou fusionnés | — | — | — | — | **Abandon** |

---

## 2. Fiches détaillées

### 2.1 RetroArch : **Oui**

- **Paquets** : `com.retroarch` (Play Store, gratuit), `com.retroarch.aarch64` (Play 64 bits), `com.retroarch.ra32`. Aussi sur le site officiel et sur F-Droid (**non confirmé** pour F-Droid). Gratuit.
- **Joueurs** : `input_max_users` (16 au maximum) ; le core fixe la limite réelle.
- **Fichier** : `getExternalFilesDir()/retroarch.cfg`, soit `/storage/emulated/0/Android/data/<pkg>/files/retroarch.cfg`. Le front Java choisit ce chemin s'il existe ; sinon il retombe sur le dossier interne `getFilesDir()`, non écrivable. Source : [UserPreferences.java v1.22.2](https://raw.githubusercontent.com/libretro/RetroArch/v1.22.2/pkg/android/phoenix-common/src/com/retroarch/browser/preferences/util/UserPreferences.java). Des surcharges par core ou par jeu (`config/<core>/<core>.cfg`, `<jeu>.cfg`) peuvent redéfinir `joypad_index`.
- **Clés (v1.22.2)**, d'après [configuration.c v1.22.2](https://raw.githubusercontent.com/libretro/RetroArch/v1.22.2/configuration.c) :
  - `input_playerN_joypad_index = <port>` : le port physique lu par le joueur N.
  - `input_playerN_device_reservation_type = 0|1|2` (aucune / préférée / réservée). L'enum est dans [input_defines.h](https://raw.githubusercontent.com/libretro/RetroArch/v1.22.2/input/input_defines.h).
  - `input_playerN_reserved_device = "045e:0b12 Xbox Wireless Controller"` (vid:pid en hexadécimal, puis le nom) ou seulement le nom.
- **Attribution des ports sur Android** : un pad reçoit son port **au premier événement d'entrée** qu'il envoie (`handle_hotplug` appelé depuis la boucle d'événements quand l'id est inconnu, `port = pads_connected`). Source : [android_input.c v1.22.2](https://raw.githubusercontent.com/libretro/RetroArch/v1.22.2/input/drivers/android_input.c).
- **Jumeaux** : la réservation compare vid:pid **ou** le nom. Elle ne départage donc pas deux pads identiques. Dans ce cas, le code cherche simplement le joueur réservé suivant, ce qui donne J1, J2… dans l'ordre de détection. Source : [task_autodetect.c v1.22.2, l.480-580](https://raw.githubusercontent.com/libretro/RetroArch/v1.22.2/tasks/task_autodetect.c). La branche master ajoute des clés `input_plays_as_device_N` / `input_plays_as_player_N` ([input_driver.c master](https://raw.githubusercontent.com/libretro/RetroArch/master/input/input_driver.c)), avec la même logique de correspondance. **Ces clés n'existent que dans les nightlies**, pas dans la v1.22.2.
- **`android_input_recover_port`** : il est appelé avant `handle_hotplug` et retrouve un port **par nom**, ce qui confondrait des jumeaux. Il n'agit toutefois que si `android_input_disconnect_workaround` est activé, et ce réglage vaut **false par défaut** (configuration.c v1.22.2, l.2260). OmniPad doit écrire `android_input_disconnect_workaround = "false"`.
- **Épingler par joueur** : écrire `input_playerN_joypad_index = N-1` pour N = 1..k, sans réservation. Après le lancement, OmniPad envoie un événement neutre (un léger mouvement d'axe) à chaque pad, dans l'ordre J1 → Jk. Pour mélanger des familles (Xbox J1, DualSense J2), on peut ajouter une réservation « préférée » par vid:pid.
- **Auto-mapping** : les profils autoconfig Android existent ([dépôt autoconfig](https://github.com/libretro/retroarch-joypad-autoconfig/tree/master/android)) : « Xbox Wireless Controller » (nom, 045e:02e0/02fd), « DualSense Wireless Controller » (054c:0ce6), « Pro Controller » (057e:2009). L'Xbox 0b12 est reconnu par le nom, pas par le pid.
- **Fermer l'appli** : oui. `config_save_on_exit = true` par défaut, donc RetroArch réécrit le cfg en quittant. Il faut faire `am force-stop` avant d'écrire. Le format clé = "valeur" est très stable.

### 2.2 Dolphin : **Oui** (le meilleur cas)

- **Paquet** : `org.dolphinemu.dolphinemu` (Play Store, gratuit ; builds dev sur dolphin-emu.org). Les forks MMJR sont morts et sans intérêt.
- **Joueurs** : 4 manettes GameCube et 4 Wiimotes.
- **Fichiers** : dossier utilisateur = `getExternalFilesDir()`, soit `/sdcard/Android/data/org.dolphinemu.dolphinemu/files/`. L'ancien `/sdcard/dolphin-emu` n'est utilisé que s'il existe déjà et que la permission est accordée. Source : [DirectoryInitialization.kt](https://raw.githubusercontent.com/dolphin-emu/dolphin/master/Source/Android/app/src/main/java/org/dolphinemu/dolphinemu/utils/DirectoryInitialization.kt). On y trouve `Config/GCPadNew.ini` ([GCPad1]…[GCPad4]), `Config/WiimoteNew.ini` et `Config/Dolphin.ini` (`[Core] SIDevice0..3 = 6` pour brancher une manette GC standard sur chaque port ; **valeur 6 à confirmer**).
- **Identification** : `Device = Android/<id>/<nom>`. `<id>` vaut `InputDevice.getControllerNumber()` quand il est libre pour ce nom (`GetPreferredId`), sinon le premier id libre. Sources : [Android.cpp](https://raw.githubusercontent.com/dolphin-emu/dolphin/master/Source/Core/InputCommon/ControllerInterface/Android/Android.cpp) et [ControllerInterface.cpp](https://raw.githubusercontent.com/dolphin-emu/dolphin/master/Source/Core/InputCommon/ControllerInterface/ControllerInterface.cpp). Exemple : `[GCPad2] Device = Android/<controllerNumber du pad de J2>/Xbox Wireless Controller`. Ce numéro vaut 2 seulement si aucune vraie manette n'est connectée ; avec deux Joy-Con grabbés, il vaut 4. Il faut le lire dans `dumpsys input` au moment d'écrire.
- **Jumeaux** : départagés par le controllerNumber, donc par l'ordre de connexion. C'est déterministe si OmniPad crée les pads dans l'ordre des joueurs et relit les numéros réels.
- **Auto-mapping** : **non**. Sur Android, `GCPad::LoadDefaults` ne mappe que le moteur de vibration et l'accéléromètre ([GCPadEmu.cpp](https://raw.githubusercontent.com/dolphin-emu/dolphin/master/Source/Core/Core/HW/GCPadEmu.cpp)). OmniPad doit écrire toutes les liaisons. Les entrées s'appellent `Button A`, `Button B`, `Button X`, `Button L1`, `Button R2`… et `Axis <n>±` (noms des keycodes et axes Android, cf. Android.cpp l.192+). Exemple : ``Buttons/A = `Button A` ``. Les noms exacts des axes sont à relever une fois sur l'appareil.
- **Fermer l'appli** : oui (force-stop). Les ini sont relus au démarrage du processus et réécrits quand on quitte les réglages. Format stable depuis des années.

### 2.3 Eden (Switch) : **Oui / partiel**

- **Paquet** : `dev.eden.eden_emulator` (variantes `.nightly`, `dev.legacy.eden_emulator`). Source : [build.gradle.kts](https://raw.githubusercontent.com/eden-emulator/mirror/master/src/android/app/build.gradle.kts). Distribution : git.eden-emu.dev et le miroir GitHub `eden-emulator/mirror`. Gratuit ; absence du Play Store **non confirmée**.
- **Joueurs** : 8.
- **Fichier** : dossier utilisateur = `getExternalFilesDir(null)` ([DirectoryInitialization.kt](https://github.com/eden-emulator/mirror/tree/master/src/android/app/src/main/java/org/yuzu/yuzu_emu/utils)), donc `/sdcard/Android/data/dev.eden.eden_emulator/files/config/config.ini`. Le sous-chemin `config/config.ini` est hérité de yuzu, **à vérifier sur l'appareil**. Clés `player_<i>_<bouton>` et `player_<i>_use_system_vibrator` ([android_config.cpp](https://raw.githubusercontent.com/eden-emulator/mirror/master/src/android/app/src/main/jni/android_config.cpp)) ; `player_<i>_connected` et `player_<i>_type` ([frontend_common/config.cpp](https://raw.githubusercontent.com/eden-emulator/mirror/master/src/frontend_common/config.cpp)).
- **Identification** : ParamPackage `engine:android,guid:<16 hex pid><16 hex vid>,port:<n>,button:<keycode>`. Le GUID = `String.format("%016x%016x", productId, vendorId)` : **identique pour deux jumeaux**. `port` = rang du pad parmi les manettes physiques dans l'ordre de `InputDevice.getDeviceIds()`, donc l'ordre de création. Sources : [InputHandler.kt](https://raw.githubusercontent.com/eden-emulator/mirror/master/src/android/app/src/main/java/org/yuzu/yuzu_emu/utils/InputHandler.kt) et [android.cpp](https://raw.githubusercontent.com/eden-emulator/mirror/master/src/input_common/drivers/android.cpp).
- **Épingler** : créer les pads dans l'ordre, puis calculer le port réel de chaque pad (son rang parmi **toutes** les manettes physiques, Joy-Con grabbés compris) et l'écrire. `port:0` ne désigne J1 que s'il n'y a aucune autre manette. Toute recréation d'un pad change son id et donc son rang : il faut réécrire le fichier. Attention : la map interne est indexée par `controllerNumber`, et un pad sans controllerNumber (0) serait fusionné avec un autre.
- **Auto-mapping** : la fonction « auto-map » de l'appli utilise `GetButtonMappingForDevice`. Il n'y a pas de liaison par défaut tant que rien n'est configuré (**non confirmé**).
- **Fragilité** : le format ini de yuzu (guillemets échappés, clés `\default`) change d'un fork à l'autre. Il faut le relever sur un fichier produit par l'appli avant d'écrire. Force-stop obligatoire.

### 2.4 Citron (Switch) : **partiel, non confirmé**

Fork de yuzu, toujours publié en 2026 malgré le DMCA groupé de Nintendo du 2026-02-14 ([tech-insider](https://tech-insider.org/eden-vs-citron-vs-sudachi-reborn-android-2026/), [Android Authority](https://www.androidauthority.com/citron-pathfinder-update-3637142/)). Le nom du paquet et le format sont **non confirmés**. Ils sont probablement identiques à Eden (même `InputHandler` hérité de yuzu). Sudachi est mort ou non maintenu ; yuzu est mort (2024) ; Skyline est mort (2023).

### 2.5 Flycast (Dreamcast / Naomi) : **Oui**

- **Paquet** : `com.flycast.emulator` (applicationId dans [build.gradle](https://raw.githubusercontent.com/flyinghead/flycast/master/shell/android-studio/flycast/build.gradle) ; Play Store et GitHub, gratuit). Dépôt actif (push du 2026-11-29).
- **Joueurs** : 4 ports maple.
- **Fichier** : dossier « home » = préférence `pref_home`, par défaut `getExternalFilesDir(null)` ([BaseGLActivity.java](https://raw.githubusercontent.com/flyinghead/flycast/master/shell/android-studio/flycast/src/main/java/com/flycast/emulator/BaseGLActivity.java)), donc `/sdcard/Android/data/com.flycast.emulator/files/emu.cfg`, plus `mappings/`.
- **Identification** : `[input] maple_<unique_id> = <port 0..3>`, où `unique_id` = `InputDevice.getDescriptor()`. Mapping par appareil : `Android_<nom>.cfg`, ou par instance `Android_<nom>-<descriptor>.cfg`. Sources : [gamepad_device.cpp l.587-828](https://raw.githubusercontent.com/flyinghead/flycast/master/core/input/gamepad_device.cpp), [android_gamepad.h](https://raw.githubusercontent.com/flyinghead/flycast/master/shell/android-studio/flycast/src/main/jni/src/android_gamepad.h), [InputDeviceManager.java](https://raw.githubusercontent.com/flyinghead/flycast/master/shell/android-studio/flycast/src/main/java/com/flycast/emulator/periph/InputDeviceManager.java). Sans entrée `maple_`, le port suit l'ordre d'ajout (0, 1, 2, puis 3 pour tous les suivants), vraies manettes comprises. Il faut donc écrire les entrées `maple_` explicitement.
- **Épingler** : écrire `maple_<descriptor du pad Jn> = n-1`. Le descriptor se lit depuis le shell (`dumpsys input`) une fois les pads créés. Il est stable si l'ordre de création l'est, ou si OmniPad passe à uhid avec `uniq`.
- **Auto-mapping** : mapping Android par défaut (**non confirmé** dans le détail). Force-stop recommandé.

### 2.6 PS2 : ARMSX2 **Non (inutile)**, NetherSX2 / AetherSX2 **à abandonner**

- **ARMSX2** : paquet `com.armsx2` (les nightlies ont un autre applicationId), dépôt [ARMSX2/ARMSX2](https://github.com/ARMSX2/ARMSX2), version 3.0 publiée le 2026-12-01, aussi sur le Play Store, gratuit et open source. 2 joueurs, 8 avec multitap. L'attribution est « premier appui = J1, suivant = J2 ». Des épinglages manuels `descriptor → port` sont stockés en JSON dans les SharedPreferences (`pad_router_pinned`), donc **non écrivables** par le shell. Source : [PadRouter.kt](https://raw.githubusercontent.com/ARMSX2/ARMSX2/master/platforms/android/app/src/main/java/com/armsx2/input/PadRouter.kt). Les liaisons sont globales, par keycode Android, ce qui fait marcher Xbox et DualSense d'office. Pour OmniPad : faire appuyer les pads dans l'ordre des joueurs (impulsion simulée) suffit.
- **AetherSX2** (`xyz.aethersx2.android`) : abandonné en 2023. **NetherSX2** ([patch Trixarian](https://github.com/Trixarian/NetherSX2-patch)) en est un dérivé figé. Format de configuration des manettes **non confirmé**. Code fermé : à abandonner au profit d'ARMSX2.

### 2.7 Lemuroid : **Non** (mais automatique)

`com.swordfish.lemuroid`, dépôt [Swordfish90/Lemuroid](https://github.com/Swordfish90/Lemuroid), actif. Play Store et F-Droid, gratuit. Port = rang du pad activé dans la liste triée par `controllerNumber`. Liaisons et activation sont stockées en SharedPreferences, avec le descriptor pour clé. Source : [InputDeviceManager.kt](https://raw.githubusercontent.com/Swordfish90/Lemuroid/master/lemuroid-app/src/main/java/com/swordfish/lemuroid/app/shared/input/InputDeviceManager.kt). Les pads virtuels créés dans l'ordre se suivent, mais les vraies manettes grabbées (numéros plus bas) prennent les premiers ports, sauf si l'utilisateur les désactive dans Lemuroid. Ce réglage n'est pas écrivable par OmniPad.

### 2.8 Mupen64Plus FZ : **Non**

`org.mupen64plusae.v3.fzurita` (Play Store, gratuit + Pro ; **nom de paquet non confirmé**). Dépôt [fzurita/mupen64plus-ae](https://github.com/fzurita/mupen64plus-ae), inactif depuis 2024-04. La carte des joueurs `playerMapV2` (format `1$<nom>#<deviceId>,2$…`) est stockée dans des SharedPreferences privées par ROM (`<md5>_preferences`). Sources : [PlayerMap.java](https://raw.githubusercontent.com/fzurita/mupen64plus-ae/master/app/src/main/java/paulscode/android/mupen64plusae/input/map/PlayerMap.java), [GamePrefs.java](https://raw.githubusercontent.com/fzurita/mupen64plus-ae/master/app/src/main/java/paulscode/android/mupen64plusae/persistent/GamePrefs.java). Non écrivable. Les profils de manette (`profiles/controller.cfg`) sont aussi dans le dossier de l'appli.

### 2.9 MAME4droid (Current) : **Non** (automatique)

`com.seleuco.mame4d2024`, dépôt [seleuco/MAME4droid-Current](https://github.com/seleuco/MAME4droid-Current), actif en 2026, Play Store. 4 joueurs. Une manette générique prend le premier slot libre au premier événement qu'elle envoie (`registerGenericController`). Chaque descriptor reçoit un ID persistant, stocké dans les SharedPreferences privées `mame4droid_prefs`. Source : [GameController.java](https://raw.githubusercontent.com/seleuco/MAME4droid-Current/HEAD/android-MAME4droid/app/src/main/java/com/seleuco/mame4droid/input/GameController.java). Rien à écrire.

### 2.10 DuckStation : **Non confirmé**

`com.github.stenzek.duckstation` (**non confirmé**). Abandon annoncé en mars 2026, puis réécriture en Jetpack Compose avec des mises à jour en novembre 2026 ([Android Authority, nov. 2026](https://androidauthority.com/duckstation-ps1-emulator-android-updates-3731072), [mars 2026](https://www.androidauthority.com/duckstation-ends-android-support-3648430/)). Disponibilité du code Android et stockage de la configuration : **non confirmés**. À réévaluer plus tard.

### 2.11 Redream, ePSXe : **Non confirmé**

Applis fermées et payantes en partie (Redream Premium ; ePSXe payant). Redream : choix de l'appareil par port dans l'onglet INPUT ([guide](https://www.joeysretrohandhelds.com/guides/redream-android-setup-guide/)), fichier Android non documenté. ePSXe : 2 joueurs (4 avec multitap), écran partagé ; stockage **non confirmé**. À abandonner.

### 2.12 Winlator : **Non**

Conteneurs et réglages probablement dans `/data/data` (**non confirmé**). Les forks (cmod v13) annoncent 4 manettes XInput « J1-J4 dans l'ordre » ([notes cmod_v13](https://newreleases.io/project/github/coffincolors/winlator/release/cmod_v13)) ; l'upstream n'en dit rien ([doc](https://mintlify.wiki/brunodev85/winlator/controls/external-controllers)). Créer les pads dans l'ordre est le seul levier.

### 2.13 Systèmes à une seule manette : **hors sujet**

PPSSPP (`org.ppsspp.ppsspp`, Gold `org.ppsspp.ppssppgold` ; PSP, un seul joueur local), Azahar (successeur de Lime3DS et Citra, 3DS), melonDS Android, DraStic (DS), My Boy et John GBA (GBA ; le câble link passe par le réseau), Vita3K. Aucun intérêt pour le multijoueur local sur un seul appareil.

---

## 3. Risques transverses

1. **Ordre des joueurs** : il est déterminé par l'ordre de création des pads (Dolphin, Eden, Lemuroid, Flycast par défaut) ou par l'ordre du premier événement (RetroArch, ARMSX2, MAME4droid). OmniPad doit créer les pads en partant de zéro et dans l'ordre, puis les « réveiller » dans l'ordre après le lancement de l'émulateur.
2. **Descriptors à nonce** : stables seulement si l'ordre de recréation est stable. La parade durable est uhid avec un `uniq` par joueur.
3. **Vraies manettes (grabbées ou non)** : elles restent des InputDevices et occupent controllerNumbers, rangs dans `getDeviceIds()` et ports Lemuroid, Eden et Flycast. Une vraie manette Bluetooth a un `uniq` (son adresse MAC), donc un descriptor différent des pads virtuels. Toutes les valeurs doivent être relues avec `dumpsys input` au moment d'écrire.
4. **Réécriture à la fermeture** : RetroArch, Dolphin et Eden réécrivent leur config. Il faut `am force-stop` avant d'écrire, puis relancer.
5. **Fragilité des formats** : RetroArch et Dolphin sont stables ; Eden et Citron (ini yuzu) sont fragiles, il faut relever un fichier réel par version ; les clés `input_plays_as_*` de RetroArch n'existent que dans les nightlies.
