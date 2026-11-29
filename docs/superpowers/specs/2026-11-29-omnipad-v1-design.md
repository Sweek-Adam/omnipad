# OmniPad v1.0 - Conception

Date : 2026-11-29 · Auteur du produit : Adam SOUIKI · Point de départ : OmniPad v0.9.0 (commit `fc1c406`)

## 1. Intention

Adam joue sur son Galaxy S25 Ultra (Android 17) à des **émulateurs**, des **jeux Android**, à **PS Remote Play**
et au **Xbox Cloud / Remote Play**, surtout **seul**, avec des Joy-Con (Switch 1 et 2) et potentiellement des
manettes Xbox / PlayStation / Stadia. OmniPad v0.9 fusionne déjà ces manettes en une manette virtuelle Xbox / PS5 /
Switch Pro et ajoute une souris. La v1.0 doit en faire une app de jeu complète : sensations (vibrations, gyroscope),
confort (tuile, démarrage auto, batterie, test, remappage), jeu à plusieurs, distribution (signature, mises à jour)
et version anglaise.

**Succès** : dans ses apps habituelles, une Joy-Con vibre quand le jeu vibre, le gyroscope fonctionne dans les
émulateurs qui le lisent, OmniPad se lance sans ouvrir l'app, et deux personnes peuvent jouer avec une seule paire
de Joy-Con sans manipulation compliquée.

## 2. Objectifs, non-objectifs, anti-objectifs

Objectifs (les 9 chantiers retenus) :

1. Vibrations transmises aux vraies manettes.
2. Gyroscope / accéléromètre : (A) capteurs Android sur la manette virtuelle, (B) serveur DSU (Cemuhook).
3. Tuile Réglages rapides + démarrage automatique.
4. Niveau de batterie des manettes.
5. Écran de test en direct.
6. Plusieurs joueurs : (A) un joueur par manette ou paire, (B) Joy-Con seule à l'horizontale. Doit être très simple
   à utiliser, que l'on soit « associés à 2 » ou en « manette unitaire ».
