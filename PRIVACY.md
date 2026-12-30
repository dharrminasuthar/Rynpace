# Rynpace Privacy Policy

**Effective Date:** December 30, 2026  
**Publisher:** Rynpace Open-Source Project (`app.rynpace.github`)  
**Source & Support:** [https://github.com/dharrminasuthar/Rynpace](https://github.com/dharrminasuthar/Rynpace)

Rynpace is a **local-first Android fitness, nutrition, and recovery tracker**. You can use Rynpace without creating an account, without an internet connection, and without connecting Health Connect or any AI provider.

---

## 1. Data Stored Locally on Your Device

By default, all data you enter stays strictly inside Rynpace's app-private storage on your Android device:

- **Nutrition & hydration**: food logs, meal slots, recipes, favorites, custom foods, shopping lists, and water intake (local Room database).
- **Training & recovery**: strength workouts, sets, routines, weekly split schedules, cardio sessions, body measurements, sleep, readiness check-ins, habits, and mobility logs.
- **Progress photos**: stored in app-private files (`files/progress_photos/`) and protected by optional in-app Privacy Lock (salted PBKDF2 PIN + optional biometric unlock).
- **Preferences & targets**: units, themes, reminders, nutrition targets, and dietary alerts (Jetpack DataStore).
- **Optional credentials**: AI API keys and bridge tokens are stored encrypted on-device using Android Keystore (`AiVaultRepository`) and are never included in backups or shared packs.

### No Automatic Cloud Backup or Device Migration
Rynpace disables Android Auto Backup (`android:allowBackup="false"`) and excludes all 9 private app storage domains from both `cloud-backup` and `device-transfer` (`backup_rules.xml` and `data_extraction_rules.xml`). When changing phones, use **Settings → Backup & Restore** to export an explicit password-encrypted backup file.

---

## 2. Optional Integrations & When Data Leaves Your Device

Rynpace contains **no analytics SDKs, no advertising SDKs, no crash telemetry uploads, and no proprietary Rynpace cloud servers**. Data leaves your device **only** when you explicitly trigger an optional integration:

| Optional Feature | Data Sent | Recipient | Purpose & User Control |
| --- | --- | --- | --- |
| **Health Connect Sync** | Reads: Steps, Sleep, Heart Rate, Resting Heart Rate, Weight. Writes (only when you tap Export): Steps and Weight. | Android Health Connect (on-device store) | Requested with minimum read scope on connect; write permissions requested lazily on export. Disconnect or revoke anytime in Health Connect settings; local logs stay usable offline. |
| **Barcode & Food Search** | Scanned barcode or food search query + standard HTTP metadata (IP address, User-Agent `Rynpace/1.0.0`). | [Open Food Facts](https://world.openfoodfacts.org/) | Look up public nutrition facts. Completely optional — manual food entry works 100% offline. |
| **On-Demand Exercise Animation Clips** | Requested exercise clip filename + standard HTTP metadata (User-Agent `Rynpace/1.0.0`). | GitHub Raw (`raw.githubusercontent.com`, pinned commit) | 49 core staple exercises are bundled offline; opening or prefetching additional exercises from the 682-exercise catalog downloads and caches ~150 KB clip files locally. Clearable anytime in **Settings → Exercise Storage**. |
| **Camera (Barcode & Photos)** | Camera frames are processed **on-device** by Google ML Kit for barcodes; progress photos stay in private device storage. | On-device only (unless you attach a photo to an AI meal prompt) | Camera permission is optional; manual barcode/food entry works without it. |
| **Voice Dictation** | Spoken audio is handled by your device's configured Android speech recognizer via `RecognizerIntent`. Rynpace never requests `RECORD_AUDIO`. | Android system speech recognition provider | Optional convenience for text input; manual typing is always available. |
| **AI Coach / Meal Photo / Assistant Handoff** | Only the prompt, optional selected meal photo, and explicitly toggled fitness context categories you review before sending. | Your chosen AI provider (BYOK API endpoint, local Ollama server, or external assistant app like ChatGPT/Claude/Gemini) | Off by default. Manual handoffs show a consent preview before sharing; every AI-proposed write requires your explicit approval. **Health Connect data is never used for advertising or general model training by Rynpace.** |
| **Local MCP / REST Bridge** | Selected workout/nutrition summaries and approval-gated write proposals. | Local loopback client (`127.0.0.1`) or user-configured endpoint/tunnel | Off by default. Uses bearer/scoped tokens, Host/Origin validation, and a visible foreground notification (`dataSync`) with a one-tap Stop action. |
| **Manual Exports & Family Packs** | Encrypted backups, unencrypted CSV files, share cards, or Family Pack JSON. | The app, folder, or person you select in Android's share sheet / document picker | User-initiated only; recipients control any copies they receive. |

---

## 3. Permissions Used (`AndroidManifest.xml`)

- **`READ_STEPS`, `READ_SLEEP`, `READ_HEART_RATE`, `READ_RESTING_HEART_RATE`, `READ_WEIGHT`**: Optional Health Connect imports.
- **`WRITE_STEPS`, `WRITE_WEIGHT`**: Optional user-triggered Health Connect exports (requested lazily only when exporting).
- **`ACTIVITY_RECOGNITION`**: Optional on-device pedometer step sensor.
- **`CAMERA`**: Optional barcode scanning and progress/meal photo capture.
- **`POST_NOTIFICATIONS`, `VIBRATE`, `RECEIVE_BOOT_COMPLETED`**: Local reminders, rest timers, and foreground bridge indicator.
- **`FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`**: Active only while you manually enable the local MCP/REST bridge.
- **`INTERNET`**: Optional Open Food Facts lookups and user-configured AI endpoints.

---

## 4. Retention, Deletion & Your Controls

- **Local deletion**: Delete individual meals, workouts, measurements, photos, or clear all local data anytime under **Settings → Privacy & Data**. Uninstalling Rynpace removes all local app-private data.
- **External copies**: Deleting data inside Rynpace does not delete records previously written to Health Connect, exported backup/CSV files, or prompts already sent to third-party AI providers. Manage or delete those copies directly in Health Connect or with the respective provider.
- **Revocation**: You can revoke Health Connect, Camera, Activity Recognition, or Notification permissions at any time in Android system settings without losing access to manual offline tracking.

---

## 5. Health & Wellness Disclaimer

Rynpace is designed for general fitness, nutrition tracking, and wellness self-monitoring. It is **not a medical device** and does not diagnose, treat, cure, or prevent any disease or medical condition. Consult a qualified healthcare professional before making medical, dietary, or training decisions.

---

## 6. Children's Privacy

Rynpace is intended for general fitness users and is not directed to children under 13 (or the minimum digital consent age in your jurisdiction). Rynpace does not knowingly collect personal information from children.

---

## 7. Changes & Contact

Updates to this Privacy Policy will be published in this repository and on the Rynpace website with an updated effective date. For privacy questions or deletion inquiries, please open a discussion or private inquiry via [github.com/dharrminasuthar/Rynpace](https://github.com/dharrminasuthar/Rynpace).
