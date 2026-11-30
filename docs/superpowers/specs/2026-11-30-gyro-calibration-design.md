# Calibration de l'orientation du gyroscope - Conception courte

Date : 2026-11-30 · Demande d'Adam : « une fonction pour calibrer les gyroscopes directement dans l'application,
pour les Joy-Con 1, 2 ou d'autres » ; choix de la manette par un clic sur son stick.

## Intention
Chaque manette a un capteur orienté à sa façon (mesuré à la main pour la Joy-Con 2 droite). L'utilisateur doit
pouvoir déterminer et enregistrer lui-même l'orientation de n'importe quelle manette, sans adb.

## Approches
- **Assistant guidé dans l'app (retenu)** : poses immobiles + rotation, calcul automatique, enregistrement par type.
- Table d'orientation codée en dur par manette : impossible à maintenir pour « d'autres » manettes.
- Réglage manuel des axes (listes déroulantes) : trop technique.

## Conception
1. Carte « 6. Gyroscope » → « Calibrer l'orientation ». Écran plein : « Cliquez le stick de la manette à calibrer ».
   La source dont LS ou RS passe à pressé est retenue ; son mouvement **brut** (avant orientation) est lu.
2. Étapes de 10 s (compte à rebours en grand, vibration du téléphone à chaque étape) : (1) à plat, boutons vers le
   plafond, haut de la manette loin de soi ; (2) debout, boutons vers soi, haut de la manette en haut ; (3) sur le côté,
   côté droit de la manette vers le plafond (Joy-Con gauche : le rail ; Joy-Con droite : le côté opposé au rail) ; (4) à plat, un tour vers la gauche.
   Une pose n'est retenue que si l'accélération est stable (écart < 0,1 g) ; la rotation que si |lacet| > 20 °/s.
3. Calcul : axe brut dominant de la gravité en (1) → Y DualSense, en (2) → −Z, en (3) → +X (côté droit vers le
   haut), signe inclus. Refus si deux poses
   donnent le même axe ou si la matrice n'est pas une rotation (déterminant −1). Le gyroscope prend la même matrice ;
   si la rotation (4) donne un lacet négatif, signes du gyroscope inversés.
4. Enregistrement par type : `jc2R`, `jc2L`, `jc1R`, `jc1L`, `pad:<vendor>:<product>`, transmis au shell
   (`BridgeConfig.motionAxes`, texte « jc2R=x,z,-y;… ») et appliqué à chaud. Défauts : Joy-Con 2 = mesure d'Adam,
   autres = identité. « Réinitialiser » efface les réglages.

## Hors périmètre
Recalage du biais (déjà « Recentrer »), calibration des sticks.
