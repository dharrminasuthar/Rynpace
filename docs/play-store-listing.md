# Rynpace Google Play Store Listing & Launch Kit

Prepared covering **Rynpace 1.0.0 (`versionCode 1`)** on Android 10+ (`minSdk 29`, `targetSdk 37`). All claims below are reconciled against the shipped codebase and [PRIVACY.md](../PRIVACY.md).

---

## 1. Store Metadata Copy

- **App Title (30 chars max):** `Rynpace: Fitness & Fuel` *(23 chars)*
- **Short Description (80 chars max):** `Offline-first workouts, 682 exercise guides, macros, sleep & recovery. No login.` *(80 chars)*
- **Category:** Health & Fitness
- **Tags:** Fitness, Workout Tracker, Calorie Counter, Macro Tracker, Offline, Privacy

### Full Description (Play Store)

> **Track workouts, meals, macros, sleep, and recovery — completely on your phone.**
>
> Rynpace is a fast, privacy-first Android fitness and nutrition companion built 100% with Jetpack Compose. Start tracking immediately with **no account, no mandatory cloud sync, no ads, and no subscriptions**.
>
> **Strength, Cardio & 682-Exercise Library**
> - Log strength workouts with warm-up ramps, supersets, RPE guidance, plate calculator, rest timers, PR badges, and a built-in gym stopwatch.
> - Browse **682 exercises** with interactive anatomy form guides, primary/secondary muscle role breakdowns, common form-mistake comparisons, and 49 core staples bundled offline out of the box.
> - Build reusable weekly training splits and log outdoor cardio or HIIT interval sessions offline.
>
> **Fuel Diary, Barcode & Food Quality**
> - Fast daily food diary across Breakfast, Lunch, Dinner, and Snacks with one-tap meal copy, favorites, custom recipes, and weekly meal planning.
> - On-device ML Kit barcode scanning with Open Food Facts lookup, food processing & nutrient-density indicators, and full offline manual entry.
> - Optional Training Day Fuel boost and customizable dietary alerts (allergens, sodium, added sugar).
>
> **Today Readiness, Recovery & Accessible Charts**
> - Unified Today dashboard with daily activity rings, macro progress, hydration quick-log, sleep, resting heart rate, and readiness check-ins.
> - WCAG AA Light & Dark themes tested at 200% font scale with selectable TalkBack-friendly trend chips.
> - Private on-device progress photo vault protected by an optional salted PBKDF2 PIN + biometric Privacy Lock.
> - Shareable **Family Packs** for household meal plans and grocery checklists — exported explicitly by you.
>
> **Optional Integrations — Always Your Choice**
> - **Health Connect (optional):** Read steps, sleep, heart rate, resting heart rate, and weight from Garmin Connect, Samsung Health, Fitbit, Oura Ring, or Google Fit with source deduplication. Export steps or weight only when you request it.
> - **AI Coach & Local Bridge (optional):** Bring your own API key, local Ollama server, or manually hand off a reviewed prompt to ChatGPT, Claude, or Gemini. Every suggested log requires your explicit approval before saving.
> - **Encrypted Local Backups:** Export password-protected AES-GCM backups anytime before switching phones.
>
> *Wellness disclaimer: Rynpace is for general fitness and nutrition self-tracking only. It is not a medical device and does not diagnose, treat, cure, or prevent any disease.*

### Release Notes ("What's New" — v1.0.0)

> - **682-Exercise Library & Form Guides:** Interactive anatomy guides with primary/secondary muscle roles, form-check comparisons, and 49 offline-bundled gym staples.
> - **4-Step Guided Onboarding & Android 14+ Health Connect:** One-screen optional setup for Camera, Activity Recognition, Notifications, and Health Connect wearable sync.
> - **Fuel & Food Quality Upgrades:** Faster barcode scanning, food quality & macro density insights, and custom meal/split planning.
> - **Refined Design & Accessibility:** Equal-spaced 5-tab navigation dock, unified Today activity rings, WCAG AA Light/Dark contrast, and 200% large-text workout set inputs.

---

## 2. Synthetic Phone Screenshot Storyboard (8 Play Store Captures)

All screenshots are rendered directly from the real `v1.0.0` Jetpack Compose screens using **Google Android CLI** (`android preview render`) with **100% synthetic/fictional data** and saved under [`docs/play-store/assets/screens/`](play-store/assets/screens/):

