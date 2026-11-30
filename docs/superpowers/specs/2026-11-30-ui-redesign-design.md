# OmniPad - nouvelle interface (conception courte)

Date : 2026-11-30 · Demande d'Adam : interface « hyper moderne, user friendly, ultra pro » (références : Spotify,
PlayStation, Instagram ; il aime les couleurs, les formes, la simplicité, les animations, la clarté).
Maquette validée : `docs/design/mockup/*.dc.html` (Accueil, Manettes, Réglages, Types de manettes, Configurer
Shizuku, Icônes) et https://claude.ai/artifact/Er8q6H5yHPNjLWfQpz3yEE.

## Choix d'Adam
- Ambiance **sombre** toujours.
- Couleur principale **Material You** (couleurs du fond d'écran ; repli bleu #B0C6FF avant Android 12).
- **3 onglets en bas** : Accueil, Manettes, Réglages.
- Couleurs des familles de manettes en **accent discret** (pastille, liseré, icône), plus de cartes teintées.
- **Icônes originales** par manette (pas de logos de marques) : Joy-Con gauche / droite / associées, Joy-Con 2
  (badge « 2 »), compatibles (pointillés + étoile), compatibles 2, DualSense, Xbox, autre.
- Pastilles : Switch 1 = plein #EF5560, Switch 2 = anneau #FF7A9A, compatible = pointillés ; PlayStation #4C8DFF,
  Xbox #5FD17F, Stadia #FF9F4A, autres #B39B8E.
- **Parcours Shizuku** pas à pas (barre de progression, étape en cours ouverte, étapes faites cochées), affiché au
  premier lancement tant que Shizuku n'est pas prêt, et depuis Réglages.
- **État Shizuku** sur l'accueil : vert « prêt », orange « N étapes restantes », rouge « arrêté », avec bannière
  et accès direct à l'étape qui manque.

## Règles
- Aucune fonction perdue : tout ce qui existe reste accessible (au plus deux touches depuis un onglet).
- Textes en ressources fr + en ; tests de garde verts ; pas de « — ».
- Finitions : coins 20-28 dp, animations courtes (fondu / glissement entre écrans, apparition des listes),
  retours haptiques sur les actions principales, cibles tactiles ≥ 48 dp, contrastes lisibles.
