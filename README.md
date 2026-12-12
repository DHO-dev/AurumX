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

### 1. APK Release (`AurumX-release-apk`) — À installer sur téléphone physique
Ce build utilise **reCAPTCHA App Check** (`RecaptchaAppCheckProviderFactory`) et fonctionne directement sur votre téléphone physique.
Le workflow génère automatiquement `AurumX-release-apk` (avec un keystore de test temporaire si aucun secret de signature n'est configuré).

Pour conserver une clé de signature fixe entre les mises à jour (ou publier sur Google Play), configurez ces 3 secrets sur GitHub (**Settings > Secrets and variables > Actions**) :
1. Créez votre keystore localement (une seule fois) :
   ```bash
   keytool -genkeypair -v -keystore my-upload-key.jks -alias upload -keyalg RSA -keysize 2048 -validity 10000
   ```
2. Encodez le fichier en Base64 (`base64 -w 0 my-upload-key.jks`).
3. Ajoutez les secrets : `RELEASE_KEYSTORE_BASE64`, `STORE_PASSWORD`, `KEY_PASSWORD`.

### 2. APK Debug (`AurumX-debug-apk`)
Réservé au débogage dans l'émulateur AI Studio (sur un téléphone physique, l'APK Debug renverra `Firebase App Check token is invalid`).