| # | Screen | Asset File | Caption Overlay / Highlight |
| :---: | --- | --- | --- |
| 1 | **Today Dashboard (Dark)** | `01-today-dark.png` | Unified daily activity rings, steps, water, macros, sleep, and readiness |
| 2 | **Train Hub & Split Schedule** | `02-train-dark.png` | Weekly split schedule, Push Day quick-start, and 682-exercise library |
| 3 | **Muscle Anatomy & Recovery** | `03-anatomy-3d.png` | On-device front & back muscle activation and recovery heatmaps |
| 4 | **Active Workout Set Editor** | `04-workout-editor.png` | Supersets, warm-up ramps, rest timer, and 200%-font-safe set rows |
| 5 | **Fuel Diary (Light Mode)** | `05-fuel-light.png` | Macro balance, food quality insights, barcode scan, and meal-slot cards |
| 6 | **Stats & Accessible Charts** | `06-stats-light.png` | High-contrast trend charts with TalkBack-friendly point chips |
| 7 | **Family & Household Plans** | `07-family-dark.png` | Streamlined household meal plans, grocery lists, and Family Packs |
| 8 | **Privacy Lock & Local Vault** | `08-privacy-lock.png` | Neutral titanium PIN/biometric vault and offline-first privacy controls |

---

## 3. Support FAQ

- **Does Rynpace require an account or internet connection?**  
  No. All workout logging, timers, core exercise guides, nutrition tracking, charts, and encrypted backups work 100% offline without an account.
- **Which Android versions are supported?**  
  Android 10 (API 29) and newer, targeting Android 16/17 (`targetSdk 37`).
- **How do I move my diary to a new phone?**  
  Rynpace opts out of automatic cloud backup so your private health records never leave your phone uninvited. Export a password-protected backup under **Settings → Backup & Restore**, copy the file to your new phone, and restore it in Rynpace.
- **Do I need Health Connect or an AI subscription?**  
  No — both are completely optional and disabled until you set them up.
- **Why does Rynpace ask for Camera, Activity, Notification, or Health Connect permissions?**  
  During Step 4 of onboarding (or later in Settings), you can optionally enable Camera (barcode scanning & progress photos), Activity Recognition (on-device step counter), Notifications (rest timers & reminders), or Health Connect (wearable import). Skipping any permission keeps full manual offline logging available.

---

## 4. Play Store Graphics Pack & Submission Checklist

Ready-to-upload store graphics live under [`docs/play-store/assets/`](play-store/assets/):
- **Hi-Res App Icon (`512×512` PNG):** [`docs/play-store/assets/icon-512x512.png`](play-store/assets/icon-512x512.png)
- **Feature Graphic (`1024×500` PNG):** [`docs/play-store/assets/feature-graphic-1024x500.png`](play-store/assets/feature-graphic-1024x500.png)
- **Release Notes (`en-US`, <= 500 chars):** [`docs/play-store/whatsnew/whatsnew-en-US`](play-store/whatsnew/whatsnew-en-US)
- **8 Synthetic Phone Screenshots:** [`docs/play-store/assets/screens/`](play-store/assets/screens/)

### Final Play Console Internal Testing Checklist
- [x] Play Store graphics ready: `512×512` icon, `1024×500` feature graphic, `whatsnew-en-US`, and 8 `v1.0.0` synthetic phone screenshots.
- [x] `UPLOAD_KEYSTORE_B64`, `KEY_ALIAS`, `STORE_PASSWORD`, and `KEY_PASSWORD` configured in the protected GitHub `release` environment.
- [ ] Upload the first signed `Rynpace-1.0.0-v1.aab` once manually in Play Console **Internal Testing** (required by Google Play to initialize a new `app.rynpace.github` package), then optionally add `GOOGLE_PLAY_SERVICE_ACCOUNT_JSON` to the `release` environment for automated future Play uploads via [`.github/workflows/release.yml`](../.github/workflows/release.yml).
- [x] Astro website & Privacy Policy hosted natively on Cloudflare Pages at `https://rynpace.pages.dev` (`https://rynpace.pages.dev/privacy` and `https://rynpace.pages.dev/obtainium.json`).
- [ ] Complete Play Data Safety, Health Apps declaration (Activity & Fitness, Nutrition & Weight Management, Sleep Management), Health Connect 7-permission justifications, and foreground service (`dataSync`) demo video using [`docs/first-play-submission.md`](first-play-submission.md).
- [x] Automated emulator instrumentation verified on Android 10 (API 29) and Android 14 (API 34) in CI.
