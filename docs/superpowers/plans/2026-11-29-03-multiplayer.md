# Plusieurs joueurs - Plan d'implémentation

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Jusqu'à 4 joueurs : une manette complète ou une paire de Joy-Con par joueur, Joy-Con seule à l'horizontale à la demande, gestes L+R / SL+SR et carte « Joueurs », sans changer le jeu en solo.

**Architecture:** Un `PlayerManager` pur (testable) attribue chaque source à un emplacement stable (1 à 4) et détecte les gestes. Un `PlayerHub` crée à la demande une `VirtualPad` par emplacement (phys `omnipad/p<N>`, souris uniquement sur J1), transforme les Joy-Con horizontales en manette complète et route entrées, mouvement et vibrations. `EvdevReader` et le BLE parlent au hub via une interface `InputRouter` au lieu d'une `VirtualPad`.

**Tech Stack:** Kotlin, AIDL, Compose, JUnit 4.

**Spec:** `docs/superpowers/specs/2026-11-29-omnipad-v1-design.md` (§4, §6.6, §10)

## Global Constraints

- Contraintes des plans 01-02 (minSdk 33, pas de secret, textes FR sans « — », installation seulement si le bridge ne tourne pas).
- Emplacements stables : J1 existe dès le démarrage ; J2..J4 créés à la première apparition, conservés jusqu'à l'arrêt ; jamais recréés en cours de session (§10.4).
- Une Joy-Con seule n'est **jamais** mise à l'horizontale automatiquement (§10.1) : seulement par geste ou bouton.
- Gestes (§10.2) : séparer = SL+SR maintenus 1500 ms sur une Joy-Con d'une paire ; associer = L (Joy-Con gauche horizontale) + R (Joy-Con droite horizontale) maintenus ensemble 1000 ms.
- « Tout sur le joueur 1 » (désactivé par défaut) = comportement v0.9 : toutes les sources dans J1.
- Joy-Con 2 : au plus une gauche et une droite (§10.3).
- Clés de source existantes : `L:jc1:<path>`, `R:jc1:<path>`, `L:jc2`, `R:jc2`, `F:pad:<path>`.

## Review Focus

1. Solo avec deux Joy-Con 2 qui se connectent à 5 s d'écart → une seule manette J1, aucune J2 créée (test `PlayerManagerTest.staggeredHalves_pairInSlot1`).
2. La Joy-Con droite se déconnecte en pleine partie puis revient → elle reprend sa place dans le même joueur (test `PlayerManagerTest.halfReconnects_sameSlot`).
3. Appui bref sur SL+SR (souris) → aucune séparation (test `GestureTest.shortSlSr_doesNotSplit`).
4. Manette Xbox + Joy-Con connectées ensemble → deux joueurs ; avec « Tout sur le joueur 1 » → un seul (tests `PlayerManagerTest.fullPlusJoycons_twoPlayers`, `mergeAll_singleSlot`).
5. Cinquième manette → ignorée proprement (pas de J5, aucun crash), journal « 4 joueurs maximum » (test `PlayerManagerTest.fifthController_isIgnored`).

---

### Task 1: `PlayerManager` - attribution des emplacements

**Files:** Create `app/src/main/java/com/omnipad/shell/PlayerManager.kt` · Test `app/src/test/java/com/omnipad/shell/PlayerManagerTest.kt`

