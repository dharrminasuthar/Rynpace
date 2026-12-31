<div align="center">

<img src="docs/play-store/assets/icon-512x512.png" alt="Rynpace App Icon" width="112" />

# Rynpace

**Open-source, local-first Android & iOS fitness, strength training, nutrition, and recovery tracker.**  
No accounts. No subscriptions. No ads. Your encrypted health data stays on your device.

[![GitHub Stars](https://img.shields.io/github/stars/dharrminasuthar/Rynpace?style=flat-square&logo=github&color=11131A)](https://github.com/dharrminasuthar/Rynpace/stargazers)
[![Latest Release](https://img.shields.io/github/v/release/dharrminasuthar/Rynpace?style=flat-square&color=D80860&label=Release)](https://github.com/dharrminasuthar/Rynpace/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/dharrminasuthar/Rynpace/total?style=flat-square&color=0EA5E9)](https://github.com/dharrminasuthar/Rynpace/releases)
[![Website](https://img.shields.io/badge/Website-rynpace.pages.dev-D80860?style=flat-square)](https://rynpace.pages.dev)
[![Android](https://img.shields.io/badge/Android-10%E2%80%9317%20(API%2029%E2%80%9337)-3DDC84?style=flat-square&logo=android&logoColor=white)](#how-to-install-on-android-android-10-or-newer)
[![iOS](https://img.shields.io/badge/iOS-17%2B-000000?style=flat-square&logo=apple&logoColor=white)](#how-to-install-on-ios-iphone--ipad--ios-17-or-newer)
[![License](https://img.shields.io/badge/License-AGPL--3.0%20%2B%20CLA-blue?style=flat-square)](LICENSE)
[![Buy Me a Coffee](https://img.shields.io/badge/Support-Buy%20Me%20a%20Coffee-FFDD00?style=flat-square&logo=buy-me-a-coffee&logoColor=black)](https://buymeacoffee.com/Rynpace)

<br />

[![Download for Android](https://img.shields.io/badge/Download_for_Android-v1.2.0_APK-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/dharrminasuthar/Rynpace/releases/download/v1.2.0/Rynpace-1.2.0-v2.apk)
&nbsp;
[![Download for iOS](https://img.shields.io/badge/Download_for_iOS-v1.2.0_IPA-11131A?style=for-the-badge&logo=apple&logoColor=white)](https://github.com/dharrminasuthar/Rynpace/releases/download/v1.2.0/Rynpace-iOS-1.2.0-v2-unsigned.ipa)

<br />

[Website](https://rynpace.pages.dev) · [All Release Assets](https://github.com/dharrminasuthar/Rynpace/releases/latest) · [Discussions](https://github.com/dharrminasuthar/Rynpace/discussions) · [iOS Install Guide](docs/ios-release-process.md) · [Privacy Policy](https://rynpace.pages.dev/privacy) · [Obtainium Config](https://rynpace.pages.dev/obtainium.json) · [Donate](https://buymeacoffee.com/Rynpace)

</div>

---

## Why Rynpace?

Most fitness and nutrition apps force you to split your routine across two or three separate apps, paywall barcode scanning and micronutrients behind a $10–$30/month subscription, and upload your body metrics to third-party servers.

| Capability | Rynpace | Typical Commercial Fitness & Food Apps |
| --- | :---: | :---: |
| **Price & Subscriptions** | Free & Open Source (`AGPL-3.0`) | $10–$30 / month paywall |
| **Barcode Scanner & Label OCR** | Free, unlimited + 30-day offline cache | Paywalled or ad-gated |
| **Macros + 24 Micros + 9 EAAs** | Included (NIH DRI + Leucine MPS & BCAAs) | Paid tier or macros-only |
| **Strength + Cardio + 682 Exercises** | Built in with anatomy guides & rest timer | Separate gym app required |
| **Account / Cloud Lock-In** | Zero account required · 100% local-first | Mandatory account + cloud sync |
| **Privacy & Telemetry** | Zero ads, zero analytics, AES-256 backups | Ad trackers & data brokerage |

**Rynpace** brings strength training, high-accuracy nutrition logging, recovery insights, and household meal planning into one fast native app for **Android and iOS** that works **100% offline** out of the box. Every network feature — barcode food lookups, Health Connect / Apple Health sync, exercise clip downloads, and optional BYOK AI coaching — is opt-in and off until you choose to enable it.

---

## Screenshots

| Today Dashboard (Dark) | Train Hub & Weekly Split | Muscle Anatomy & Recovery | Active Workout Set Editor |
| :---: | :---: | :---: | :---: |
| ![Today Dashboard](docs/play-store/assets/screens/01-today-dark.png) | ![Train Hub](docs/play-store/assets/screens/02-train-dark.png) | ![Muscle Anatomy](docs/play-store/assets/screens/03-anatomy-3d.png) | ![Workout Set Editor](docs/play-store/assets/screens/04-workout-editor.png) |

| Fuel Diary (Light) | Stats & Progress Trends | Family & Household Plans | Privacy Lock & Vault |
| :---: | :---: | :---: | :---: |
| ![Fuel Diary](docs/play-store/assets/screens/05-fuel-light.png) | ![Stats & Trends](docs/play-store/assets/screens/06-stats-light.png) | ![Family Plans](docs/play-store/assets/screens/07-family-dark.png) | ![Privacy Lock](docs/play-store/assets/screens/08-privacy-lock.png) |

*All screenshots above are captured directly from Rynpace using fictional sample records.*

---

## Features

### 1. Today Hub, Home Widget & Smart Nudges
- **Unified Daily Rings:** Track calories, protein, movement/steps, hydration, and sleep at a glance without digging through sub-menus.
- **Readiness & Recovery Context:** Combines sleep duration, recent training load, and resting heart rate trends to help you gauge daily readiness.
- **Home Screen Widget:** Glanceable Android summary widget with 1-tap `+250 mL` water logging, live calories & protein progress, today's scheduled workout routine, and direct launch shortcuts.
- **Quiet-Hours Smart Nudges:** Optional evening protein-gap, hydration-pace, and scheduled workout nudges that respect your quiet hours and neutral lock-screen privacy copy.

### 2. Strength Training, Cardio & 682-Exercise Library (Android + iOS)
- **Active Workout Logger & Lock-Screen Rest Timer:** Log sets, reps, load, RPE, supersets, drop/warmup/failure set tags, and automatic PR celebrations with a live lock-screen countdown notification (`+30s` / `Skip` actions on Android + background rest alerts on iPhone), barbell plate calculator, Mobility routine player, and 1RM progression.
- **Cardio & HIIT Conditioning:** Dedicated Run, Cycle, Row, Walk, and HIIT interval logging with live pace and calorie calculations.
- **682-Exercise Library & Interactive Anatomy Guides:** Search all 682 exercises by muscle group, equipment, and difficulty offline on both Android and iOS, paired with interactive 360° muscle anatomy and form cues.

### 3. Fuel, 24 Micronutrients, 9 Essential Amino Acids & Scanner
- **Complete Macro, Micro & Amino Tracking:** Track calories, protein, carbs, fats, fiber, sugar, sodium, **24 personalized micronutrients (NIH DRI)**, and **9 essential amino acids (with Leucine MPS & BCAA tracking)** across Breakfast, Lunch, Dinner, and Snacks — with `ml` liquid logging and 1-tap frequent foods.
- **Accurate Barcode Scanner & On-Device Label OCR:** GTIN-validated camera barcode scanner with [Open Food Facts](https://world.openfoodfacts.org/) + USDA lookup, 30-day offline food cache, on-device ML Kit Nutrition Facts label OCR, custom recipes, intermittent fasting timer, and grocery lists.

### 4. Adaptive TDEE, Progress Analytics & Migration Importers
- **Offline Adaptive TDEE & Macro Coaching:** Compares smoothed trend weight against daily calorie intake to estimate real maintenance expenditure and recommend Cut, Maintain, or Lean Bulk calorie and macro targets — 100% offline with zero AI key required.
- **Scale vs. Trend Weight & Strength History:** Smoothed weight charts, per-exercise estimated 1RM progression, DOTS/Wilks classification, body measurements, and private on-device progress photos.
- **One-Tap Migration Importers & Portability:** Import existing history from **Strong, Hevy, FitNotes, MyFitnessPal, and Cronometer CSV** exports, and export clean CSV or JSON snapshots anytime.

### 5. Family & Household Sharing (Offline-Friendly)
- Create household meal plans, shared nutrition goals, and collaborative grocery lists.
- Share updates locally via **Family Packs** without creating a cloud account.

### 6. Optional Health Connect & Apple Health Sync
- Supports Android Health Connect (least-privilege read/write split with Garmin, Samsung Health, Fitbit, Oura, and Google Fit deduplication) and Apple HealthKit on iPhone.

### 7. Optional BYOK AI Coach & Local MCP Bridge (Android + iOS)
- Connect your own API key (Gemini 2.5, OpenAI, Anthropic Claude, OpenRouter, or a local Ollama / OpenAI-compatible server) for live-streaming coaching, encrypted chat history, live camera meal logging, multi-turn external MCP tool support, and an approval-gated local MCP/REST bridge.
- Completely optional and off by default — every core workout, nutrition, Adaptive TDEE, analytics, and backup feature works 100% offline without it.

### 8. Privacy-First Architecture, Encrypted Backups & Local Wi-Fi Sync
- **Zero Accounts & Zero Telemetry:** No analytics SDKs, no crash uploaders, no ad networks, and no login wall.
- **PIN-Paired Local Wi-Fi Sync (Android ↔ iPhone):** Transfer your diary directly between Android and iPhone over your home Wi-Fi using a one-time 6-digit pairing PIN (auto-expiring, strictly restricted to private local network IPs, zero cloud servers).
- **Encrypted Backups & Biometric Privacy Lock:** Protect the app with PIN, Face ID, or biometric lock, and save password-encrypted AES-256-GCM local backups (**Settings → Backup & Restore**).
- **Hardware-Backed Credential Vault:** Optional API keys and bridge tokens are encrypted in Android Keystore / iOS Keychain, and every AI/MCP write proposal requires explicit on-screen approval.

See [PRIVACY.md](PRIVACY.md) and [SECURITY.md](SECURITY.md) for full details.

---

## Installation (Android & iOS)

Rynpace `v1.2.0` is available for **both Android and iOS** on [GitHub Releases](https://github.com/dharrminasuthar/Rynpace/releases/latest):

[![Download for Android](https://img.shields.io/badge/Download_for_Android-Rynpace_1.2.0_APK-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/dharrminasuthar/Rynpace/releases/download/v1.2.0/Rynpace-1.2.0-v2.apk)
&nbsp;
[![Download for iOS](https://img.shields.io/badge/Download_for_iOS-Rynpace_1.2.0_IPA-11131A?style=for-the-badge&logo=apple&logoColor=white)](https://github.com/dharrminasuthar/Rynpace/releases/download/v1.2.0/Rynpace-iOS-1.2.0-v2-unsigned.ipa)

---

### How to Install on Android (Android 10 or newer)

#### Method A: Direct APK Install (Fastest)
1. Tap **[Download for Android (`Rynpace-1.2.0-v2.apk`)](https://github.com/dharrminasuthar/Rynpace/releases/download/v1.2.0/Rynpace-1.2.0-v2.apk)** on your phone.
2. Open the downloaded `.apk` file from your browser downloads or **Files** app.
3. If Android asks for permission to install from your browser/Files app, tap **Settings → Allow from this source**, then go back.
4. Tap **Install**, then **Open** — no account or login required.
5. *(Optional)* Verify the file checksum before installing:
   ```bash
   sha256sum -c SHA256SUMS.txt
   ```

#### Method B: Automatic Updates via Obtainium (Recommended)
Keep Rynpace updated automatically whenever a new version is released:
1. Install [Obtainium](https://obtainium.imranr.dev/) on your Android phone.
2. Open Obtainium → tap **Add App** (or tap the one-tap import link on [rynpace.pages.dev](https://rynpace.pages.dev/#install)).
3. Paste `https://github.com/dharrminasuthar/Rynpace` (or import `https://rynpace.pages.dev/obtainium.json`).
4. Tap **Add → Install**. Obtainium will notify you and install future signed updates automatically.

#### Method C: Google Play
Rynpace (`app.rynpace.fitness`) is currently in Google Play Closed Testing ahead of public Play Store launch.

---

### How to Install on iOS (iPhone / iPad — iOS 17 or newer)

Because Rynpace is distributed directly on GitHub rather than the Apple App Store, install the `.ipa` using a free sideloader (**AltStore**, **SideStore**, or **Sideloadly**) with any free personal Apple ID:

#### Method A: Sideloadly (Easiest using a Windows PC or Mac)
1. Download **[`Rynpace-iOS-1.2.0-v2-unsigned.ipa`](https://github.com/dharrminasuthar/Rynpace/releases/download/v1.2.0/Rynpace-iOS-1.2.0-v2-unsigned.ipa)** to your computer.
2. Install and open [Sideloadly](https://sideloadly.io/) and connect your iPhone with a USB cable (tap **Trust This Computer** on your iPhone).
3. Drag `Rynpace-iOS-1.2.0-v2-unsigned.ipa` into Sideloadly, enter your Apple ID, and click **Start**.
4. On your iPhone, go to **Settings → General → VPN & Device Management**, tap your Apple ID profile, and tap **Trust**.
5. Open **Rynpace** from your Home Screen.

#### Method B: AltStore / SideStore (On-Device Auto-Refresh)
1. Set up [AltStore](https://altstore.io/) or [SideStore](https://sidestore.io/) on your iPhone.
2. Download **[`Rynpace-iOS-1.2.0-v2-unsigned.ipa`](https://github.com/dharrminasuthar/Rynpace/releases/download/v1.2.0/Rynpace-iOS-1.2.0-v2-unsigned.ipa)** in Safari on your iPhone.
3. Open **AltStore** or **SideStore** → **My Apps** → tap **`+`** (top left) → select `Rynpace-iOS-1.2.0-v2-unsigned.ipa`.
4. Wait a few seconds for signing to finish, then launch **Rynpace** from your Home Screen.

> *(Optional)* Verify the iOS download checksum with `sha256sum -c SHA256SUMS-iOS.txt`. See [`docs/ios-release-process.md`](docs/ios-release-process.md) for Xcode local build and TestFlight instructions.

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
| **Debug** | `app.rynpace.fitness` | `./gradlew :app:assembleDebug` | Local Android development and debugging (auto-signed with local debug key) |
| **Beta** | `app.rynpace.fitness.beta` | `./gradlew :app:assembleBeta` | Side-by-side testing alongside an existing Rynpace install |
| **Community (R8 Release)** | `app.rynpace.fitness.community` | `./gradlew :app:assembleCommunity` | Optimized release build for self-hosters; uses your own `keystore.properties` or falls back to debug signing |
| **Official Release** | `app.rynpace.fitness` | `./gradlew :app:assembleRelease :app:bundleRelease` | Production signed Android APK/AAB built with your release keystore |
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