7. Remappage des boutons par profils choisis manuellement.
8. Vraie clé de signature + mises à jour dans l'app (jeton GitHub fourni par l'utilisateur).
9. Version anglaise (l'app suit la langue du téléphone).

Non-objectifs : bascule automatique du remappage selon le jeu ; reconnexion des Joy-Con 2 sans SYNC (impossible sous
Android) ; HD Rumble « haute définition » fidèle (une vibration simple d'intensité variable suffit) ; publication
Play Store ; transmettre le pavé tactile d'une vraie DualSense source.

Anti-objectifs (échec même si « ça marche ») :

- Régression du jeu solo actuel (latence, boutons, souris) pour ajouter le multijoueur.
- Un secret (mot de passe, jeton) embarqué dans l'APK ou commité dans le dépôt.
- Deux manettes virtuelles fusionnées par Android en une seule (voir §4).
- Un mode multijoueur qui oblige à passer par l'app pour une partie à 2 du quotidien.

## 3. Contraintes

- Android 13+ (minSdk 33), cible 37 ; testé sur Galaxy S25 Ultra, kernel 6.6 GKI (`CONFIG_HID_NINTENDO=y`,
  `CONFIG_HID_PLAYSTATION=y`, `CONFIG_INPUT_UINPUT=y`).
- Architecture existante conservée : service utilisateur **Shizuku** (uid shell) qui crée les périphériques
  `/dev/uinput` et lit/capture `/dev/input/event*` ; process de l'app pour le BLE Joy-Con 2, l'UI et le service au
  premier plan ; communication AIDL `IBridge`.
- Kotlin + Jetpack Compose (Material 3), JNI C (`app/src/main/cpp/bridge.c`), AGP 9.3 / Gradle 9.5.
- Méthode : skills superpowers (plan, TDD, revue, vérification avant de déclarer fini).
- Code tiers : le protocole Joy-Con 2 vient de la rétro-ingénierie communautaire ; aucun code GPL copié.
- Dépôt GitHub **privé** `Sweek-Adam/omnipad`.

## 4. Faits techniques établis (vérifiés)

- **Fusion des périphériques par Android** (AOSP `InputReader.cpp`, `isSubDevice`) : deux nœuds evdev forment un seul
  `InputDevice` s'ils ont même vendor, product, bus, version, uniqueId et location (= phys). Conséquences :
  - un nœud capteurs avec les mêmes identifiants et le même phys que la manette virtuelle sera rattaché à elle
    (c'est ainsi que hid-playstation expose le gyroscope d'une DualSense) ;
  - **chaque joueur doit avoir un phys unique** (`omnipad/p1`, `omnipad/p2`, …), sinon deux manettes PS5 virtuelles
    deviendraient une seule ;
  - le pavé tactile actuel (même vid/pid/version/phys) est déjà fusionné avec la manette : comportement voulu.
- Les `.kl` AOSP `Vendor_054c_Product_0ce6.kl` et `Vendor_057e_Product_2009.kl` contiennent des lignes
  `sensor 0x00 ACCELEROMETER X` … `sensor 0x05 GYROSCOPE Z` : Android sait exposer ces capteurs via
  `InputDevice.getSensorManager()`. Le nœud doit porter `INPUT_PROP_ACCELEROMETER` (EventHub le classe SENSOR).
- Le lecteur evdev ignore aujourd'hui nos propres nœuds via `phys == "omnipad/virtual"` : à remplacer par un préfixe.
- Joy-Con 2 (paquet de 63 octets, docs communautaires, non vérifié pour l'IMU) : accéléromètre int16×3 à 0x30
  (4096 = 1 g), gyroscope int16×3 à 0x36 (48000 = 360 °/s), tension batterie uint16 mV à 0x1F. Canaux de vibration
  par côté : L `289326cb-a471-485d-a8f4-240c14f18241`, R `fa19b0fb-cd1f-46a7-84a1-bbb09e00c149` (écriture sans
  réponse) ; commande de vibration « échantillon » `0A 91 01 02 00 04 00 00 <n> 00 00 00`.
- Joy-Con 1 (hid-nintendo) : un nœud « … IMU » séparé (accéléromètre/gyroscope) ; vibration via `EV_FF`/`FF_RUMBLE`
  sur le nœud manette ; batterie via `/sys/class/power_supply/…`.
- Le shell (Shizuku) est dans les groupes `input` et `uhid` : lecture/écriture `/dev/input/*`, `/dev/uinput`,
  `EVIOCGRAB` vérifiés sur le S25.

## 5. Approches retenues (choisies par Adam)

| Chantier | Options considérées | Choix |
|---|---|---|
| Gyroscope | A : capteurs Android sur la manette virtuelle · B : serveur DSU UDP | **A puis B** |
| Multijoueur | A : un joueur par paire/manette · B : Joy-Con seule horizontale | **A puis B**, très simple d'emploi |
| Mises à jour | A : jeton GitHub saisi dans l'app · B : connexion GitHub (device flow) · SSH (impossible : les assets de release ne sont servis qu'en HTTPS) | **A** ; sans jeton : bouton « Voir les releases » |
| Remappage | profils manuels · bascule auto par jeu | **profils manuels** (bascule auto hors périmètre) |

## 6. Conception par chantier

### 6.0 Fondations (préalable, choix de l'implémenteur validé ici)

- Introduire une abstraction de sortie (ex. interface `InputSink`) entre la logique (`VirtualPad`, fusion, souris) et
  `Native`, pour tester la logique en JVM sans appareil.
- Ajouter des tests unitaires JVM (JUnit) au module `app` ; aucun test n'existe aujourd'hui.
- phys par joueur `omnipad/p<N>` ; le lecteur ignore tout phys commençant par `omnipad/`.
- `uinputCreate` accepte la résolution des axes (nécessaire aux capteurs) et `EV_FF`.

### 6.1 Vibrations

- La manette virtuelle de chaque joueur déclare `EV_FF` + `FF_RUMBLE` (`ff_effects_max` ≥ 4) et traite les demandes
  uinput (`UI_FF_UPLOAD` / `UI_FF_ERASE`, puis événements `EV_FF` de lecture/arrêt) dans un thread natif.
- Chaque effet devient une intensité (fort/faible 0..65535, durée) appliquée aux **vraies manettes de ce joueur** :
  - Joy-Con 1 et manettes Xbox/PS réelles : ré-émission d'un effet `FF_RUMBLE` sur leur nœud evdev ;
  - Joy-Con 2 : écriture sur le canal de vibration du côté concerné (le format exact est à établir ; à défaut, la
    commande « échantillon » préréglée la plus proche).
- Option « Faire vibrer le téléphone si la manette ne peut pas » (désactivée par défaut).
- Réglage d'intensité globale (0-100 %) et interrupteur.

### 6.2 Gyroscope

- **A** : pour les profils PS5 et Switch Pro, un nœud uinput « Motion Sensors » par joueur, mêmes vid/pid/bus/
  version/phys que sa manette, `INPUT_PROP_ACCELEROMETER`, axes ABS_X..ABS_RZ (accél. X/Y/Z puis gyro X/Y/Z) avec les
  résolutions de hid-playstation (accél. 8192 par g, gyro 1024 par °/s), `MSC_TIMESTAMP`. Profil Xbox : pas de gyro
  (comme une vraie manette Xbox).
- Sources : Joy-Con 2 (paquet BLE), nœud IMU Joy-Con 1 (capturé lui aussi), nœud « Motion Sensors » d'une vraie
  DualSense. En paire, on prend la Joy-Con **droite** (comme la Switch) ; en Joy-Con seule horizontale, ses axes sont
  tournés de 90°.
- Calibrage : bouton « Recentrer le gyroscope » (manette posée à plat) qui mesure le biais au repos.
- **B** : serveur DSU (protocole Cemuhook, UDP `127.0.0.1:26760`, 4 emplacements = joueurs 1-4), interrupteur
  dédié, désactivé par défaut.

### 6.3 Tuile et démarrage automatique

- Tuile Réglages rapides « OmniPad » : démarre/arrête avec la dernière configuration ; état actif/inactif ; si
  Shizuku n'est pas prêt, ouvre l'app sur le guide.
- Démarrage auto (option) : quand une manette Bluetooth classique connue (Joy-Con 1, Xbox, PS, Stadia) se connecte,
  OmniPad démarre. Si Android interdit le lancement direct d'un service au premier plan depuis l'arrière-plan,
  afficher une notification « Manette détectée - Démarrer OmniPad » à toucher. Les Joy-Con 2 ne déclenchent pas le
  démarrage auto (elles ne se connectent qu'à OmniPad, en BLE).

### 6.4 Batterie

- Par manette source : pourcentage ou niveau. Joy-Con 2 : tension (0x1F) convertie en % (courbe Li-ion à
  établir) ; Joy-Con 1 et manettes réelles : `power_supply` sysfs.
- Affichage : panneau d'état, carte Joueurs, notification (« J1 : Joy-Con G 80 % · D 75 % »). Alerte une fois sous
  15 %.

### 6.5 Écran de test

- Écran dédié (accès depuis l'écran principal) montrant, par joueur, une manette dessinée : boutons qui
  s'allument, deux sticks (point dans un cercle), gâchettes (barres), croix, et si présents gyroscope (3 barres) et
  batterie. Données = ce que reçoit la manette virtuelle (sortie après remappage), rafraîchies ~30 fois/s.
- Bouton « Tester la vibration » par joueur.

### 6.6 Plusieurs joueurs

- Jusqu'à **4 joueurs**, chacun = une manette virtuelle (du profil choisi globalement) + capteurs + effets. La souris
  reste unique et partagée.
- **Attribution automatique**, dans l'ordre de connexion :
  - une manette complète (Xbox/PS/Stadia/autre) = un joueur ;
  - Joy-Con : une gauche et une droite connectées forment **une paire** = un joueur (mode par défaut, solo inchangé) ;
  - une Joy-Con restée seule devient une **manette unitaire horizontale** (B).
- **Gestes sur les manettes, comme sur Switch** (aucun passage par l'app nécessaire) :
  - deux Joy-Con séparées : appuyer **L (sur la gauche) + R (sur la droite)** en même temps → elles s'associent ;
  - une Joy-Con d'une paire ou seule : appuyer **SL + SR** en même temps → elle devient une manette unitaire
    horizontale (l'autre moitié devient unitaire aussi).
- **Carte « Joueurs » dans l'app** : liste J1..J4 avec la couleur de famille et les manettes de chacun, boutons
  « Séparer » (sur une paire) et « Associer » (deux Joy-Con unitaires), « Monter / Descendre » pour changer l'ordre
  des joueurs, rappel des gestes.
- **Voyants** : les Joy-Con affichent le numéro du joueur (Joy-Con 2 : commande LED ; Joy-Con 1 : LED hid-nintendo
  si écrivable, sinon ignoré).
- **Mode unitaire horizontal** : stick tourné de 90°, SL/SR = L/R, boutons de face réattribués à la position (la
  croix de la gauche devient A/B/X/Y), − ou + = Start, le bouton « maison » de la moitié = Home ; modificateur souris :
  maintenir −/+ comme sur une manette complète.
- Persistance : l'association choisie est retenue tant qu'OmniPad tourne ; au redémarrage, attribution automatique.

### 6.7 Remappage

- Profils nommés (ex. « Par défaut », « Mario Kart ») ; un profil actif, choisi dans l'app ou la notification.
- Un profil = table « bouton logique → bouton logique » (y compris « aucun »), appliquée à chaque source avant la
  fusion. Les sticks peuvent être échangés (gauche ↔ droite) et inversés (Y).
- Écran d'édition : liste des boutons ; toucher un bouton puis appuyer sur le bouton voulu de la manette (capture),
  ou choisir dans une liste. Bouton « Réinitialiser ».
- Stockage dans les préférences de l'app, transmis au service shell à chaque démarrage et à chaque modification.

### 6.8 Signature et mises à jour

- Clé de signature release générée une fois, **hors du dépôt** (keystore dans le dossier personnel, mots de passe
  dans `~/.gradle/gradle.properties`) ; le build release l'utilise si présente, sinon la clé debug. Adam doit
  sauvegarder ce fichier : sans lui, plus de mise à jour possible.
- Passage à la vraie clé : désinstaller une fois la version signée debug, réinstaller, réautoriser Shizuku (documenté
  dans les notes de release).
- Mises à jour : réglage « Jeton GitHub » (collé par l'utilisateur ; jeton *fine-grained*, dépôt `omnipad` seul,
  permission « Contents : lecture ») chiffré via Android Keystore. Avec jeton : vérification de
  `releases/latest` (au lancement, au plus une fois par jour, et bouton « Vérifier »), comparaison avec la version
  installée, téléchargement de l'asset APK, installation via `PackageInstaller` (permission
  `REQUEST_INSTALL_PACKAGES`, ajout de `INTERNET`). Sans jeton : bouton « Voir les releases » (navigateur).
- Guide pas à pas dans le manuel pour créer le jeton (bouton qui ouvre la page GitHub de création).

### 6.9 Version anglaise

- Toutes les chaînes visibles dans `res/values/strings.xml` (anglais, langue par défaut) et
  `res/values-fr/strings.xml` (français). L'app suit la langue du téléphone.
- Les messages produits par le service shell (journal d'état) sont traduits aussi (le shell reçoit la langue ou
  renvoie des codes que l'app traduit).
- README bilingue (FR puis EN).

## 7. Ordre de livraison

Fondations → Vibrations → Gyroscope A → Multijoueur A+B → Tuile/démarrage auto → Batterie → Écran de test →
Remappage → Gyroscope B (DSU) → Signature/mises à jour → Anglais. Chaque étape : tests JVM verts, build, installation
sur le S25 (en vérifiant qu'OmniPad ne tourne pas ou avec l'accord d'Adam), vérification sur matériel quand c'est
possible, commit et push. Release GitHub **v1.0.0** à la fin (pré-version si des points restent non testés).

## 8. Laissé à l'implémenteur

- Noms de classes, découpage des fichiers, format AIDL exact.
- Courbe tension → pourcentage des Joy-Con 2, valeurs de biais / filtrage du gyroscope.
- Format exact de vibration Joy-Con 2 (recherche + essais), en gardant le repli « échantillon ».
- Dessin de l'écran de test (lisible, couleurs de famille).

## 9. Vérification sur matériel

Disponible : Galaxy S25 Ultra + 2 Joy-Con 2 (Adam). Non disponible : Joy-Con 1, manettes Xbox/PS/Stadia, second
téléphone. Tout ce qui ne peut pas être vérifié est marqué « non testé » dans le README et les notes de release.
Le pilotage de l'écran du téléphone par adb ne se fait pas pendant qu'Adam l'utilise.

## 10. Décisions prises après relecture (choix de Claude, à vérifier par Adam)

1. **Joy-Con seule = demi-manette, jamais horizontale d'office.** Une Joy-Con dont la partenaire n'est pas (encore)
   connectée ou s'est déconnectée reste dans son joueur, en demi-manette (comportement actuel) : rien ne pivote en
   pleine partie, et les deux Joy-Con 2 qui se connectent à quelques secondes d'écart forment bien une paire. Le passage
   à l'horizontale est toujours explicite : geste SL+SR ou bouton dans l'app. L'app affiche alors « Joy-Con seule -
   maintenez SL+SR pour la passer à l'horizontale ».
   Une manette complète et des Joy-Con connectées ensemble deviennent deux joueurs ; un interrupteur « Tout sur le
   joueur 1 » (désactivé par défaut) restaure la fusion de la v0.9.
2. **Gestes = appuis maintenus, pas de conflit avec la souris.** SL ou SR seul reste un modificateur souris.
   Séparer : maintenir **SL+SR ensemble 1,5 s** sur une Joy-Con d'une paire (la souris peut s'activer pendant le
   maintien, sans gêne). Associer : sur deux Joy-Con horizontales, maintenir **L (gauche) + R (droite) ensemble 1 s**
   (ces boutons ne servent pas en mode horizontal, ils sont absorbés). Les voyants clignotent pour confirmer.
3. **Joy-Con 2 : au plus une gauche et une droite** (le matériel disponible). Le jeu à deux avec une paire de
   Joy-Con 2 passe par le mode horizontal. Plusieurs paires de Joy-Con 2 : hors périmètre v1 (refonte BLE non testable).
   Les Joy-Con 1 et manettes réelles ne sont pas limitées.
4. **Emplacements de joueurs stables.** La manette virtuelle J1 existe dès le démarrage (comme aujourd'hui) ; celle
   d'un joueur N est créée à sa première apparition puis conservée, inactive, jusqu'à l'arrêt d'OmniPad (les jeux ne
   perdent ni ne réordonnent les manettes en cours de partie). Si la manette de J1 se déconnecte, J2 reste J2.
   « Monter / Descendre » échange les manettes physiques entre emplacements sans recréer les manettes virtuelles.
   Voyants et emplacements DSU suivent le numéro d'emplacement.
