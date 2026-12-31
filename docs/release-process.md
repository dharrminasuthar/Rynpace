# Rynpace Signed Release & Automated Publishing Process

This runbook covers both **official signed publishing** (GitHub Releases + Google Play tracks) and **community self-signed compilation** for open-source builders.

## 1. Community / Self-Build Signing (Zero Secrets Required)

Anyone who clones `dharrminasuthar/Rynpace` can compile and install immediately without private keys:

| Variant | Application ID | Command | Signing |
| --- | --- | --- | --- |
| Debug | `app.rynpace.fitness` | `./gradlew :app:assembleDebug` | Auto-generated disposable `debug.keystore` |
| Beta | `app.rynpace.fitness.beta` | `./gradlew :app:assembleBeta` | Auto-generated disposable `debug.keystore` (side-by-side) |
| Community (R8 Release) | `app.rynpace.fitness.community` | `./gradlew :app:assembleCommunity` | Uses your own `keystore.properties` / env vars, or falls back to local `debug.keystore` |

To create your own personal signing key for `community` builds:
```bash
bash tools/setup_signing.sh community-keystore
./gradlew :app:assembleCommunity
```

## 2. One-Time Maintainer Setup (Protected GitHub `release` Environment)

The protected **`release`** environment is restricted to **`main`** with required owner approval. Run the local helper on your own machine (never commit keystores or passwords):

```bash
bash tools/setup_signing.sh generate
```

This creates a local RSA-4096 (25-year) PKCS12 upload keystore (`my-upload-key.jks`), prints its SHA-256 certificate fingerprint, and can push these **Environment Secrets** directly into `Settings → Environments → release`:

- `UPLOAD_KEYSTORE_B64`: Base64-encoded upload keystore (`base64 -w0 my-upload-key.jks`)
- `STORE_PASSWORD`: Keystore password
- `KEY_PASSWORD`: Key password
- `KEY_ALIAS`: Key alias (defaults to `upload`)
- `EXPECTED_CERT_SHA256`: SHA-256 fingerprint of the expected signing certificate (verified via `apksigner verify --print-certs`)
- **Google Play Publishing Auth (Keyless WIF, recommended):** Configured via GCP Workload Identity Federation (`rynpace-play-publisher@rynpace-qa.iam.gserviceaccount.com` on `rynpace-release` pool, locked to `dharrminasuthar/Rynpace`'s `release` environment on `main`/`v*` tags) — zero static JSON keys required. Invite the service account in Play Console under **Users and permissions** with **Release to testing tracks** (and **Release apps to production** when ready) for `app.rynpace.fitness`. Forks may optionally override via repo variables (`GOOGLE_PLAY_WIF_PROVIDER`, `GOOGLE_PLAY_WIF_SERVICE_ACCOUNT`) or `GOOGLE_PLAY_SERVICE_ACCOUNT_JSON`.

> **First Play Console Upload Rule:** Google Play's Developer API requires the very first `.aab` for `app.rynpace.fitness` to be uploaded once manually in Play Console (**Testing → Internal testing**). Every subsequent release uploads automatically from GitHub Actions.

## 3. Triggering an Automated Release (Tag Push or Manual Dispatch)

### Option A — Push a Version Tag
1. Bump `versionCode` and `versionName` in `app/build.gradle.kts` and update `docs/play-store/whatsnew/whatsnew-en-US` (≤ 500 chars).
2. Push tag `v<versionName>` (e.g. `git tag v1.0.0 && git push origin v1.0.0`).
3. Approve the `release` environment gate in GitHub Actions.
4. The workflow validates manifests, builds signed Release APK + AAB, verifies `apksigner` + `BundleToolMain validate`, creates a Draft GitHub Release with `SHA256SUMS.txt`, and uploads to Play `internal` (`draft`) if `GOOGLE_PLAY_SERVICE_ACCOUNT_JSON` is configured.

### Option B — Manual Multi-Track Publishing (`workflow_dispatch`)
Go to **Actions → Rynpace Signed Release & Play Publishing → Run workflow** on `main` and choose:
- `tag_name`: `v<versionName>` (must match `app/build.gradle.kts`)
- `previous_version_code`: last published `versionCode`
- `publish_github_release`: `false` (Draft) or `true` (Live)
- `play_track`: `none` | `internal` | `alpha` | `beta` | `production`
- `play_status`: `draft` | `completed` | `inProgress` | `halted`
- `rollout_fraction`: e.g. `0.1` (10% staged rollout when `play_status` is `inProgress`)
