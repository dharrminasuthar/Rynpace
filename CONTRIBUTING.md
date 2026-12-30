# Contributing to Rynpace

Thank you for helping improve **Rynpace**, a local-first Android fitness, nutrition, and recovery tracker built with 100% Jetpack Compose, Room, and DataStore.

## License & Contributor License Agreement (CLA)

Rynpace is licensed under the **GNU Affero General Public License v3.0 ([LICENSE](LICENSE))** with a **[Contributor License Agreement (CLA)](CLA.md)**. Before your pull request can be merged, please confirm in the PR checklist that you agree to `CLA.md`.

## Local Setup

1. **Toolchain**: Install **JDK 21**, **Git**, and the Android SDK with `platforms;android-37.1`, `build-tools;37.0.0`, and `platform-tools`.
2. **Zero-setup signing:** Gradle automatically generates a disposable gitignored `debug.keystore` on first build. To build an R8-optimized side-by-side Community APK with your own key, run `bash tools/setup_signing.sh community-keystore` and `./gradlew :app:assembleCommunity`.
3. **Verify build & fast checks**:
   ```bash
   bash tools/ci.sh quick
   bash gradlew :app:lintDebug
   ```
4. **Visual UI QA with Google Android CLI** (optional, recommended for UI changes):
   ```bash
   bash tools/android_cli_qa.sh previews
   ```
   Renders all 15 Compose `@Preview` QA suites (40 captures across Light/Dark, `360dp`, and `200%` font scale) to `app/build/qa-previews/`.

## Architecture Overview

| Layer | Location | Notes |
| --- | --- | --- |
| App shell, navigation & privacy lock | `app/src/main/java/app/rynpace/github/MainActivity.kt` | Package ID and Kotlin namespace are `app.rynpace.github` (Beta: `.beta`, Community: `.community`; see `docs/namespace-upgrade.md`). |
| Feature UI & ViewModels | `app/src/main/java/app/rynpace/github/ui/` | Pure Compose, constructor-DI MVVM, Material 3 + `RynpaceTheme`. |
| Local database | `app/src/main/java/app/rynpace/github/data/local/` | Room local database. Bump DB version, add a non-destructive migration, and commit exported schemas under `app/schemas/` on any schema change. |
| Preferences | `app/src/main/java/app/rynpace/github/data/preferences/` | Jetpack DataStore (`UserPreferencesRepository`). |
| Platform integrations | `app/src/main/java/app/rynpace/github/data/platform/` | Health Connect, encrypted backups, reminders, step sensor. |
| AI & Local MCP/REST Bridge | `app/src/main/java/app/rynpace/github/data/ai/` | Optional BYOK providers, Keystore-encrypted vault, explicit approval queue. |
| Verification & CI scripts | `tools/` | Python tooling tests (`python3 -m unittest discover -s tools`) and UI literal guard (`python3 tools/check_ui_literals.py`). |

## Testing & Synthetic Data Policy

- **Never include real personal health data, real progress photos, API keys, or keystores** in PRs, fixtures, screenshots, or issue reports. Use synthetic fictional entries only.
- Run at minimum:
  - `python3 tools/check_ui_literals.py`
  - `python3 -m unittest discover -s tools`
  - `bash tools/ci.sh quick` (and `bash tools/ci.sh regression` for broader changes)
- Keep all interactive touch targets `>= 48dp`, honor Light/Dark themes and `200%` font scaling, and preserve TalkBack content descriptions.
- Do not introduce new permissions in `AndroidManifest.xml` without updating `docs/privacy-and-release.md`, `PRIVACY.md`, and `tools/check_android_release.py`.

## Pull Request Process

1. Fork or create a focused branch off `main`.
2. Keep PRs scoped to a single feature, bugfix, or documentation improvement.
3. Fill out the PR template including verification output and CLA confirmation.
4. Follow the [Code of Conduct](CODE_OF_CONDUCT.md) in all interactions.
