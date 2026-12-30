# Rynpace first Google Play submission

Release-readiness worksheet for the initial Google Play submission. No previous Play Console submission exists. Policy & manifest reconciliation covers **Rynpace `1.0.0` (`versionCode 1`)**, Android 10 (`minSdk 29`) through Android 17 (`targetSdk 37`), published under `AGPL-3.0` + [CLA](../CLA.md). The public-facing policy text lives in [PRIVACY.md](../PRIVACY.md) and the Cloudflare Pages site (`https://rynpace.pages.dev/privacy`). Recheck the final signed AAB, live Play Console forms, and applicable policies on the submission date.

## Decisions for the release owner

| Item | What is needed | State |
|---|---|---|
| Identity | Publisher name (`Rynpace`), privacy contact, countries served and effective date | Ready in [PRIVACY.md](../PRIVACY.md); confirm Play Console contact email before publishing |
| Policy | Public, accessible, non-geofenced HTML policy URL, plus the policy link inside the app | Live on Cloudflare Pages (`https://rynpace.pages.dev/privacy`) |
| Recipients | Confirm which AI, speech, food, relay, file and SDK integrations will ship and where they process data | Reconciled in [PRIVACY.md](../PRIVACY.md) and [privacy-and-release.md](privacy-and-release.md) |
| Retention | Document local deletion, external copies, backups, logs, vendor retention periods and how to request deletion | Reconciled in [PRIVACY.md](../PRIVACY.md) §4 |
| Release artifact | Record release commit, version, signing lineage, manifests, observed network destinations and behavior with consent denied | Automated via `.github/workflows/release.yml` once production keystore secrets are configured |
| Evidence | Attach reviewer steps, a synthetic-data video of any qualifying foreground operation, completed form answers and review dates | Ready to capture from signed release candidate |

## Health declarations

