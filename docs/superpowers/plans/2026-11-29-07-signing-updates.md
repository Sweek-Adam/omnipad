# Signature et mises à jour - Plan d'implémentation

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Signer les builds release avec une vraie clé (hors dépôt) et permettre de vérifier, télécharger et installer une nouvelle version depuis l'app grâce à un jeton GitHub saisi par l'utilisateur.

**Architecture:** Keystore généré une fois dans le dossier personnel, mots de passe dans `~/.gradle/gradle.properties`, lus par Gradle s'ils existent. Côté app : fonctions pures (comparaison de versions, choix de l'asset) testées en JVM ; `TokenStore` (AES-GCM avec une clé Android Keystore) ; `UpdateChecker` (API GitHub, `HttpURLConnection`) ; installation via `PackageInstaller`.

**Tech Stack:** Gradle signing, Kotlin, Android Keystore, PackageInstaller, JUnit 4.

**Spec:** `docs/superpowers/specs/2026-11-29-omnipad-v1-design.md` (§6.8)

## Global Constraints

- Aucun secret dans le dépôt ni dans l'APK : keystore `~/.android/omnipad-release.jks`, propriétés `OMNIPAD_STORE_FILE`, `OMNIPAD_STORE_PASSWORD`, `OMNIPAD_KEY_ALIAS`, `OMNIPAD_KEY_PASSWORD` dans `~/.gradle/gradle.properties`. Sans elles, la release reste signée avec la clé debug.
- Dépôt `Sweek-Adam/omnipad` privé ; jeton *fine-grained*, ce dépôt seul, « Contents : read-only ». Le jeton n'est jamais journalisé.
- Les releases sont des pré-versions : utiliser `GET /repos/Sweek-Adam/omnipad/releases?per_page=10` (pas `/latest`, qui les ignore) et prendre la première non brouillon.
- Téléchargement de l'asset : `GET /repos/.../releases/assets/{id}` avec `Accept: application/octet-stream`, redirections désactivées ; la redirection (URL pré-signée) est suivie **sans** l'en-tête `Authorization`.
- Vérification automatique au plus une fois par jour au lancement de l'app ; bouton « Vérifier ».
- Permissions ajoutées : `INTERNET`, `REQUEST_INSTALL_PACKAGES`.
- Sans jeton : bouton « Voir les releases » (navigateur).

## Review Focus

1. Tag avec « v » ou suffixe (« v1.0.0 », « 1.0.0-beta ») → comparaison correcte (tests `VersionTest.prefixAndSuffix`).
2. Release sans APK → message « Aucun APK dans cette version », pas de crash (test `AssetTest.noApk_isNull`).
3. Jeton invalide ou expiré (401/403/404) → message clair « Jeton refusé par GitHub », proposition de le remplacer (code : statut HTTP traité).
4. Pas de réseau → message, aucune boucle de réessai (code).
5. Signature différente de l'app installée → message expliquant de désinstaller une fois (code : statut `STATUS_FAILURE_CONFLICT` / `INCOMPATIBLE`).

---

### Task 1: Clé de signature

**Files:** Modify `app/build.gradle.kts` (bloc `signingConfigs { create("release") { … } }` alimenté par les propriétés si présentes) · hors dépôt : génération du keystore (`keytool -genkeypair -v -keystore ~/.android/omnipad-release.jks -alias omnipad -keyalg RSA -keysize 4096 -validity 36500 -dname "CN=Adam SOUIKI, O=OmniPad"`) avec mots de passe aléatoires écrits dans `~/.gradle/gradle.properties` (droits 600).
- [ ] `./gradlew assembleRelease` puis `apksigner verify --print-certs` → certificat « CN=Adam SOUIKI » (et non « Android Debug ») ; `git status` ne montre aucun fichier de clé ; commit `build: release signing from local properties`.

### Task 2: Logique pure de mise à jour

**Files:** Create `update/Versions.kt` · Test `VersionTest.kt`, `AssetTest.kt`

**Interfaces:**
- Produces: `fun parseVersion(tag: String): List<Int>` (« v1.2.3-beta » → [1,2,3]) ; `fun isNewer(remoteTag: String, installed: String): Boolean` ; `data class ReleaseAsset(val id: Long, val name: String, val size: Long)` ; `fun pickApk(assets: List<ReleaseAsset>): ReleaseAsset?` (nom finissant par `.apk`, préférence pour « OmniPad »).
- [ ] Tests : `newerPatch`, `sameIsNotNewer`, `olderIsNotNewer`, `prefixAndSuffix`, `shorterVersion` (« 1.1 » > « 1.0.9 »), `pickApk_prefersOmniPad`, `noApk_isNull`. RED → GREEN ; commit `feat: update version logic`.

### Task 3: Jeton, vérification, téléchargement, installation

**Files:** Create `update/TokenStore.kt` (AES/GCM/NoPadding, clé `AndroidKeyStore` alias `omnipad_github_token`, IV + chiffré en Base64 dans les préférences ; `save`, `load`, `clear`), `update/UpdateChecker.kt` (`suspend fun latest(token): Result<RemoteRelease>` avec `data class RemoteRelease(val tag: String, val asset: ReleaseAsset?)` ; `suspend fun download(token, asset, dest: File, progress: (Int) -> Unit)` ; erreurs typées : `TokenRejected`, `Network`, `NoApk`), `update/Installer.kt` (session `PackageInstaller`, résultat via `PendingIntent` vers un `BroadcastReceiver` interne qui gère `STATUS_PENDING_USER_ACTION` et affiche les erreurs) · Modify manifest (permissions, receiver non exporté)
- [ ] Build ; commit `feat: GitHub update check, download and install`.

### Task 4: Carte « Mises à jour » et guide du jeton

**Files:** Modify `MainActivity.kt` (carte repliable « 8. Mises à jour » : version installée, champ « Jeton GitHub » masqué avec « Enregistrer » / « Supprimer », bouton « Vérifier », état « À jour » / « Version x.y.z disponible - Installer » avec progression, sans jeton « Voir les releases » ; vérification quotidienne au lancement), `ui/Guide.kt` (section « Mises à jour automatiques » : étapes numérotées pour créer le jeton, bouton qui ouvre `https://github.com/settings/personal-access-tokens/new`), README (section signature : sauvegarder la clé ; passage de la clé debug à la vraie clé = désinstaller une fois puis réautoriser Shizuku)
- [ ] Build ; installer si possible ; commit `feat(ui): updates card and token guide` ; push.
