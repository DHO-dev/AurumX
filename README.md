# XauCore — Terminal fondamental IA pour le scalping XAUUSD

Application Android (Kotlin + Jetpack Compose + Material 3) dédiée exclusivement à l'analyse fondamentale en temps réel du marché de l'or (**XAUUSD**) :

- Collecte continue de flux d'actualités financières fiables, cotation de référence (`GC=F`) et calendrier économique filtré XAUUSD.
- Analyse fondamentale structurée par IA via l'API **Gemini** (`gemini-4-hydrogen` avec repli automatique sur `gemini-3.8-flash` puis `gemini-3.5-flash-lite`) : résumé court, biais (`HAUSSIER`, `BAISSIER`, `NEUTRE`), conviction, raison économique, horizon scalping et facteurs macroéconomiques.
- Transparence totale : état de chaque source affiché en temps réel, aucune donnée de marché inventée, et avertissement permanent qu'il s'agit d'une aide à l'analyse (pas d'un conseil financier).

## Configurer votre clé API Gemini (sans expiration)

XauCore appelle directement l'API Gemini avec votre propre clé — il n'y a **aucun jeton Firebase App Check susceptible d'expirer**.

1. Créez gratuitement une clé API sur **Google AI Studio** : [aistudio.google.com/apikey](https://aistudio.google.com/apikey).
2. Ouvrez XauCore sur votre téléphone, allez dans l'onglet **Sources**, collez votre clé dans **Clé API Gemini** et appuyez sur **Enregistrer & Analyser**.

### Option avancée (Secret GitHub `GEMINI_API_KEY`)
Vous pouvez aussi enregistrer votre clé dans GitHub (**Settings > Secrets and variables > Actions > New repository secret** -> `GEMINI_API_KEY`) pour qu'elle soit intégrée lors de la compilation CI.  
> **Attention sécurité** : si vous compilez l'APK avec un secret `GEMINI_API_KEY` intégré, ne partagez jamais cet APK publiquement (la saisie dans l'onglet **Sources** de l'app évite d'embarquer la clé dans l'APK).

## Compiler l'APK sur GitHub Actions

Le workflow `.github/workflows/build.yml` se lance automatiquement à chaque `push` sur `main`/`master` (ou manuellement depuis **Actions > Build Android APK > Run workflow**) et génère :
- `XauCore-release-apk` (recommandé pour installation sur votre téléphone)
- `XauCore-debug-apk`

Pour conserver la même clé de signature entre vos mises à jour Release, configurez optionnellement `RELEASE_KEYSTORE_BASE64`, `STORE_PASSWORD` et `KEY_PASSWORD` dans les secrets GitHub.
