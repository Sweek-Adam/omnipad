# OmniPad - Onglet « Émulateurs » (conception)

Date : 2026-12-01 · Demande d'Adam : préparer la configuration des manettes des émulateurs pour chaque joueur, et
lister / installer les émulateurs depuis OmniPad. Recherche détaillée (sources, chemins, formats) :
`docs/superpowers/specs/2026-12-01-emulateurs-recherche.md`.

## Pourquoi
Sur un autre téléphone, Adam a passé du temps à régler les manettes de chaque joueur dans un émulateur. Le but :
le jour où on décide de jouer à plusieurs, chacun prend une manette et l'émulateur est déjà prêt, J2 étant bien J2.
Succès = zéro passage par les menus de manettes de l'émulateur pour une partie à 2, 3 ou 4.

## Objectifs
1. Un 4e onglet « Émulateurs » dans la barre du bas (Accueil, Manettes, **Émulateurs**, Réglages).
2. Catalogue d'émulateurs reconnus, en deux parties **Gratuits** / **Payants**, installés ou non.
3. **Préparer les manettes** : OmniPad écrit, pour un émulateur installé, la liaison de chaque joueur connecté
   (J1…Jk dans l'ordre OmniPad, celui des cartes joueurs) vers la bonne manette virtuelle.
4. **Mise à jour automatique** (choix d'Adam) : quand les joueurs changent (un joueur rejoint, part, change de type),
   les émulateurs déjà préparés une fois sont réécrits tout seuls, sans geste.
5. **Installation depuis OmniPad** des émulateurs gratuits qui publient un APK officiel : confirmation OmniPad
   (nom, source, taille), téléchargement, **vérification de la signature** contre celle de l'éditeur officiel, puis
   fenêtre d'installation d'Android. Payants et émulateurs sans APK officiel : bouton qui ouvre leur page Play Store.

## Non-objectifs
- Pas de jeux (ROM), de BIOS ni de clés : ni téléchargement, ni lien.
- Pas de configuration des réglages d'émulateur autres que les manettes (graphismes, chemins, etc.).
- Pas de nouveau moteur de manette virtuelle (uhid, identifiant unique par joueur) : approche B écartée.
- Pas de mise à jour des émulateurs installés (seulement la première installation).

## Anti-objectifs (échec même si « ça marche »)
- OmniPad **tue un émulateur en cours de partie** (perte de progression). Jamais de force-stop automatique sur un
  émulateur dont le processus tourne ; seul un geste explicite d'Adam (« Préparer » avec confirmation) le permet.
- OmniPad **écrase les réglages perso** d'Adam dans l'émulateur : seules les clés de manettes sont touchées, le reste
  du fichier est conservé octet pour octet ; une sauvegarde de l'original permet « Restaurer ».
- Installer un APK **qui n'est pas celui de l'éditeur** : refus net si la signature ne correspond pas.
- Changer quoi que ce soit pour qui n'ouvre pas l'onglet : rien n'est écrit tant qu'un émulateur n'a pas été
  préparé une première fois à la main.

## Contraintes
- Textes en ressources en / fr / ar (NoHardcodedTextTest, StringsParityTest, ShellTextTest, RtlTest), pas de « — ».
- Écriture des fichiers par le service shell (Shizuku, uid 2000) : il écrit dans `/sdcard/Android/data/<pkg>/`
  (vérifié sur le S25, Android 17), pas dans `/data/data/<pkg>/`. Les émulateurs à réglages privés ne sont pas
  configurables.
- Aucune nouvelle autorisation Android : `REQUEST_INSTALL_PACKAGES` et `INTERNET` existent déjà (mise à jour
  d'OmniPad, `update/Installer.kt`).
- Préparer exige qu'OmniPad tourne (les manettes virtuelles doivent exister pour lire leurs numéros).
- Les clés « préparé » restent hors de `SettingsSpec` (sauvegarde) : voir Comportement.
- Pas de hausse de version, de release ni de fusion dans `main` sans demande d'Adam.

## Approches (choix d'Adam : A)
- **A. Relire les vrais numéros au moment d'écrire (retenue).** Juste avant d'écrire, le shell lit `dumpsys input`
  et retrouve, pour chaque manette virtuelle de J1…Jk, son numéro de contrôleur, son descriptor et son rang dans la
  liste des manettes (vraies manettes comprises, même « grabbées »). La mise à jour automatique corrige quand ces
  valeurs changent. Pour RetroArch, qui attribue les ports au premier événement, OmniPad fait émettre un événement
  par manette virtuelle dans l'ordre J1→Jk au lancement. Aucun changement du moteur de manettes.
- **B. Identifiant unique par joueur (uhid + `uniq`).** Numéros stables pour toujours, mais refonte du cœur testé et
  autorisation Samsung non garantie. Écartée.
- **C. Ordre de connexion seul.** Casse dès qu'une vraie manette se connecte au milieu, c'est la galère d'origine.
  Écartée.

## Catalogue (version 1)
Catalogue embarqué dans l'appli (liste Kotlin), mis à jour avec les versions d'OmniPad.

| Émulateur | Consoles | J. max | Prix | Rôle dans OmniPad | Installation |
|---|---|---|---|---|---|
| RetroArch | NES, SNES, N64, PS1, Mega Drive… | 16 | gratuit | **Préparer** | APK officiel (buildbot libretro) |
| Dolphin | GameCube, Wii | 4 | gratuit | **Préparer** | APK officiel (dolphin-emu.org) |
| Flycast | Dreamcast | 4 | gratuit | **Préparer** | APK officiel (GitHub) |
| Eden | Switch | 8 | gratuit | **Préparer** (après relevé d'un vrai fichier) | APK officiel (dépôt Eden) |
| ARMSX2 | PS2 | 2 | gratuit | rien à préparer (premier appui = J1) | APK officiel (GitHub) |
| Lemuroid | anciennes consoles | 4 | gratuit | rien à préparer | APK officiel (GitHub) |
| MAME4droid 2024 | arcade | 4 | gratuit | rien à préparer | APK officiel (GitHub) |
| PPSSPP | PSP | 1 | gratuit | 1 joueur | APK officiel (ppsspp.org) |
| Azahar | 3DS | 1 | gratuit | 1 joueur | APK officiel (GitHub) |
| DraStic | DS | 1 | payant | 1 joueur | Play Store |
| My Boy! | GBA | 1 | payant | 1 joueur | Play Store |

Écartés (recherche) : NetherSX2 / AetherSX2 (figés, fermés), Mupen64Plus FZ (abandonné, réglages privés), yuzu,
Sudachi, Skyline, Citra MMJ, Lime3DS, Dolphin MMJR (morts), DuckStation, Redream, ePSXe, Winlator (configuration
non confirmée), Citron (non confirmé, peut rejoindre Eden plus tard).

Paquets reconnus : un émulateur est « installé » si l'un de ses paquets connus l'est (ex. RetroArch :
`com.retroarch`, `com.retroarch.aarch64`, `com.retroarch.ra32`).

## L'onglet
```
Émulateurs
J1 Joy-Con 2 · J2 PS5 · J3 Xbox          (joueurs connectés, ou « Démarrez OmniPad »)
GRATUITS
 [icône] RetroArch   NES, SNES, N64…  16 j.
   ✓ Prêt pour 3 joueurs                  | ⚠ À préparer | Rien à préparer | 1 joueur
   [ Préparer les manettes ]  [ Restaurer ]
 [icône] Flycast     Dreamcast  4 j.
   [ Installer ]                          (non installé)
PAYANTS
 [icône] DraStic     DS  1 j.
   [ Play Store ↗ ]
```
- Installés d'abord dans chaque partie, puis non installés ; ordre du tableau ci-dessus sinon.
- Icône : celle de l'appli si installée, sinon une icône de console dessinée (pas de logo de marque).
- « Préparer » : si le processus de l'émulateur tourne, une confirmation « Fermer Dolphin pour préparer les
  manettes ? » puis `am force-stop`. Sinon écrit directement. Résultat affiché sur la carte.
- « Restaurer » (*décision du concepteur*) : remet **seulement les clés de manettes** à leur valeur d'avant la
  première préparation (lues dans la sauvegarde ; clé absente de la sauvegarde = clé retirée), le reste du fichier
  actuel est gardé ; désactive la mise à jour automatique pour cet émulateur.

## Comportement
**Préparer (par émulateur configurable)** : lire l'état réel des manettes (`dumpsys input`), construire la liaison
J1…Jk (k ≤ maximum de l'émulateur), sauvegarder l'original une seule fois (`<fichier>.omnipad-backup` à côté), réécrire
seulement les clés de manettes, mémoriser « préparé » + la signature de l'état (types et numéros) dans des préférences
**propres à l'appareil, hors sauvegarde OmniPad** (*décision du concepteur*) : une sauvegarde restaurée sur un autre
téléphone n'y écrit rien tant qu'on n'a pas appuyé sur « Préparer ».
- **RetroArch** : `input_playerN_joypad_index` = port attendu ; le port Android étant attribué au premier événement,
  OmniPad émet un événement neutre par manette virtuelle dans l'ordre J1→Jk quand RetroArch passe au premier plan
  (relevé de l'appli au premier plan déjà fait toutes les 2 s) ; l'autoconfig de RetroArch gère les boutons.
- **Dolphin** : `GCPadNew.ini` `[GCPadN]` `Device = Android/<controllerNumber>/<nom>` + toutes les liaisons (Dolphin
  ne fait pas de mapping automatique sur Android), et `SIDeviceN` dans `Dolphin.ini` pour activer le port ; Wii
  (`WiimoteNew.ini`) : manette classique, même principe.
- **Flycast** : `emu.cfg` `[input] maple_<descriptor> = <port>`.
- **Eden** : `config.ini`, liaisons `engine:android,guid:…,port:<rang>` ; activé seulement quand le format est
  relevé sur un vrai fichier ; sinon la carte affiche « bientôt ».
- Disposition des boutons : les liaisons écrites sont la correspondance standard de la manette émulée (A Xbox → A,
  Croix PS5 → A…). Le réglage « Boutons selon l'étiquette Nintendo » agit déjà sur la manette virtuelle elle-même
  (`BridgeConfig.nintendoLayout`) : ne pas l'appliquer une deuxième fois dans les liaisons.
- Ports en trop (*décision du concepteur*) : seuls les ports J1…Jk sont branchés, k = min(joueurs, maximum de
  l'émulateur). Un port qui était branché par OmniPad et n'a plus de joueur est débranché (Dolphin `SIDevice` à
  « aucun », entrée `maple_` retirée, index RetroArch effacé). « Prêt pour k joueurs » compte ces ports.
- Réglages par jeu / par core (*décision du concepteur*) : RetroArch, les fichiers `config/<core>/*.cfg` qui
  redéfinissent `input_playerN_joypad_index` sont réécrits avec les mêmes valeurs (même format, même règle de clés) ;
  Dolphin, un réglage de manette propre à un jeu n'est pas modifié, la carte signale « Certains jeux ont leurs propres
  réglages de manettes ».
- Dolphin, GameCube et Wii (*décision du concepteur*) : la GameCube est préparée à chaque fois ; la Wii seulement si
  l'interrupteur « Préparer aussi la Wii » de la carte Dolphin est activé (désactivé par défaut, pour ne pas toucher
  aux vraies Wiimote éventuelles) : Wiimote émulée tenue à l'horizontale, liaisons au choix du constructeur.

**Mise à jour automatique** : à chaque changement de l'état des manettes virtuelles (joueur en plus / en moins, type
changé, manettes recréées), pour chaque émulateur préparé : si son processus ne tourne pas, réécrire tout de suite ;
s'il tourne (même en arrière-plan), marquer « À refaire » et réécrire dès que le processus s'arrête. Jamais de
force-stop automatique. Arrêter OmniPad n'est pas un changement de joueurs (*décision du concepteur*) : les fichiers
restent tels quels, rien ne surveille quand le service shell est arrêté ; l'état est comparé au prochain démarrage.

**Installer** : confirmation OmniPad (nom, source, taille si connue) → téléchargement dans le cache avec progression →
lecture du certificat de l'APK (`getPackageArchiveInfo`, `GET_SIGNING_CERTIFICATES`) comparé au SHA-256 épinglé dans
le catalogue → si différent : fichier supprimé, message « Signature inattendue, installation annulée » → sinon session
`PackageInstaller` pour ce paquet (fenêtre Android). Si une version du Play Store est déjà installée : « Installé ».
Version téléchargée : la dernière publiée (API des versions GitHub pour les dépôts GitHub, adresse fixe sinon).

## Ce qui reste au constructeur
- Relever les vrais fichiers (installer chaque émulateur sur le S25 par adb, lancer une fois, lire le fichier par
  le shell) avant d'écrire chaque format ; confirmer les points marqués « non confirmé » dans la recherche.
- Les SHA-256 des certificats officiels (extraits des APK officiels avec `apksigner`), les adresses exactes.
- La forme de l'événement neutre pour RetroArch, tant qu'il assigne le port sans appuyer sur un bouton en jeu.
- Mise en page des cartes (style actuel), noms internes ; logique pure (lecture de `dumpsys input`, écriture des
  clés dans un fichier ini/cfg sans toucher au reste, construction des liaisons) testée en TDD.

## Questions ouvertes
Aucune pour Adam à ce stade.
