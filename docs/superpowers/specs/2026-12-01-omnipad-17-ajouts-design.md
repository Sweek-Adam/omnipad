# OmniPad - 17 ajouts (conception)

Date : 2026-12-01 · Demande d'Adam : « fais-moi les 2 listes » (7 + 10 idées proposées après la V1 1.0.0).
Usage d'Adam : S25 Ultra (Samsung : le shell ne peut ni écrire sur /dev/input ni lire le sysfs des entrées), Joy-Con 1 et 2,
DualSense, manette Xbox, Remote Play, Xbox Cloud, jeux mobiles.

## Pourquoi
Rendre OmniPad plus agréable en jeu (capture, menu rapide, maintien, macros), hors jeu (piloter Android, bibliothèque,
automatisation) et dans la durée (batteries, veille, temps de jeu), sans rien changer pour qui n'active pas une option.

## Contraintes communes
- Valeurs par défaut = comportement actuel : chaque ajout qui touche le jeu est **désactivé par défaut**.
- Textes en ressources en / fr / ar (NoHardcodedTextTest, StringsParityTest, ShellTextTest), pas de « — ».
- Chaque nouvelle préférence va dans `SettingsSpec` (sauvegarde) et passe par `ConfigStore` / `BridgeConfig`.
- Logique pure testée en TDD ; l'UI est vérifiée par le build et sur le téléphone.
- Pas de hausse de version, de release ni de fusion dans `main` sans demande d'Adam.
- Nouvelles autorisations Android, à accepter par Adam : **affichage par-dessus les autres applis** (menu rapide, n° C3).
  Aucune autre.

## Ordre du traitement des boutons (fixé une fois pour toutes)
calibration des sticks → remappage → mode une main (couche « shift ») → maintien automatique → macros → turbo →
zone morte / courbe → visée gyroscopique → manette virtuelle.

## Trois lots, trois plans
Les lots A et B ne dépendent que du code. Le lot C dépend de ce que Samsung autorise : chaque point porte son état.
Le type par joueur (C6) change l'architecture : il a son plan à part, en dernier.

### Lot A : traitement des entrées (shell, logique pure)
**A1. Maintien automatique.** Carte « Maintien » (comme Turbo) : boutons A, B, X, Y, L, R, ZL, ZR, clics de stick.
Un appui verrouille le bouton enfoncé, l'appui suivant le relâche. Fonction pure `HoldLatch.feed(buttons) → buttons`.
Incompatible avec le turbo sur le même bouton (le turbo l'emporte, l'UI le signale).

**A2. Mode une main (Joy-Con seul, tenu droit).** Option par Joy-Con seul, désactivée par défaut. La gâchette de ce
Joy-Con (ZL ou ZR) devient la touche de bascule : tant qu'elle est maintenue, le stick devient l'autre stick, les
4 boutons deviennent l'autre groupe (croix ↔ A B X Y), L/R deviennent l'autre gâchette d'épaule. Un appui bref seul
envoie la gâchette normalement. Fonction pure `oneHand(input, side, shiftHeld) → input`.

**A3. Macros.** Écran « Macros » : enregistrer (on appuie sur « Enregistrer » puis sur les boutons de la manette,
10 s max, minutage gardé), nommer, choisir le bouton déclencheur et le joueur. Jusqu'à 8 macros. Pendant la lecture,
le bouton déclencheur n'est pas envoyé au jeu ; les autres boutons réels restent actifs (fusion). Format texte
versionné, encodage / décodage et lecture (`MacroPlayer.at(ms) → buttons`) testés.

**A4. Zone morte et courbe par modèle.** Dans la carte Sticks, « Réglage pour ce modèle » réutilise les types de
calibration (par modèle, par appareil pour « Autre »). Sans réglage propre : le réglage global. Au passage, le
type de calibration des Joy-Con est mis en cache (aujourd'hui chaque évènement Joy-Con parcourt la liste des
appareils).

**A5. Détection de dérive.** Un stick lâché qui reste décentré (au-delà de la zone morte, plus de 2 s, sans bouton
appuyé) est signalé dans l'écran Tester et sur la carte de la manette, avec un bouton « Calibrer ».
Fonction pure `DriftDetector.feed(t, x, y, buttons) → Boolean`.

