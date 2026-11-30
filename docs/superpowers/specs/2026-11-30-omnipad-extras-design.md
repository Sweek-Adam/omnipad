# OmniPad - sept ajouts (conception courte)

Date : 2026-11-30 · Demande d'Adam : « fait moi tout » sur la liste d'idées (profils par application, gyroscope
comme stick, sauvegarde, zone morte / courbe, arrêt automatique, turbo logiciel, manette → écran tactile).
Usage d'Adam : Remote Play, Xbox Cloud (navigateur), émulateurs, surtout seul ; S25 (Samsung : le shell ne peut ni
écrire sur /dev/input ni lire sysfs). Aucune release tant qu'Adam ne la demande pas ; installation par adb.

## Contraintes communes
- Textes en ressources fr + en (tests NoHardcodedTextTest / StringsParityTest), pas de « — ».
- Toute logique pure a son test (TDD) ; l'UI est vérifiée par le build et sur le téléphone.
- Les réglages passent par `ConfigStore` / `BridgeConfig` (et `MainActivity.currentConfig()` qui doit tout garder).
- Rien ne change pour qui n'active pas une option (valeurs par défaut = comportement actuel).

## 1. Sauvegarde et restauration (choix : fichier JSON via le sélecteur de fichiers Android)
Carte « Sauvegarde » dans Configurations : « Exporter » (CreateDocument, `omnipad-reglages.json`) et « Importer »
(OpenDocument). Contenu : toutes les préférences « settings » (dont calibrages, voyants, options), les profils de
remappage, les règles par application et les dispositions tactiles. Format versionné `{ "omnipad": 1, ... }`.
Import : remplace, puis applique à chaud. Fonctions pures `backupToJson` / `backupFromJson` testées (valeurs Int,
Boolean, String ; fichier invalide → erreur claire, rien n'est modifié).

## 2. Arrêt automatique (choix : réglage en minutes)
Option « Arrêter OmniPad quand aucune manette n'est connectée depuis » : désactivé (défaut) / 2 / 5 / 10 min.
Le service suit l'heure du dernier joueur présent ; fonction pure `shouldAutoStop(enabledMin, lastSeenMs, nowMs)`.
Message dans le journal avant l'arrêt.

## 3. Zone morte et courbe des sticks
Réglages globaux (carte « Sticks » de Configurations) : zone morte 0-30 % (défaut 8 %, valeur actuelle) et courbe
(linéaire par défaut ; « douce » = exposant 1,5 ; « forte » = exposant 2). Appliqués aux sticks envoyés au jeu
(pas au curseur, qui a déjà sa sensibilité). Fonction pure `shapeStick(x, y, deadzonePct, exponent)` testée
(centre → 0, bord → 32767, rayon conservé en direction).

## 4. Turbo logiciel
Carte « Turbo » : choisir des boutons (A, B, X, Y, L, R, ZL, ZR) et une vitesse (5 / 10 / 15 appuis par seconde).
Tant qu'un bouton turbo est maintenu, la manette virtuelle l'envoie en alternance appuyé / relâché.
Fonction pure `turboPressed(heldMs, ratePerSecond)` testée ; la manette virtuelle se re-rafraîchit pendant le turbo.

## 5. Gyroscope comme stick droit (« visée gyroscopique »)
Option dans la carte Gyroscope : désactivée (défaut) / toujours / en maintenant ZL. Sensibilité 1-10.
Chaque joueur utilise le mouvement de ses propres manettes (repère DualSense déjà orienté) : lacet → stick droit X
(tourner à gauche → stick à gauche), tangage → stick droit Y (lever le haut de la manette → viser vers le haut),
ajouté au stick réel et borné. Fonction pure `gyroToStick(gx, gy, sensitivity)` testée.

## 6. Profils par application
Carte « Profils par application » : liste de règles « application → type de manette émulée (+ profil de
remappage) ». Le service demande au shell l'application au premier plan toutes les 2 s ; si une règle s'applique
(ou ne s'applique plus), il relance la manette virtuelle avec le type voulu (les manettes virtuelles sont recréées :
c'est voulu, un jeu doit voir un nouveau type de manette). Hors règle : réglages normaux. Fonction pure
`configFor(base, rules, foregroundPackage)` testée. Choix de l'application dans la liste des applis installées
(nom + icône), avec recherche.

## 7. Manette → écran tactile (première version)
Pour les jeux mobiles sans manette : une « disposition tactile » par application, active via les profils par
application (type « Tactile »). Le shell crée un écran tactile virtuel (uinput, multi-touch, à la taille de l'écran)
et y injecte des appuis : chaque bouton associé à un point = un appui à cet endroit tant qu'il est maintenu ;
le stick gauche = un joystick virtuel (doigt posé au centre choisi, déplacé dans un rayon) ; le stick droit = glisser
pour la caméra. Éditeur : capture d'écran du jeu (prise par le shell), sur laquelle on place les repères ;
enregistrée par application. Pendant le mode tactile, la manette virtuelle n'envoie pas ces boutons au jeu.
Fonctions pures testées : conversion stick → position du doigt, encodage / décodage d'une disposition.

## Hors périmètre
Gâchettes adaptatives, audio DualSense, publication d'une release.
