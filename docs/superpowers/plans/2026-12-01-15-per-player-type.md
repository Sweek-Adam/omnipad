# C6 Un type de manette par joueur - Plan d'implémentation

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task.

**Goal:** Choisir, en option, le type émulé (Xbox / PS5 / Switch Pro) de chaque joueur ; par défaut chaque joueur
suit le type global (comportement actuel).

**Architecture:** Une table de dérogations par numéro de joueur (`"2:1,3:2"`, texte `shell.PlayerTypes`) enregistrée
dans la préférence `playerTypes` et envoyée dans `BridgeConfig.playerTypes`. `PlayerHub.padFor` crée chaque manette
virtuelle avec le type effectif de son joueur ; `PlayerHub.setPlayerTypes` (appelé au démarrage et à chaque mise à
jour en direct, pas de nouvelle méthode IBridge) recrée seulement les manettes dont le type change, et celles des
joueurs suivants, dans l'ordre, pour qu'Android garde l'ordre des joueurs. La disposition et la dérive du gyro sont
conservées (même hub).

**Tech Stack:** Kotlin, Compose, Shizuku UserService, JUnit 4.

**Spec:** `docs/superpowers/specs/2026-12-01-omnipad-17-ajouts-design.md` (lot C, ligne C6, « Contraintes communes »)

## Global Constraints
- Valeur par défaut = comportement actuel : `playerTypes = ""` (tous suivent le type global).
- Textes en / fr / ar sans « — » (NoHardcodedTextTest, StringsParityTest, RtlTest ; ShellText + son test).
- Préférence `playerTypes` (String) : `SETTINGS_SPEC` (+ `BackupTest`), `configFromPrefs`, `AppState.currentConfig`,
  `BridgeConfig` (dernier champ, + `BridgeConfigTest`). org.json est un bouchon en test unitaire.
- Pas de nouvelle méthode IBridge. Pas de hausse de version, pas d'installation, pas de push.
- Build : `JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew :app:testDebugUnitTest assembleRelease`, 0 échec.

## Décisions (consommateurs du type unique)
| Consommateur | Décision |
|---|---|
| `PlayerHub.padFor` | type effectif du joueur (`effectiveType`) ; le reste inchangé |
| Mouvement exposé | inchangé : chaque `VirtualPad` décide d'après son propre type (PS5 / Switch Pro) |
| Curseur tactile (joueur 1 seul) | `cursorMode` d'après le type effectif du joueur 1 (`cursorFor`) partout où il valait `profileId == 1` |
| Règles par appli | une règle impose son type à **tous** les joueurs (`configFor` vide `playerTypes`) ; en quittant le jeu les dérogations reviennent |
| `profileSwitch` | un changement de `playerTypes` seul = `UPDATE` (en direct, `setPlayerTypes`) |
| `liveUpdate` | garde le type global en cours ; `playerTypes` vient des réglages, vidé sous une règle |
| Flux `runningProfile`, carte d'accueil | reste le type global ; les lignes de l'accueil montrent le type effectif de chaque joueur (renvoyé par le shell) |
| Widget Type, action « Type » de la notification, automatisation SET_TYPE | changent le type global (les joueurs qui suivent) ; dérogations intactes |
| Menu rapide | ligne Type = type effectif du joueur qui l'a ouvert ; s'il a une dérogation, elle tourne ; sinon le type global tourne |
| Disposition au redémarrage du hub | déjà conservée ; la recréation en direct garde le hub (disposition, dérive) |
| DSU | inchangé (lit le mouvement de chaque joueur quel que soit le type) |
| Mode tactile (joueur 1) | `padFor` remet le mode tactile et la coupure sur la nouvelle manette |
| Écran Tester | ligne « Vu comme : PS5 » par joueur |
| Diagnostic | `type.players=` (dérogations enregistrées) et `[PS5]` sur chaque ligne de joueur |
| Temps de jeu | compté avec le type global (inchangé) |
| Échange de joueurs (glisser) | le type appartient au numéro de joueur, pas à la manette |
| Vibration test / lecture du mouvement (réglages) | cherchent la manette virtuelle du type effectif du joueur 1 |
| Page Gyroscope, résumé | gyro disponible si au moins un joueur a un type non Xbox |

