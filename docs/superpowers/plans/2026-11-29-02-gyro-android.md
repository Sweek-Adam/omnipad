# Gyroscope (capteurs Android) - Plan d'implémentation

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Exposer accéléromètre et gyroscope des manettes sources comme capteurs Android de la manette virtuelle PS5 / Switch Pro, lisibles par `InputDevice.getSensorManager()`.

**Architecture:** Un nœud uinput « Motion Sensors » par joueur, avec mêmes vid/pid/bus/version/phys que sa manette (Android le fusionne avec elle, AOSP `isSubDevice`), `INPUT_PROP_ACCELEROMETER`, axes ABS_X..ABS_RZ et `MSC_TIMESTAMP`, aux résolutions de hid-playstation. Les sources (paquet BLE Joy-Con 2, nœud IMU Joy-Con 1, nœud « Motion Sensors » d'une vraie DualSense) sont converties en unités physiques (`Motion` : g et °/s), réorientées, puis ré-encodées.

**Tech Stack:** Kotlin, JNI C, AIDL, JUnit 4.

**Spec:** `docs/superpowers/specs/2026-11-29-omnipad-v1-design.md` (§4, §6.2, §10)

## Global Constraints

- Mêmes contraintes que le plan 01 (minSdk 33, phys `omnipad/p<N>`, pas de secret, solo inchangé, textes FR sans « — », installation seulement si le bridge ne tourne pas).
- Capteurs uniquement pour les profils PS5 (`054c:0ce6`) et Switch Pro (`057e:2009`) ; profil Xbox : aucun nœud capteur.
- Résolutions cibles (hid-playstation) : accélération 8192 par g, plage ±4 g (±32768) ; gyroscope 1024 par °/s, plage ±2048 °/s (±2 097 152), fuzz 16.
- Joy-Con 2 (docs communautaires) : accélération int16×3 à l'offset 0x30 (4096 = 1 g), gyroscope int16×3 à 0x36 (48000 = 360 °/s).
- Sources evdev : convertir avec la résolution déclarée par chaque axe (`input_absinfo.resolution`).

## Review Focus

1. Pas de source de mouvement (Joy-Con 2 qui ne remonte pas d'IMU, Xbox) → le nœud capteur reste à zéro, aucun crash (test `MotionSelectorTest.noSource_isNull`).
2. Valeurs hors plage (choc, rotation très rapide) → bornées à la plage déclarée, pas de dépassement d'entier (test `MotionEncoderTest.clamps`).
3. La Joy-Con droite d'une paire se déconnecte → le gyroscope bascule sur la gauche, puis revient à la droite quand elle revient (test `MotionSelectorTest.fallsBackToLeft`).
4. Recentrage demandé pendant que la manette bouge → le biais n'est appliqué qu'après un échantillon stable ; sinon, garder l'ancien (test `GyroBiasTest.movingSamples_keepOldBias`).
5. Deux joueurs plus tard (plan 03) : chaque nœud capteur doit porter le phys de son joueur (test `VirtualPadTest.motionNode_sharesPadIdentity`).

---

### Task 1: Natif - résolution des axes evdev et `MSC_TIMESTAMP`

**Files:** Modify `app/src/main/cpp/bridge.c`, `shell/Native.kt`, `shell/InputSink.kt`

**Interfaces:**
- Produces: `Native.evdevAbsInfo(fd, code): IntArray` renvoie `[value, min, max, resolution]` ; `DeviceSpec.msc: IntArray = IntArray(0)` (codes MSC, ex. `MSC_TIMESTAMP = 0x05`) transmis à `uinputCreate(..., msc: IntArray)` qui active `EV_MSC` et `UI_SET_MSCBIT`.
- [ ] Implémenter ; `./gradlew :app:testDebugUnitTest assembleDebug` → PASS / BUILD SUCCESSFUL ; vérifier les symboles avec `llvm-nm -D` ; commit `feat(native): abs resolution and MSC support`.

### Task 2: Modèle `Motion`, décodage et encodage

**Files:** Create `shell/Motion.kt`, `ble/Jc2Motion.kt` · Test `shell/MotionEncoderTest.kt`, `ble/Jc2MotionTest.kt`

**Interfaces:**
- Produces:
  - `data class Motion(val ax: Float, val ay: Float, val az: Float, val gx: Float, val gy: Float, val gz: Float)` (g, °/s)
  - `object MotionEncoder { fun toEvents(m: Motion): IntArray /* [ABS_X..ABS_RZ] valeurs */ }` (accél × 8192, gyro × 1024, bornées)
  - `fun motionFromEvdev(values: IntArray /*6*/, res: IntArray /*6*/): Motion` (valeur / résolution ; résolution 0 → 0)
  - `object Jc2Motion { fun parse(packet: ByteArray): Motion? }` (null si paquet < 0x3C octets)
- [ ] Tests : `MotionEncoderTest.oneG_isResolution` (az = 1 g → 8192) ; `degPerSec_scales` (gz = 90 → 92160) ; `clamps` (az = 10 g → 32768, gz = 5000 → 2097152 et négatifs symétriques) ; `evdev_usesResolution` (valeur 4096, résolution 4096 → 1 g ; résolution 0 → 0) ; `Jc2MotionTest.parsesOffsets` (paquet de 64 octets avec 4096 en int16 LE à 0x34 et 12000 en int16 LE à 0x3A → az = 1 g, gz = 12000 × 360 / 48000 = 90 °/s) ; `shortPacket_isNull`.
- [ ] RED → implémenter → GREEN ; commit `feat: motion model, Joy-Con 2 IMU decoding, DualSense encoding`.

### Task 3: Orientation et choix de la source

**Files:** Create `shell/MotionSelector.kt` · Test `shell/MotionSelectorTest.kt`

**Interfaces:**
- Produces:
  - `enum class MotionFrame { JOYCON_LEFT, JOYCON_RIGHT, DUALSENSE }` et `fun orient(m: Motion, frame: MotionFrame): Motion` qui ramène chaque source au repère DualSense (X droite, Y haut, Z vers le joueur). Tables par défaut : DualSense = identité ; Joy-Con droite et gauche = permutation/inversion d'axes à établir sur matériel (Task 6) et à garder dans une seule table.
  - `class MotionSelector { fun update(key: String, m: Motion); fun remove(key: String); fun current(): Motion? }` : priorité « Joy-Con droite » (clés `R:jc1…`, `R:jc2`) > manette complète (`F:…`) > « Joy-Con gauche » (`L:…`).
  - `class GyroBias { fun startRecenter(); fun feed(m: Motion): Motion }` : pendant le recentrage, accumule 100 échantillons ; si l'écart de gyro reste < 3 °/s, enregistre la moyenne comme biais ; sinon garde l'ancien biais ; `feed` renvoie la valeur corrigée.
- [ ] Tests : `prefersRightJoycon`, `fallsBackToLeft`, `noSource_isNull`, `dualSense_isIdentity`, `GyroBiasTest.stillSamples_setBias`, `GyroBiasTest.movingSamples_keepOldBias`.
- [ ] RED → GREEN ; commit `feat: motion source selection, orientation and gyro recentering`.

### Task 4: Nœud capteur de la manette virtuelle

**Files:** Modify `shell/VirtualPad.kt`, `shell/Profiles.kt` (`Codes.INPUT_PROP_ACCELEROMETER = 0x06`, `MSC_TIMESTAMP = 0x05`, `EV_MSC = 4`) · Test `VirtualPadTest`

**Interfaces:**
- Consumes: Tasks 1-3.
- Produces: `VirtualPad(..., motion: Boolean = false)` ; `fun updateMotion(key: String, m: Motion?)` (null = source partie) ; `fun recenterGyro()`. Nœud créé si `motion && profile.id in (DUALSENSE, SWITCH_PRO)`, nom `profile.deviceName + " Motion Sensors"`, mêmes vendor/product/bus/version/phys que la manette. Émission : 6 `EV_ABS` + `EV_MSC MSC_TIMESTAMP` (µs, depuis `clockNs`) + SYN, à chaque mise à jour de la source choisie.
- [ ] Tests : `motionNode_sharesPadIdentity` (même vendor/product/version/phys que la manette, `props` contient 6, `msc` contient 5) ; `xboxProfile_hasNoMotionNode` ; `motionUpdate_emitsEncodedValues` (Motion(az = 1 g) depuis `"R:jc2"` → `EV_ABS ABS_Z = 8192` sur le nœud capteur).
- [ ] RED → GREEN ; commit `feat: virtual motion sensors node`.

### Task 5: Brancher les sources

**Files:** Modify `IBridge.aidl` (`oneway void updateMotion(int side, in float[] motion) = 7;` et `oneway void recenterGyro() = 8;`), `ble/Switch2JoyCons.kt` (appelle `Jc2Motion.parse` à chaque paquet, envoie au plus toutes les 8 ms), `BridgeForegroundService.kt`, `shell/BridgeService.kt`, `shell/EvdevReader.kt` (ne plus ignorer les nœuds « IMU » des Joy-Con 1 : les capturer et lire leurs 6 axes avec leurs résolutions ; nœuds capteurs d'une vraie DualSense = `INPUT_PROP_ACCELEROMETER` + vendor 054c ; clés de mouvement `L:jc1:<path>` / `R:jc1:<path>` / `F:pad:<path>`), `BridgeConfig.kt` (`motionEnabled: Boolean = true`).
- [ ] Ajouter `motionEnabled` à `BridgeConfigTest.roundTrip` (RED puis GREEN) ; implémenter ; tests PASS ; build OK ; commit `feat: feed Joy-Con and DualSense motion to the virtual pad`.

### Task 6: Réglages, lecture de contrôle et vérification sur matériel

**Files:** Modify `MainActivity.kt`, `BridgeForegroundService.kt`

**Interfaces:**
- Produces: carte repliable `CollapsibleCard("card_motion", "6. Gyroscope", summary = …)` : interrupteur « Gyroscope » (désactivé et grisé en profil Xbox, avec la mention « La manette Xbox n'a pas de gyroscope »), bouton « Recentrer (manette posée à plat) », lecture en direct des capteurs **tels qu'Android les voit** (via `InputDevice.getSensorManager()` de la manette virtuelle : accél. en m/s², gyro en rad/s, 3 décimales), préférence `motion`.
- [ ] Implémenter ; build ; installer.
- [ ] Sur le S25 (Joy-Con 2 en SYNC, profil PS5) : la lecture de contrôle bouge quand on tourne la Joy-Con droite ; poser à plat → accélération ≈ (0, 9,8, 0) ou (0, 0, 9,8) selon le repère ; ajuster la table d'orientation de la Task 3 pour que pencher vers soi / tourner à droite donnent les mêmes signes qu'une DualSense (repère hid-playstation), ajouter un test par correction. Noter ce qui n'a pas pu être vérifié (Joy-Con 1, vraie DualSense).
- [ ] README (tableau des tests), commit `feat(ui): gyroscope settings and live readout`, push.