Start with **Activity and Fitness**, **Nutrition and Weight Management**, and **Sleep Management** for the current feature set. Revisit any diagnostic claims before listing (Rynpace makes no medical-device claims). Google defines the applicable categories in the [Health apps declaration](https://support.google.com/googleplay/android-developer/answer/14738291?hl=en).

**Least-privilege Health Connect split:** `HealthConnectManager` requests only the 5 `readPermissions` on connect (`READ_STEPS`, `READ_SLEEP`, `READ_HEART_RATE`, `READ_RESTING_HEART_RATE`, `READ_WEIGHT`) and requests `writePermissions` (`WRITE_STEPS`, `WRITE_WEIGHT`) lazily only when the user explicitly triggers an export. Preferred source deduplication supports Auto, Garmin Connect, Samsung Health, Fitbit, Oura Ring, Google Fit, and Rynpace Only. See [Android health permission requirements](https://support.google.com/googleplay/android-developer/answer/12991134?hl=en).

| Permission | Proposed user-facing explanation | If declined |
|---|---|---|
| READ_STEPS | Import daily movement into Today and progress history. | Enter steps manually or use an independently authorized phone sensor. |
| WRITE_STEPS | Send a step entry to Health Connect when you choose to export it. | Keep the entry in Rynpace. |
| READ_WEIGHT | Import dated weight readings for your progress trend. | Enter a weight manually. |
| WRITE_WEIGHT | Send a saved weight to Health Connect on request. | Keep it in the local diary. |
| READ_SLEEP | Use recorded sleep for sleep summaries and recovery estimates. | Log sleep manually or leave recovery incomplete. |
| READ_HEART_RATE | Show recent heart rate samples separately from resting heart rate. | Leave the metric unavailable. |
| READ_RESTING_HEART_RATE | Use resting readings in recovery context. | Leave resting heart rate unset even when general samples exist. |

Review the [complete manifest, control and backup matrix](privacy-and-release.md) for the ten other permissions. Demonstrate partial grants, no provider, withdrawal, immediate reopen and reconnection. Confirm that disconnect does not erase the local diary. Exercise both Health Connect rationale entry points.

## Data Safety review by action

Check each row against the [Data safety definitions](https://support.google.com/googleplay/android-developer/answer/10787469?hl=en). For every outbound path record the data category, recipient, purpose, required or optional status, retention, encryption, deletion path and whether the recipient is a service provider or independent party. Processing only on this phone and transmitting information off it are separate cases. Verify any exception for user-initiated sharing and any ephemeral processing claim. Inspect SDK traffic before answering even if users need no Rynpace account.

| Action | Candidate categories and recipient | Decision to verify |
|---|---|---|
| Track meals, movement, sleep, workouts, profile or family records locally | Health, fitness, personal information and user content on the phone | Compare offline use with every optional connection enabled separately. Verify the deletion scope. |
| Connect Health Connect | Health and fitness records exchanged with the user's Health Connect store | Verify requested categories and purposes. Examine any onward transfer of imported or derived records. |
| Search for food or look up a barcode | Query, product code and connection metadata sent to Open Food Facts | Verify search and scan endpoints and their retention. Check the manual-entry fallback. |
| Use AI Coach, meal photos or tools | Selected content, prompts, photos, replies and possible health context sent to a configured recipient | Inspect previews, authorization and exact fields. Confirm retention, training restrictions and recipient eligibility. A user-supplied key alone does not establish an exception. |
| Dictate or open another assistant app | Recognition service may process audio. Another app can receive content the user sends. | Identify which app handles audio and which data Rynpace receives or forwards. Check manual typing and cancellation. |
| Enable the bridge or relay | Requests, responses and selected records may cross app or device boundaries | Separate same-device traffic from network clients and relays. Verify secure transport, user consent and the ability to stop access before answering the encryption question. |
| Export a file, photo, report or Family Pack | Chosen document provider, share target or recipient can keep its own copy | Verify what leaves the app, whether the file is encrypted and which copies must be deleted separately. |

## Foreground service review

The bridge declares `dataSync`. Record the exact user-initiated transfer, why it needs to continue, what happens if interrupted and how the user can stop it. Show the enable action, visible notification, actual data transfer and stop action with fictional data in the review video. An idle listener alone does not demonstrate a qualifying transfer. If the feature cannot justify the service type, restrict the background behavior or remove it from the Play build before submitting. The [Play declaration requirements](https://support.google.com/googleplay/android-developer/answer/13392821?hl=en) and [Android service categories](https://developer.android.com/develop/background-work/services/fgs/service-types) apply.

On Android 15 and newer, test system timeout while a connection is active. Check that the service stops promptly, the notification and listener disappear, no automatic retry loop occurs and deliberate reconnection works from the foreground. An app-level callback test cannot establish actual OS scheduling or Play eligibility. See [foreground service timeouts](https://developer.android.com/develop/background-work/services/fgs/timeout).

## Draft privacy wording for review

The text below is a starting point for the publisher. Complete the decisions above before using it in a public policy. Follow the [Google Play health content policy](https://support.google.com/googleplay/android-developer/answer/16679511?hl=en) and [User Data policy](https://support.google.com/googleplay/android-developer/answer/10144311?hl=en).

> Rynpace keeps your diary, workouts, settings and managed progress photos on your phone. You can track manually without connecting an AI provider or Health Connect. If you connect Health Connect, you choose the permissions for steps, weight, sleep and heart readings. You can withdraw that access. Previously imported records stay in your diary until deleted.
>
> Optional features can send information outside the app. Food lookup sends searches or product codes to Open Food Facts. A speech service can process your voice. Your chosen AI provider, assistant, tool or bridge can receive the prompts, images and fitness context used for a request. Review the destination and information before sharing. You can disconnect integrations in Settings.
>
> Review local deletion in Settings under Privacy. Export a password-protected backup first if you want to keep supported records. Clearing Rynpace data does not delete copies in Health Connect, other apps, exported files or records already received by another provider. Manage those copies at their destinations. Rynpace opts out of automatic Android backup and device migration. Use a manual backup before replacing your phone.

Before publication add the publisher's identity and contact, actual retention periods and deletion procedures, applicable rights, security practices, intended audience, SDK and provider disclosures, effective date and update process. Verify that the store description and in-app explanations agree. For the intended wellness use, explain that the app is for tracking and general fitness guidance, has no medical-device purpose and cannot diagnose, treat, cure or prevent disease. Encourage users to seek professional advice for medical decisions.