## Review Focus
1. Joueur 1 passe de Xbox à PS5 alors que le joueur 2 existe → les deux manettes sont recréées, 1 avant 2.
2. Le joueur 2 change de type → la manette du joueur 1 n'est ni fermée ni recréée.
3. Texte `playerTypes` abîmé (sauvegarde) → les entrées invalides sont ignorées, jamais de plantage.
4. Règle par appli active puis on quitte le jeu → les dérogations reviennent (mise à jour en direct).
5. Dérogation égale au type global → aucune recréation.

### Task 1 : codec pur et réglage
- `shell/PlayerTypes.kt` : `parsePlayerTypes(text): Map<Int, Int>` (joueurs 1..4, types 0..2, le reste ignoré),
  `encodePlayerTypes(map)` (trié par joueur), `effectiveType(global, types, slot)`,
  `withPlayerType(types, slot, type: Int?)` (null = suit le global),
  `padsToRecreate(existing: Set<Int>, global, old, new, cursorChanged): List<Int>` (plus petit joueur existant
  dont le type effectif change, ou 1 si `cursorChanged` ; puis tous les joueurs existants supérieurs, triés).
- `PlayerTypes.kt` (appli) : `cursorFor(profileId, playerTypes, savedCursor)`.
- Tests d'abord : `PlayerTypesTest` (shell), `BridgeConfigTest`, `BackupTest` (clé acceptée), test `configFromPrefs`.
### Task 2 : règles par appli et service
- `configFor` vide `playerTypes` ; `profileSwitch` compare `playerTypes` (UPDATE) ; `liveUpdate` utilise `cursorFor`.
  Tests dans `AppProfilesTest` d'abord.
- Service : la branche UPDATE copie `remap`, `playerTypes`, `cursorMode` ; le pré-contrôle de `checkAppProfile` lit
  la préférence `playerTypes` ; `applyDefaultType` et `checkAppProfile` utilisent `cursorFor`.
### Task 3 : hub et shell
- `PlayerHub(..., playerTypes: Map<Int, Int> = emptyMap())`, `typeOf(slot)`, `setPlayerTypes(types, cursorMode)`
  (sous verrou : calcul, retrait des manettes, biais gyro gardés, `placed` / `motionPlaced` gardés (l'entrée
  suivante va à la nouvelle manette), joueurs en attente bloqués dans `padFor` ; hors verrou : `stopRumble`, `stopAll`, `close` ; puis recréation dans
  l'ordre et `rerouteAll`). Tests `PlayerHubTest` (FakeSink) d'abord : J2 change → J1 intact ; J1 change → 1 puis 2.
- `BridgeService.start` passe les types ; `updateConfig` appelle `setPlayerTypes` ; `players()` ajoute `"emulated"`.
### Task 4 : interface
- `AppState.playerTypes` (suit la préférence), `setPlayerType(slot, type?)` (enregistre + `push()`).
- `PlayerRow.emulated` (lu dans `parsePlayers`, -1 si absent). Carte joueur : puce « Type : … » avec menu
  « Comme les autres » + les trois types. Accueil : type effectif dans la ligne. Tester : « Vu comme : … ».
- Réglages : curseur tactile, gyro, vibration test d'après les types effectifs.
### Task 5 : menu rapide et diagnostic
- `QuickMenuHost.typeLabel(slot)` / `nextType(slot)` ; fonction pure `quickMenuTypeChange(global, types, slot)`
  (test d'abord). Diagnostic : `type.players=` et `[type]` par joueur (test d'abord).
