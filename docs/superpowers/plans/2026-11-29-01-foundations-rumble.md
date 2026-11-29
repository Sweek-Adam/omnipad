# Fondations + Vibrations - Plan d'implémentation

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Rendre la logique testable en JVM, préparer le multijoueur (phys par joueur, config extensible) et transmettre les vibrations des jeux aux vraies manettes.

**Architecture:** La logique de `VirtualPad` écrit via une interface `InputSink` (implémentation native en prod, fausse en test). La manette virtuelle déclare `FF_RUMBLE` ; un thread natif lit les demandes uinput, un `RumbleMixer` pur calcule l'intensité courante, et un routeur l'envoie aux sources (evdev pour Joy-Con 1 / manettes réelles, rappel AIDL vers l'app pour les Joy-Con 2 en BLE).

**Tech Stack:** Kotlin, Jetpack Compose, JNI C (`linux/uinput.h`), AIDL, JUnit 4.

**Spec:** `docs/superpowers/specs/2026-11-29-omnipad-v1-design.md` (§4, §6.0, §6.1, §10)

## Global Constraints

- minSdk 33, targetSdk/compileSdk 37 ; AGP 9.3.2 ; Gradle 9.5.
- phys de nos périphériques : `omnipad/p<N>` pour le joueur N, `omnipad/mouse` pour la souris ; le lecteur ignore tout phys commençant par `omnipad/`.
- Aucun secret dans le dépôt ni dans l'APK.
- Le jeu en solo (fusion des Joy-Con, souris, profils) doit rester identique.
- Textes d'UI en français pour l'instant (l'anglais arrive au plan 11) ; pas de tiret cadratin « — » dans les textes.
- Installation sur le S25 seulement si `adb shell ps -A -o NAME | grep com.omnipad:bridge` est vide, sinon demander à Adam.

## Review Focus

1. OmniPad arrêté ou jeu fermé pendant une vibration → la vraie manette doit s'arrêter de vibrer (test `RumbleMixerTest.stopAll_silences` + arrêt explicite dans `BridgeService.stopInternal`).
2. Effet de durée 0 (infini) ou rejoué plusieurs fois → vibre jusqu'à l'arrêt explicite (test `RumbleMixerTest.zeroLength_isInfinite`).
3. Une source qui se déconnecte pendant une vibration → aucun crash, plus d'écriture vers elle (test `RumbleRouterTest.removedSource_receivesNothing`).
4. Intensité réglée à 0 % ou vibrations désactivées → aucune écriture vers les manettes (test `RumbleRouterTest.zeroIntensity_writesNothing`).
5. Un jeu qui met à jour la vibration 60 fois/s → les écritures BLE Joy-Con 2 restent ≤ 20/s (test `RumbleRouterTest.jc2Updates_areThrottled`).

---

### Task 1: Tests JVM + `InputSink`

**Files:**
- Modify: `gradle/libs.versions.toml` (ajout `junit = "4.13.2"`), `app/build.gradle.kts` (`testImplementation(libs.junit)`)
- Create: `app/src/main/java/com/omnipad/shell/InputSink.kt`
- Modify: `app/src/main/java/com/omnipad/shell/VirtualPad.kt`
- Test: `app/src/test/java/com/omnipad/shell/FakeSink.kt`, `app/src/test/java/com/omnipad/shell/VirtualPadTest.kt`

**Interfaces:**
- Produces:
  - `data class DeviceSpec(val name: String, val bus: Int, val vendor: Int, val product: Int, val version: Int, val keys: IntArray, val axes: IntArray /* [code,min,max,fuzz,flat,res]*n */, val props: IntArray, val phys: String, val rels: IntArray, val ffEffects: Int = 0)`
  - `interface InputSink { fun create(spec: DeviceSpec): Int; fun emit(handle: Int, events: IntArray); fun destroy(handle: Int) }`
  - `object NativeSink : InputSink` (délègue à `Native`)
  - `VirtualPad(profile: Profile, nintendoLayout: Boolean, cursorMode: Int, phys: String = "omnipad/p1", sink: InputSink = NativeSink, clockNs: () -> Long = System::nanoTime, ticker: Boolean = true)` ; `fun tick()` (un pas de ticker, appelable en test)

- [ ] **Step 1: Écrire les tests** dans `VirtualPadTest` avec `FakeSink` (enregistre chaque `create` et la liste des événements émis par handle) et une horloge contrôlée, `ticker = false` :
  - `joyconHalves_merge` : source `"L:jc2"` `PadInput(true, Btn.B)` puis `"R:jc2"` `PadInput(true, 0, rx = 20000)` en profil Xbox → la manette a reçu `EV_KEY 304 = 1` et `EV_ABS ABS_RX > 0`.
  - `mouseModifier_movesCursor_notStick` : source `"L:jc2"` `PadInput(true, Btn.SL, lx = 32767)`, avancer l'horloge de 100 ms puis `tick()` → aucun `EV_ABS ABS_X != 0` sur la manette, au moins un `EV_REL REL_X > 0` sur la souris.
  - `playerPhys_isUsed` : `VirtualPad(..., phys = "omnipad/p2")` → le `DeviceSpec` de la manette a `phys == "omnipad/p2"`, celui de la souris `"omnipad/mouse"`.
- [ ] **Step 2:** `./gradlew :app:testDebugUnitTest` → FAIL (classes absentes).
- [ ] **Step 3:** Créer `InputSink.kt` ; faire passer `VirtualPad` par `sink` pour créer/émettre/détruire ; ticker optionnel ; `pointerStep` utilise `clockNs`. Étendre `Native.uinputCreate` avec la résolution par axe (6 valeurs par axe) et `ffEffects` (utilisé à la Task 3 ; 0 = pas de FF).
- [ ] **Step 4:** `./gradlew :app:testDebugUnitTest` → PASS ; `./gradlew assembleDebug` → BUILD SUCCESSFUL.
- [ ] **Step 5:** Commit `refactor: InputSink abstraction and JVM tests for VirtualPad`.

### Task 2: phys par joueur + configuration en `Bundle`

**Files:**
- Create: `app/src/main/java/com/omnipad/BridgeConfig.kt`
- Modify: `IBridge.aidl`, `shell/BridgeService.kt`, `shell/EvdevReader.kt`, `shell/Native.kt`, `BridgeForegroundService.kt`, `MainActivity.kt`
- Test: `app/src/test/java/com/omnipad/BridgeConfigTest.kt`, `app/src/test/java/com/omnipad/shell/OwnDeviceTest.kt`

**Interfaces:**
- Produces:
  - `data class BridgeConfig(profileId: Int, nintendoLayout: Boolean, switch1: Boolean, switch2: Boolean, gamepads: Boolean, cursorMode: Int, speed: Int, sensitivity: Int, rumbleEnabled: Boolean = true, rumbleIntensity: Int = 100, phoneRumbleFallback: Boolean = false)` avec `fun toBundle(): Bundle` et `companion fun fromBundle(b: Bundle): BridgeConfig` (valeurs par défaut pour les clés absentes)
  - AIDL : `String start(in Bundle config) = 1;` (remplace l'ancienne signature) ; `oneway void updateConfig(in Bundle config) = 5;` (remplace `setPointer`, applique vitesse/sensibilité/vibrations à chaud)
  - `fun isOwnDevice(phys: String): Boolean = phys.startsWith("omnipad/")` dans `Native.kt` (remplace `OUR_PHYS`)
- [ ] **Step 1: Tests** : `BridgeConfigTest.roundTrip` (toutes les valeurs survivent à `toBundle`/`fromBundle` ; utiliser un `Bundle` réel nécessite Robolectric, donc tester via une `Map<String, Any>` : exposer `toMap()`/`fromMap()` et faire `toBundle` par-dessus) ; `BridgeConfigTest.missingKeys_useDefaults` (`fromMap(emptyMap())` → `rumbleIntensity == 100`, `rumbleEnabled == true`) ; `OwnDeviceTest` (`"omnipad/p3"` → true, `"omnipad/mouse"` → true, `"usb-xhci/input0"` → false, `""` → false).
- [ ] **Step 2:** Lancer → FAIL.
- [ ] **Step 3:** Implémenter ; `BridgeService` crée la manette J1 avec `phys = "omnipad/p1"`, la souris avec `"omnipad/mouse"` ; `EvdevReader.classify` utilise `isOwnDevice`. Le service au premier plan et l'UI construisent un `BridgeConfig`.
- [ ] **Step 4:** Tests PASS ; build OK ; installer ; démarrer OmniPad ; `adb shell dumpsys input` montre la manette avec `Location` contenant `omnipad/p1` et la souris `omnipad/mouse`.
- [ ] **Step 5:** Commit `refactor: per-player phys and Bundle-based bridge config`.

### Task 3: FF natif (uinput et evdev)

**Files:**
- Modify: `app/src/main/cpp/bridge.c`, `shell/Native.kt`

**Interfaces:**
- Produces (JNI, dans `Native`) :
  - `uinputCreate(..., ffEffects: Int)` : si > 0, `EV_FF` + `FF_RUMBLE` + `FF_GAIN` et `uinput_setup.ff_effects_max = ffEffects`.
  - `uinputPollFf(fd: Int, timeoutMs: Int, out: IntArray): Int` : lit les événements de la manette virtuelle ; traite `EV_UINPUT/UI_FF_UPLOAD` (`UI_BEGIN_FF_UPLOAD`, copie de `effect.u.rumble.strong_magnitude`, `weak_magnitude`, `replay.length`, `UI_END_FF_UPLOAD` avec `retval = 0`) et `UI_FF_ERASE` ; renvoie des enregistrements de 5 entiers `[kind, effectId, a, b, c]` : kind 1 = upload (a = fort, b = faible, c = durée ms), 2 = erase, 3 = play (a = nombre de répétitions, 0 = stop), 4 = gain (a = gain 0..0xFFFF). Retour = nombre d'enregistrements.
  - `evdevRumble(fd: Int, strong: Int, weak: Int, lengthMs: Int): Int` : sur un nœud evdev réel, (re)charge un effet `FF_RUMBLE` (id conservé par fd, -1 la première fois) puis écrit `EV_FF id 1` ; `strong == 0 && weak == 0` écrit `EV_FF id 0`. Retour 0 ou `-errno`.
- [ ] **Step 1:** Implémenter (pas de test JVM possible : JNI).
- [ ] **Step 2:** `./gradlew assembleDebug` → BUILD SUCCESSFUL, aucun avertissement C nouveau.
- [ ] **Step 3:** Commit `feat(native): uinput force-feedback requests and evdev rumble`.

### Task 4: `RumbleMixer`

**Files:**
- Create: `app/src/main/java/com/omnipad/shell/RumbleMixer.kt`
- Test: `app/src/test/java/com/omnipad/shell/RumbleMixerTest.kt`

**Interfaces:**
- Produces: `class RumbleMixer { fun upload(id: Int, strong: Int, weak: Int, lengthMs: Int); fun erase(id: Int); fun play(id: Int, count: Int, nowMs: Long); fun setGain(gain: Int); fun stopAll(); fun current(nowMs: Long): Pair<Int, Int> }` (fort, faible en 0..65535, gain appliqué ; max des effets actifs ; un effet dont `lengthMs * count` est écoulé n'est plus actif ; `lengthMs == 0` = infini).
- [ ] **Step 1: Tests** : `play_returnsMagnitudes` (upload(1, 40000, 20000, 500), play(1, 1, 0) → current(100) == (40000, 20000)) ; `expired_isSilent` (même effet → current(600) == (0, 0)) ; `zeroLength_isInfinite` (durée 0 → current(60_000) non nul) ; `max_ofTwo` (deux effets → max par canal) ; `stopAll_silences` ; `gain_scales` (setGain(0x8000) → environ la moitié) ; `erase_removes`.
- [ ] **Step 2:** FAIL. **Step 3:** Implémenter. **Step 4:** PASS.
- [ ] **Step 5:** Commit `feat: RumbleMixer`.

### Task 5: Routage des vibrations

**Files:**
- Create: `app/src/main/java/com/omnipad/shell/RumbleRouter.kt`, `app/src/main/aidl/com/omnipad/IBridgeCallback.aidl`
- Modify: `IBridge.aidl` (`void setCallback(IBridgeCallback cb) = 6;`), `shell/VirtualPad.kt` (création avec `ffEffects = 8`, thread qui appelle `uinputPollFf` et alimente le mixer, pas de 10 ms), `shell/EvdevReader.kt` (`fun rumble(sourceKey: String, strong: Int, weak: Int)` via `Native.evdevRumble`), `shell/BridgeService.kt`
- Test: `app/src/test/java/com/omnipad/shell/RumbleRouterTest.kt`

**Interfaces:**
- Consumes: `RumbleMixer` (Task 4), `BridgeConfig.rumble*` (Task 2), `Native.uinputPollFf`/`evdevRumble` (Task 3).
- Produces:
  - `interface RumbleTarget { fun rumble(sourceKey: String, strong: Int, weak: Int) }`
  - `class RumbleRouter(target: RumbleTarget, clockMs: () -> Long) { fun setSources(keys: Collection<String>); fun setSettings(enabled: Boolean, intensity: Int); fun update(strong: Int, weak: Int) }` : envoie l'intensité (× `intensity`/100) à chaque source du joueur ; n'envoie que les changements ; pour les clés `*:jc2` au plus une écriture toutes les 50 ms (la dernière valeur en attente est envoyée au pas suivant) ; si aucune source ne peut vibrer, envoie à la clé spéciale `"phone"`.
  - `IBridgeCallback.aidl` : `oneway void onRumble(int side, int strong, int weak);` (side 0/1 = Joy-Con 2 gauche/droite, -1 = téléphone).
- [ ] **Step 1: Tests** (avec un `RumbleTarget` qui enregistre) : `sendsToAllSources` ; `zeroIntensity_writesNothing` ; `disabled_writesNothing` ; `removedSource_receivesNothing` ; `jc2Updates_areThrottled` (61 `update` en 1 s simulée → ≤ 21 écritures vers `"R:jc2"`, la dernière valeur finit par être envoyée) ; `noSource_goesToPhone`.
- [ ] **Step 2:** FAIL. **Step 3:** Implémenter le routeur, brancher VirtualPad → mixer → routeur → (EvdevReader | callback AIDL). `BridgeService.stopInternal` envoie (0, 0) à toutes les sources avant de détruire.
- [ ] **Step 4:** PASS ; build OK.
- [ ] **Step 5:** Commit `feat: route game rumble to physical controllers`.

### Task 6: Vibration des Joy-Con 2

**Files:**
- Modify: `app/src/main/java/com/omnipad/ble/Switch2JoyCons.kt`, `BridgeForegroundService.kt`

**Interfaces:**
- Consumes: `IBridgeCallback.onRumble` (Task 5).
- Produces: `fun Switch2JoyCons.rumble(side: Int, strong: Int, weak: Int)` ; le service enregistre un `IBridgeCallback.Stub` via `setCallback` et appelle `rumble`, ou le vibreur du téléphone (`VibratorManager`) pour side -1 si `phoneRumbleFallback`.
- [ ] **Step 1: Recherche** : lire la section vibration de `https://github.com/iotlineage/linux-switch2/blob/main/PROTOCOL.md` et la doc vibration de joycon2android (sans copier de code GPL) ; noter le format retenu en commentaire KDoc.
- [ ] **Step 2:** Implémenter : écriture sans réponse sur le canal de vibration du côté (`289326cb-…` gauche, `fa19b0fb-…` droite) avec le format trouvé ; si introuvable ou si l'écriture échoue, repli sur la commande `0A 91 01 02 00 04 00 00 <n> 00 00 00` (n choisi selon l'intensité). Intensité 0 → arrêt.
- [ ] **Step 3:** Build OK ; installer ; Joy-Con 2 connectées ; depuis l'app de test (Task 7) « Tester la vibration » → les deux Joy-Con vibrent ~0,5 s puis s'arrêtent. Noter le résultat réel.
- [ ] **Step 4:** Commit `feat(ble): Joy-Con 2 rumble`.

### Task 7: Réglages et test des vibrations dans l'app

**Files:**
- Modify: `MainActivity.kt`, `BridgeForegroundService.kt`

**Interfaces:**
- Consumes: `BridgeConfig` (Task 2), `IBridge.updateConfig`.
- Produces: carte repliable `CollapsibleCard("card_rumble", "5. Vibrations", summary = "Activées · 100 %")` avec : interrupteur « Vibrations », curseur « Intensité » 0-100 % (pas de 10), interrupteur « Faire vibrer le téléphone si la manette ne peut pas », bouton « Tester la vibration » (actif seulement quand OmniPad tourne) qui trouve l'`InputDevice` dont le nom est celui du profil et dont `descriptor`/`location` correspond à J1, puis appelle `vibratorManager.defaultVibrator.vibrate(VibrationEffect.createOneShot(500, 255))`. Préférences `rumble`, `rumbleIntensity`, `phoneRumble`.
- [ ] **Step 1:** Implémenter ; réglages appliqués à chaud via `updateConfig`.
- [ ] **Step 2:** Build OK ; installer ; vérifier sur le S25 : le bouton fait vibrer les Joy-Con 2 (chaîne complète Android → manette virtuelle → shell → BLE). Intensité 0 % → rien.
- [ ] **Step 3:** Commit `feat(ui): rumble settings and test button`.

### Task 8: Vérification finale du lot

- [ ] **Step 1:** `./gradlew :app:testDebugUnitTest assembleDebug` → tous les tests PASS, BUILD SUCCESSFUL (copier la sortie).
- [ ] **Step 2:** Sur le S25 : solo inchangé (boutons, souris C/SL/SR) ; vibration via le bouton de test ; si possible dans un vrai jeu (Xbox Cloud ou un émulateur) ; noter ce qui n'a pas pu être testé (Joy-Con 1, manettes réelles).
- [ ] **Step 3:** README : ligne « Vibrations » dans le tableau des tests ; commit `docs: rumble status` ; push.