**Interfaces:**
- Produces:
  - `enum class SourceKind { JOYCON_LEFT, JOYCON_RIGHT, FULL }` ; `fun kindOf(key: String): SourceKind` (`L:` → gauche, `R:` → droite, `F:` → complète)
  - `class PlayerManager(maxSlots: Int = 4)` avec `var mergeAll: Boolean` ; `fun connect(key: String): Int?` (emplacement 1..4 ou null si plein) ; `fun disconnect(key: String)` ; `fun slotOf(key: String): Int?` ; `fun isSideways(key: String): Boolean` ; `fun setSideways(key: String, on: Boolean)` ; `fun pair(keyA: String, keyB: String)` ; `fun split(slot: Int)` ; `fun move(slot: Int, delta: Int)` (échange avec l'emplacement voisin) ; `fun slots(): List<List<String>>` (index 0 = J1).
  - Règles de `connect` : `mergeAll` → J1. Complète → plus petit emplacement vide (J1 compris), sinon nouveau. Demi-Joy-Con → emplacement contenant une demi-Joy-Con opposée seule, non horizontale ; sinon l'emplacement qu'elle occupait avant sa déconnexion s'il est encore libre pour elle ; sinon plus petit emplacement vide ; sinon nouveau.
- [ ] Tests : `firstController_isSlot1`, `staggeredHalves_pairInSlot1`, `fullPlusJoycons_twoPlayers`, `mergeAll_singleSlot`, `halfReconnects_sameSlot`, `twoPairsOfJoycon1_twoPlayers`, `fifthController_isIgnored`, `move_swapsSlots`, `slot1KeepsExistingAfterDisconnect` (J1 vidé reste J1, J2 reste J2).
- [ ] RED → GREEN ; commit `feat: player slot assignment`.

### Task 2: Joy-Con horizontale

**Files:** Create `app/src/main/java/com/omnipad/shell/Sideways.kt` · Test `SidewaysTest.kt`

**Interfaces:**
- Produces: `fun sideways(input: PadInput, left: Boolean): PadInput` qui renvoie une manette complète (stick dans `lx/ly`) :
  - gauche (quart de tour vers la gauche) : stick `(x, y) → (y, -x)` ; ←→B, ↓→A, →→X, ↑→Y ; SL→L, SR→R ; −→PLUS ; Capture→HOME ; LS→LS ; ZL→ZL.
  - droite (quart de tour vers la droite) : stick `(x, y) → (-y, x)` ; A→B, X→A, Y→X, B→Y ; SL→L, SR→R ; +→PLUS ; Home→HOME ; RS→LS ; ZR→ZR.
  - Pas de souris en mode horizontal (−/+ servent de Start).
- [ ] Tests : `left_stickUp_pointsLeft` (entrée ly = -32767 → lx = -32767), `right_stickUp_pointsRight`, `left_leftArrow_isSouth`, `right_A_isSouth`, `slSr_becomeShoulders`, `minus_isStart_onLeft`.
- [ ] RED → GREEN ; commit `feat: sideways Joy-Con layout`.

### Task 3: Gestes

**Files:** Modify `PlayerManager.kt` · Test `GestureTest.kt`

**Interfaces:**
- Produces: `fun PlayerManager.onButtons(key: String, rawButtons: Int, nowMs: Long): GestureEvent?` et `fun tick(nowMs: Long): GestureEvent?` ; `sealed class GestureEvent { data class Split(val slot: Int); data class Paired(val slot: Int) }`. SL+SR maintenus ≥ 1500 ms sur une demi-Joy-Con appariée → `split` puis `Split`. L (gauche horizontale) et R (droite horizontale) maintenus ensemble ≥ 1000 ms → `pair` puis `Paired`. Les boutons bruts sont ceux de la Joy-Con avant transformation.
- [ ] Tests : `holdSlSr_splitsPair`, `shortSlSr_doesNotSplit`, `holdLR_pairsSidewaysJoycons`, `lrOnPairedJoycons_doesNothing`.
- [ ] RED → GREEN ; commit `feat: Switch-like pair/split gestures`.

### Task 4: `PlayerHub` - une manette virtuelle par joueur

**Files:** Create `app/src/main/java/com/omnipad/shell/PlayerHub.kt`, `InputRouter.kt` · Modify `VirtualPad.kt` (`withPointer: Boolean = true` : pas de souris ni de pavé si faux), `EvdevReader.kt` (dépend de `InputRouter`), `BridgeService.kt` · Test `PlayerHubTest.kt` (avec `FakeSink`)

**Interfaces:**
- Consumes: Tasks 1-3, `VirtualPad`, `RumbleRouter`.
- Produces:
  - `interface InputRouter { fun update(key: String, input: PadInput?); fun updateMotion(key: String, m: Motion?) }`
  - `class PlayerHub(profile, nintendoLayout, cursorMode, motion, sink, clock, ticker, rumbleTarget) : InputRouter` ; `fun start()` (crée J1) ; `fun stop()` ; `val players: PlayerManager` ; `fun setPointer(speed, sens)` ; `fun setRumble(enabled, intensity)` ; `fun recenterGyro()` ; `fun snapshot(): List<SlotInfo>` avec `data class SlotInfo(val slot: Int, val sources: List<String>, val sideways: List<String>)` ; `var onGesture: ((GestureEvent) -> Unit)?`.
  - Routage : une source horizontale est transformée par `sideways` puis envoyée sous la clé `F:side:<clé>` à la manette de son emplacement ; changement d'emplacement → `update(ancienne, null)` sur l'ancienne manette. Un `RumbleRouter` par emplacement.
- [ ] Tests : `twoPlayers_twoPadsWithOwnPhys` (une manette complète + une paire → handles distincts, phys `omnipad/p1` et `omnipad/p2`, une seule souris, sur J1) ; `soloPair_singlePad` ; `sidewaysInput_isTransformed` (Joy-Con gauche horizontale, ← pressé → `EV_KEY 304` sur la manette de son joueur, profil Xbox) ; `slotsAreNeverRecreated` (déconnexion puis reconnexion → aucun nouveau `create` pour J2).
- [ ] RED → GREEN ; `BridgeService` délègue au hub ; commit `feat: one virtual pad per player`.

### Task 5: Voyants des Joy-Con

**Files:** Modify `IBridgeCallback.aidl` (`oneway void onPlayerLed(int side, int player);`), `PlayerHub.kt`, `ble/Switch2JoyCons.kt` (`fun setPlayerLed(side: Int, player: Int)` : commande `09 91 01 07 00 08 00 00 <masque> 00 00 00 00 00 00 00`, masque = bit (player-1) ; clignotement de confirmation sur geste : quartet haut), `EvdevReader.kt` (Joy-Con 1 : écriture `1` dans `/sys/class/leds/<nœud>:*:player-<n>/brightness` si accessible, sinon ignoré)
- [ ] Test `PlayerHubTest.ledsFollowSlots` (après `pair`, callback LED reçoit le numéro du joueur pour chaque côté) ; RED → GREEN ; commit `feat: player LEDs`.

### Task 6: AIDL et carte « Joueurs »

**Files:** Modify `IBridge.aidl` (`String players() = 9;` JSON `[{"slot":1,"sources":[...],"sideways":[...]}]`, `oneway void playerAction(String action, int a, int b) = 10;` avec actions `split`, `pair`, `move`, `sideways`), `BridgeConfig.kt` (`mergeAll: Boolean = false`, ajouté à `BridgeConfigTest`), `BridgeForegroundService.kt`, `MainActivity.kt`
- [ ] Carte repliable `CollapsibleCard("card_players", "Joueurs", summary = "2 joueurs")` placée juste après « Manettes sources » : par joueur, pastille « J1 »… couleur de famille de ses manettes, libellés (« Joy-Con 2 gauche + droite », « Manette Xbox »), boutons « Séparer » (paire), « Associer » (deux Joy-Con horizontales), « Horizontale » (Joy-Con seule), « ↑ » / « ↓ » ; interrupteur « Tout sur le joueur 1 » ; rappel des gestes : « Maintenir SL+SR : séparer · Maintenir L+R sur deux Joy-Con horizontales : associer ».
- [ ] Tests `BridgeConfigTest` (mergeAll) RED → GREEN ; build ; commit `feat(ui): players card`.

### Task 7: Vérification

- [ ] `./gradlew :app:testDebugUnitTest assembleDebug` → PASS.
- [ ] Sur le S25 si disponible : solo deux Joy-Con 2 → une seule manette J1 dans `dumpsys input` ; geste SL+SR → deux manettes J1/J2 horizontales ; L+R → retour à une paire ; voyants. Sinon, noter « non vérifié sur matériel ».
- [ ] README (tableau des tests, section « Jouer à plusieurs ») ; manuel intégré (section « Jouer à plusieurs ») ; commit ; push.
