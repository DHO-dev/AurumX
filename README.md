# AurumX — Terminal fondamental IA pour le scalping XAUUSD

Application Android (Kotlin + Jetpack Compose + Material 3) dédiée exclusivement à l'analyse fondamentale en temps réel du marché de l'or (**XAUUSD**) :

- Collecte continue de flux d'actualités financières fiables, cotation de référence (`GC=F`) et calendrier économique filtré XAUUSD.
- Analyse fondamentale structurée par IA via **Firebase AI Logic** (`gemini-4-hydrogen` avec repli automatique sur `gemini-3.5-flash-lite`) : résumé court, biais (`HAUSSIER`, `BAISSIER`, `NEUTRE`), conviction, raison économique, horizon scalping et facteurs macroéconomiques.
- Transparence totale : état de chaque source affiché en temps réel, aucune donnée de marché inventée, et avertissement permanent qu'il s'agit d'une aide à l'analyse (pas d'un conseil financier).

## Configuration requise sur GitHub

Lors d'un envoi vers GitHub depuis AI Studio, `app/google-services.json` peut être omis automatiquement.

- **Méthode recommandée (via Secret GitHub)** : ouvrez `app/google-services.json` dans AI Studio, copiez son contenu, puis sur GitHub allez dans **Settings > Secrets and variables > Actions > New repository secret** et créez le secret **`GOOGLE_SERVICES_JSON`**.
- **Alternative** : ajoutez directement le fichier `app/google-services.json` (contenant le client `com.aistudio.xauscalp.vkmzqp`) dans votre dépôt GitHub s'il est privé.

Vérifiez aussi la présence de :
- `app/src/main/res/values/firebase_applet_config.xml` (clé reCAPTCHA App Check pour les builds Release)
- `.github/workflows/build.yml`

## Compiler l'APK sur GitHub Actions

Le workflow `.github/workflows/build.yml` se lance automatiquement à chaque `push` sur `main`/`master` (ou manuellement depuis l'onglet **Actions** > **Build Android APK** > **Run workflow**).

### 1. APK Debug (`AurumX-debug-apk`)
Généré automatiquement sans configuration supplémentaire.  
*(Note : pour les appels IA sur un téléphone physique en dehors de l'émulateur AI Studio, utilisez l'APK Release ci-dessous afin que Firebase App Check valide la session via reCAPTCHA.)*

### 2. APK Release signé (`AurumX-release-apk`) — Recommandé pour téléphone physique
Dans `app/build.gradle.kts`, la configuration Release attend l'alias `upload`. Pour activer la compilation Release sur GitHub :

1. Créez votre keystore localement (une seule fois) :
   ```bash
   keytool -genkeypair -v -keystore my-upload-key.jks -alias upload -keyalg RSA -keysize 2048 -validity 10000
   ```
2. Encodez le fichier en Base64 :
   - macOS / Linux : `base64 -w 0 my-upload-key.jks` (ou `base64 -i my-upload-key.jks`)
   - Windows PowerShell : `[Convert]::ToBase64String([IO.File]::ReadAllBytes("my-upload-key.jks"))`
3. Dans votre dépôt GitHub, allez dans **Settings > Secrets and variables > Actions** et ajoutez ces 3 secrets :
   - `RELEASE_KEYSTORE_BASE64` : la chaîne Base64 du fichier `.jks`
   - `STORE_PASSWORD` : le mot de passe du keystore
   - `KEY_PASSWORD` : le mot de passe de la clé `upload`
4. Relancez le workflow **Build Android APK** puis téléchargez l'artefact **`AurumX-release-apk`**.
