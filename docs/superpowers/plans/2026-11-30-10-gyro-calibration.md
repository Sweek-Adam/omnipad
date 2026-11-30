# Calibration du gyroscope - Plan d'implémentation

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans. Steps use checkbox (`- [ ]`) syntax.

**Goal:** Assistant in-app qui détermine l'orientation du capteur de n'importe quelle manette (clic sur son stick, 3 poses + 1 rotation) et l'applique par type de manette.

**Spec:** `docs/superpowers/specs/2026-11-30-gyro-calibration-design.md`

## Global Constraints
- Repère cible DualSense : X droite, Y haut (sortant des boutons), Z vers le joueur. Pose 1 → +Y, pose 2 → −Z, pose 3 → +X.
- Types : `jc2R`, `jc2L`, `jc1R`, `jc1L`, `pad` (toutes les manettes complètes ; par modèle hors périmètre v1). Défauts `jc2R`/`jc2L` = `+x,+z,-y`, autres identité.
- Textes via ressources fr/en ; pas de « — ».

## Review Focus
1. Mesures réelles de la Joy-Con 2 droite → `+x,+z,-y` (test `AxisCalibrationTest.realRightJoycon2`).
2. Deux poses sur le même axe → refus clair (test `sameAxisTwice_isRejected`).
3. Résultat miroir (déterminant −1) → refus (test `mirror_isRejected`).
4. Rotation vers la gauche négative → gyroscope inversé (test `negativeYaw_flipsGyro`).
5. Texte de réglages corrompu → défauts, pas de crash (test `MotionAxesTest.garbage_usesDefaults`).

### Task 1: `AxisMap`, `MotionAxes`, `calibrateAxes` (pur) — tests ci-dessus + `apply_rotates`, `roundTrip`.
### Task 2: Shell — `orient` par type via `MotionAxes` (`BridgeConfig.motionAxes`), échantillons bruts par source, mode « choix par clic de stick » (AIDL `startCalibration()`, `String calibrationTarget()`, `float[] rawMotion(String)`, `stopCalibration()`). Tests hub : `stickClick_selectsSource`, `rawMotion_isBeforeOrientation`.
### Task 3: UI — écran assistant, enregistrement (préférence `motionAxes`), « Réinitialiser », manuel, README.
### Task 4: Vérification, relecture, release v1.0.3.
