<div align="center">

<img src="docs/play-store/assets/icon-512x512.png" alt="Rynpace App Icon" width="112" />

# Rynpace

**Offline-first Android & iOS fitness, strength training, nutrition, and recovery tracker.**  
No accounts. No subscriptions. No tracking. Built in 100% Kotlin from a single codebase.

[![Website](https://img.shields.io/badge/Website-rynpace.pages.dev-D80860?style=flat-square)](https://rynpace.pages.dev)
[![Release](https://img.shields.io/badge/Release-v1.0.0-11131A?style=flat-square)](https://github.com/dharrminasuthar/Rynpace/releases/latest)
[![Android](https://img.shields.io/badge/Android-10%E2%80%9317%20(API%2029%E2%80%9337)-3DDC84?style=flat-square&logo=android&logoColor=white)](#option-1-android--direct-signed-apk-github-releases)
[![iOS](https://img.shields.io/badge/iOS-17%2B%20(Compose%20Multiplatform)-000000?style=flat-square&logo=apple&logoColor=white)](#option-4-ios--unsigned-ipa-altstore--sidestore--sideloadly)
[![License](https://img.shields.io/badge/License-AGPL--3.0%20%2B%20CLA-blue?style=flat-square)](LICENSE)
[![Buy Me a Coffee](https://img.shields.io/badge/Support-Buy%20Me%20a%20Coffee-FFDD00?style=flat-square&logo=buy-me-a-coffee&logoColor=black)](https://buymeacoffee.com/Rynpace)

<br />

[![Download for Android](https://img.shields.io/badge/Download_for_Android-v1.0.0_APK-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/dharrminasuthar/Rynpace/releases/download/v1.0.0/Rynpace-1.0.0-v1.apk)
&nbsp;
[![Download for iOS](https://img.shields.io/badge/Download_for_iOS-v1.0.0_IPA-11131A?style=for-the-badge&logo=apple&logoColor=white)](https://github.com/dharrminasuthar/Rynpace/releases/download/v1.0.0/Rynpace-iOS-1.0.0-v1-unsigned.ipa)

<br />

[Website](https://rynpace.pages.dev) · [All Release Assets](https://github.com/dharrminasuthar/Rynpace/releases/latest) · [iOS Install Guide](docs/ios-release-process.md) · [Privacy Policy](https://rynpace.pages.dev/privacy) · [Obtainium Config](https://rynpace.pages.dev/obtainium.json) · [Donate](https://buymeacoffee.com/Rynpace)

</div>

---

## Why Rynpace?

Most fitness and nutrition apps force you to split your routine across two or three separate apps, lock basic logs behind a monthly subscription, and sync your body metrics to third-party servers.

**Rynpace** brings strength training, meal and macro tracking, recovery insights, and household meal planning into one fast, native Kotlin Multiplatform + Compose app for **Android and iOS** that works **100% offline** out of the box. Every network integration — barcode food lookups, Health Connect / Apple Health sync, on-demand exercise clip downloads, and optional BYOK AI coaching — is opt-in and off until you choose to enable it.

---

## Screenshots

| Today Dashboard (Dark) | Train Hub & Weekly Split | Muscle Anatomy & Recovery | Active Workout Set Editor |
| :---: | :---: | :---: | :---: |
| ![Today Dashboard](docs/play-store/assets/screens/01-today-dark.png) | ![Train Hub](docs/play-store/assets/screens/02-train-dark.png) | ![Muscle Anatomy](docs/play-store/assets/screens/03-anatomy-3d.png) | ![Workout Set Editor](docs/play-store/assets/screens/04-workout-editor.png) |

| Fuel Diary (Light) | Stats & Progress Trends | Family & Household Plans | Privacy Lock & Vault |
| :---: | :---: | :---: | :---: |
| ![Fuel Diary](docs/play-store/assets/screens/05-fuel-light.png) | ![Stats & Trends](docs/play-store/assets/screens/06-stats-light.png) | ![Family Plans](docs/play-store/assets/screens/07-family-dark.png) | ![Privacy Lock](docs/play-store/assets/screens/08-privacy-lock.png) |

*All screenshots above are captured directly from Rynpace `v1.0.0` using fictional sample records.*

---

## Features

### 1. Today Hub & Daily Readiness
- **Unified Daily Rings:** Track calories, protein, movement/steps, hydration, and sleep at a glance without digging through sub-menus.
- **Readiness & Recovery Context:** Combines sleep duration, recent training load, and resting heart rate trends to help you gauge daily readiness.
- **Quick-Log & Daily Check-Ins:** Fast entry for water, weight, quick calories, habits, supplements, mobility, and pain/soreness notes.
- **Home Screen Widget:** Glanceable daily summary widget with direct deep-links into logging.

### 2. Strength Training & 682-Exercise Library
- **Active Workout Logger:** Log sets, reps, load, RPE, supersets, warm-up ramps, and cardio sessions with an integrated rest timer, barbell plate calculator, and automatic 1RM / progressive overload suggestions.
- **Weekly Split & Plan Builder:** Build custom workout templates and weekly schedules, or generate a starter training and nutrition split during onboarding.
- **682-Exercise Catalog & Interactive Form Guides:** Browse exercises by muscle group, equipment, and movement pattern with an on-device interactive anatomy viewer and muscle recovery heatmaps. **49 core gym staples are bundled offline** inside the APK, and the remaining exercises stream on demand (~150 KB each) and cache locally in app storage.

### 3. Fuel, Nutrition & Food Quality
- **Meal-by-Meal Diary:** Track calories, protein, carbs, fats, fiber, sugar, sodium, and key micronutrients across configurable meal slots.
- **Barcode Scanner & Food Search:** Fast CameraX + ML Kit barcode scanner with optional [Open Food Facts](https://world.openfoodfacts.org/) product lookup, plus offline whole-food search, custom foods, favorites, and multi-ingredient recipes.
- **Food Quality & Macro Insights:** Automatic food quality scoring, macro gap suggestions, intermittent fasting timer, hydration tracker, and reusable grocery lists.

### 4. Progress Analytics & Body Tracking
- **Scale vs. Trend Weight:** Smoothed weight trends alongside adaptive expenditure (TDEE) estimates so normal daily water fluctuations don't throw off your targets.
- **Strength, Cardio & Body History:** Track personal records, volume per muscle group, waist/body measurements, and private on-device progress photos.
- **Full Data Portability:** Export clean CSV history anytime — no lock-in.

### 5. Family & Household Sharing (Offline-Friendly)
- Create household meal plans, shared nutrition goals, and collaborative grocery lists.
- Share updates locally via **Family Packs** without creating a cloud account.

### 6. Optional Health Connect Sync
- Supports Android 14+ native Health Connect permissions (and the Health Connect app on Android 10–13).
- Uses a least-privilege permission split: requests read permissions (`STEPS`, `SLEEP`, `HEART_RATE`, `RESTING_HEART_RATE`, `WEIGHT`) on connect, and only requests write permissions (`STEPS`, `WEIGHT`) if you explicitly trigger an export.
- Built-in source deduplication supports Garmin Connect, Samsung Health, Fitbit, Oura Ring, Google Fit, or Rynpace-only mode.

### 7. Optional AI Coach & Local MCP Bridge *(Work in Progress)*
> **Note on AI Coach:** Rynpace includes an optional bring-your-own-key (BYOK) AI Coach and local MCP/REST bridge in **Settings** if you want to connect your own model provider (OpenAI, Gemini, Anthropic, or a local Ollama endpoint) or external desktop tools. **I am actively working on the AI Coach to make it faster, smarter, and more polished.** It is completely optional and disabled by default — every core workout, nutrition, analytics, and backup feature works 100% offline without it.

### 8. Privacy-First Architecture & Security
- **Zero Accounts & Zero Telemetry:** No analytics SDKs, no crash uploaders, no ad networks, and no login wall.
- **Local-Only Storage:** All health records live in app-private Room and DataStore storage with `android:allowBackup="false"` and explicit cloud/transfer exclusion rules so private records never leave your phone unexpectedly.
- **Encrypted Backups & Privacy Lock:** Protect the app with PIN or biometric lock, and move your diary to a new phone using password-encrypted AES-GCM backup files (**Settings → Backup & Restore**).
- **Hardware-Backed Credential Vault:** Any optional API keys or bridge tokens are encrypted using Android Keystore. All external/agent write requests require explicit on-screen approval.

See [PRIVACY.md](PRIVACY.md) and [SECURITY.md](SECURITY.md) for full details.

---

## Installation (Android & iOS)

Rynpace `v1.0.0` ships for **both Android and iOS** from a single Kotlin codebase:

[![Download for Android](https://img.shields.io/badge/Download_for_Android-Rynpace_1.0.0_APK-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/dharrminasuthar/Rynpace/releases/download/v1.0.0/Rynpace-1.0.0-v1.apk)
&nbsp;
[![Download for iOS](https://img.shields.io/badge/Download_for_iOS-Rynpace_1.0.0_IPA-11131A?style=for-the-badge&logo=apple&logoColor=white)](https://github.com/dharrminasuthar/Rynpace/releases/download/v1.0.0/Rynpace-iOS-1.0.0-v1-unsigned.ipa)

### Option 1: Android — Direct Signed APK (GitHub Releases)
1. Download `Rynpace-1.0.0-v1.apk` and `SHA256SUMS.txt` from [GitHub Releases](https://github.com/dharrminasuthar/Rynpace/releases/latest).
2. *(Optional)* Verify the download checksum:
   ```bash
   sha256sum -c SHA256SUMS.txt
   ```
3. Install the APK on any phone running **Android 10 (API 29) or newer**.

### Option 2: Android — Automatic Updates via Obtainium
Keep Rynpace updated directly from GitHub Releases without an app store:
- Import the pre-configured feed URL in [Obtainium](https://obtainium.imranr.dev/):
  ```text
  https://rynpace.pages.dev/obtainium.json
  ```

### Option 3: Android — Google Play
Play Store Internal Testing and public listing preparation live under [`docs/play-store-listing.md`](docs/play-store-listing.md) and [`docs/first-play-submission.md`](docs/first-play-submission.md).

### Option 4: iOS — Unsigned IPA (AltStore / SideStore / Sideloadly)
1. Download `Rynpace-iOS-1.0.0-v1-unsigned.ipa` and `SHA256SUMS-iOS.txt` from [GitHub Releases](https://github.com/dharrminasuthar/Rynpace/releases/latest).
2. *(Optional)* Verify the checksum:
   ```bash
   sha256sum -c SHA256SUMS-iOS.txt
   ```
3. Sideload onto any iPhone running **iOS 17 or newer** with [AltStore](https://altstore.io/), [SideStore](https://sidestore.io/), or [Sideloadly](https://sideloadly.io/) using a free personal Apple ID — or build locally with Xcode 16+ and XcodeGen.
4. See [`docs/ios-release-process.md`](docs/ios-release-process.md) for step-by-step iOS install, Xcode build, and TestFlight instructions.

---

## Build From Source

No private keys, cloud accounts, or API keys are required to compile and run Rynpace locally.

### Prerequisites
- **JDK 21** (`JAVA_HOME` configured)
- **Android SDK** with Platform `37.1`, Build Tools `37.0.0`, and `platform-tools`
- **Git** and **Bash** (the checked-in Gradle wrapper uses Gradle `9.9.4`)
- *(Optional for iOS)* **macOS 15+**, **Xcode 16+**, and **XcodeGen** (`brew install xcodegen`)

```bash
export ANDROID_HOME="/path/to/Android/Sdk"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"
sdkmanager "platforms;android-37.1" "build-tools;37.0.0" "platform-tools"
```

### Build Variants

| Variant | Application ID | Command | Purpose |
| --- | --- | --- | --- |
| **Debug** | `app.rynpace.github` | `./gradlew :app:assembleDebug` | Local Android development and debugging (auto-signed with local debug key) |
| **Beta** | `app.rynpace.github.beta` | `./gradlew :app:assembleBeta` | Side-by-side testing alongside an existing Rynpace install |
| **Community (R8 Release)** | `app.rynpace.github.community` | `./gradlew :app:assembleCommunity` | Optimized release build for self-hosters; uses your own `keystore.properties` or falls back to debug signing |
| **Official Release** | `app.rynpace.github` | `./gradlew :app:assembleRelease :app:bundleRelease` | Production signed Android APK/AAB built with your release keystore |
| **iOS Framework & App** | `app.rynpace.ios` | `./gradlew :shared-ui:linkDebugFrameworkIosSimulatorArm64` | Builds the Compose Multiplatform iOS framework consumed by `iosApp/` |

To generate your own personal signing keystore for `community` builds:

```bash
bash tools/setup_signing.sh community-keystore
./gradlew :app:assembleCommunity
adb install -r app/build/outputs/apk/community/app-community.apk
```

See [docs/release-process.md](docs/release-process.md) and [docs/ios-release-process.md](docs/ios-release-process.md) for the full Android & iOS release runbooks.

---

## Running Tests & Quality Checks

Rynpace includes an extensive JVM/Robolectric unit & Compose UI test suite, KMP common & iOS Simulator tests, Android Lint, instrumented device tests, and static UI/release verification scripts:

```bash
# Shared Kotlin Multiplatform engine, persistence & 3D math tests
./gradlew :shared:jvmTest

# Fast Android smoke suite + Python tooling & UI quality guards
bash tools/ci.sh quick

# Full JVM/Robolectric regression test suite
bash tools/ci.sh regression

# Android Lint (0 errors, 0 unused resources)
./gradlew :app:lintDebug

# Static UI, literal, and Python tooling checks
python3 tools/check_ui_literals.py
python3 tools/check_ui_quality.py
python3 -m unittest discover -s tools
```

### Companion Website (`website/`)
The marketing site and Privacy Policy hosted at [rynpace.pages.dev](https://rynpace.pages.dev) are built with **Astro** in [`website/`](website/):

```bash
cd website
npm ci
npm run dev    # local preview
npm run build  # static build into website/dist/
```

---

## Tech Stack & Project Layout

- **Single-Language Multiplatform Core:** 100% Kotlin across Android and iOS using **Kotlin Multiplatform (`:shared`)** and **Compose Multiplatform (`:shared-ui`)** with Material 3 (Forged Titanium Dark / Forged Chalk Light + WCAG AA contrast)
- **Persistence & Security:** Room + DataStore + Android Keystore on Android; sandboxed `NSFileManager` JSON store + Face ID / Touch ID (`LocalAuthentication`) + iOS Keychain on iOS
- **Native Device Bridges:** CameraX + ML Kit / `AVFoundation` barcode scanning with Open Food Facts lookup, OpenGL ES 3 + Skiko/Metal interactive 3D anatomy viewer, Health Connect & Apple HealthKit sync
- **Architecture:** Constructor-injected MVVM (`ViewModel` + `StateFlow`) with zero third-party analytics or tracking SDKs

```text
├── app/                     # Android application (Kotlin, Compose, Room, Health Connect, unit & device tests)
├── shared/                  # Kotlin Multiplatform core (progression, meal parser, diary store, 3D math, bridge contracts)
├── shared-ui/               # Compose Multiplatform 5-tab UI + interactive 360° anatomy viewport (Android & iOS)
├── iosApp/                  # Thin iOS host (XcodeGen project, SwiftUI container, Apple SDK bridge)
├── docs/                    # Android & iOS release runbooks, licensing inventory, Play Store listing & assets
├── tools/                   # CI runners, signing setup, APK/release/UI quality verification scripts
├── website/                 # Astro static website & Privacy Policy (hosted on Cloudflare Pages)
├── CLA.md                   # Contributor License Agreement
├── CONTRIBUTING.md          # Contribution guidelines & local verification checklist
├── LICENSE                  # GNU AGPL-3.0 full license text
├── PRIVACY.md               # Complete offline-first Privacy Policy
└── SECURITY.md              # Security model & vulnerability reporting policy
```

---

## Support Rynpace

Rynpace is built to stay free, offline-first, ad-free, and subscription-free. If the app helps your training or nutrition routine and you'd like to support ongoing development, donations are greatly appreciated:

[![Buy Me a Coffee](https://img.shields.io/badge/Buy%20Me%20a%20Coffee-buymeacoffee.com%2FRynpace-FFDD00?style=for-the-badge&logo=buy-me-a-coffee&logoColor=black)](https://buymeacoffee.com/Rynpace)

---

## Contributing & Licensing

- **License:** Rynpace is open source under the **GNU Affero General Public License v3.0 (`AGPL-3.0`)** — see [LICENSE](LICENSE).
- **Contributor License Agreement:** External contributions require signing the [CLA](CLA.md) so the project can remain sustainably maintained and officially distributed on app stores. See [CONTRIBUTING.md](CONTRIBUTING.md) before opening a pull request.
- **Third-Party Assets:** Bundled exercise rigs, clips, and equipment meshes are MIT-licensed and documented in [docs/licensing-inventory.md](docs/licensing-inventory.md).