**A6. Gyroscope → caméra tactile.** Nouvel élément des dispositions tactiles : « caméra gyroscope » (une zone de
l'écran). Activé toujours ou en maintenant un bouton : un doigt virtuel posé dans la zone glisse selon la rotation de
la manette et se repose au centre quand il atteint le bord. Fonction pure `gyroDrag(state, gx, gy, sensibilité)`.
**Après** qu'Adam a testé les dispositions tactiles et la visée gyroscopique (encore jamais essayées).

### Lot B : côté appli
**B1. Bibliothèque « Mes jeux ».** Écran plein, ouvert depuis l'accueil : jeux installés (catégorie Jeu) et applis
qui ont un profil, en grille, parcourable à la manette. Un appui lance le jeu avec OmniPad démarré et son profil
(réutilise `GameLaunchActivity`). Tri : récemment joués d'abord (B2).

**B2. Temps de jeu.** Pendant qu'OmniPad tourne, le relevé de l'appli au premier plan (déjà fait toutes les 2 s pour
les profils) cumule le temps par appli et par type de manette. Carte « Temps de jeu » sur l'accueil : les 5 jeux de
la semaine, en barres. Fonction pure de cumul testée ; données locales seulement.

**B3. Raccourcis d'automatisation.** Actions publiques `com.omnipad.action.START`, `STOP`, `SET_TYPE` (extra
`type` = xbox / ps5 / switch) et `SET_PROFILE`, utilisables depuis Tasker ou Modes et routines. Page « Automatisation »
dans Réglages > À propos, avec les commandes à copier. Le démarrage automatique existant reste tel quel.

**B4. Partager une disposition.** Profils de boutons et dispositions tactiles : « Partager » (fichier .json par la
feuille de partage Android) et « Importer » (sélecteur de fichiers). Format versionné, testé. QR code : voir
la question en bas.

**B5. Batteries.** Notification « manette chargée » quand une manette passe à 100 %. Rappel le soir (21 h,
désactivé par défaut) si une manette est sous 30 %. Estimation de l'autonomie restante (« environ 3 h ») affichée
après 20 min de mesures. Fonction pure d'estimation testée.

### Lot C : dépend d'Android et de Samsung
| N° | Ajout | État |
|---|---|---|
| C1 | Bouton Capture / C / Partager → capture d'écran ; appui long → enregistrement vidéo | **Confirmé** : le shell déclenche une capture (`input keyevent 120`, testé sur le S25) ; `screenrecord` existe (3 min max par fichier, enchaîné) |
| C2 | Menu rapide sur appui long Home (batteries, type, tactile, turbo), manette pour naviguer | Faisable (autorisation d'affichage par-dessus) ; désactivé par défaut car Home est utilisé par les jeux |
| C3 | Piloter Android avec la manette | Android gère déjà la croix et A / B pour une manette virtuelle ; à vérifier avec une manette : il manque sans doute Home → accueil et le stick → défilement |
| C4 | Mise en veille des manettes oubliées (X min sans activité, désactivé par défaut) | Joy-Con 1 et manettes Bluetooth : déconnexion par le service HID (déjà utilisé pour la vibration Joy-Con 1) ; Joy-Con 2 : déconnexion BLE par l'appli ; **à essayer avec les manettes** |
| C5 | Barre lumineuse PS5 à la couleur du joueur, et ses LED de joueur au numéro du joueur | **Confirmé** : Android expose la lumière « indicator » (RGB) et les 5 LED « player-1…5 » de la DualSense (vu dans `dumpsys input` sur le S25) ; pilotage par LightsManager depuis l'appli, comme les LED Joy-Con 1 |
| C6 | Un type de manette par joueur | Faisable ; change les profils par appli, le widget Type, l'action Type de la notification, l'accueil et la restauration de la disposition : **plan à part, en dernier** |

## Ordre de réalisation
1. Lot A sans A6, et lot B (indépendants du matériel non testé).
2. Lot C1 à C5, avec Adam pour les essais sur manettes.
3. A6 après les tests des dispositions tactiles et de la visée gyroscopique.
4. C6 en dernier.

## Ce qui reste au constructeur
Mise en page des écrans et des cartes (dans le style actuel), noms internes, seuils exacts (dérive, autonomie)
tant que les tests les fixent.

## Hors périmètre
Gâchettes adaptatives, audio DualSense, release, Play Store.

## Question pour Adam
QR code pour partager une disposition : il faut une bibliothèque de plus et l'appareil photo pour scanner.
Proposition : fichier par la feuille de partage seulement, QR plus tard si besoin.
