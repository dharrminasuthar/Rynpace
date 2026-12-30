# Rynpace Licensing & Third-Party Asset Inventory

This document records the license model and third-party asset inventory shipped in Rynpace `1.0.0` (`versionCode 1`).

## 1. Project License Decision

- **Public Source License**: **GNU Affero General Public License v3.0 (`AGPL-3.0`)** — see [LICENSE](../LICENSE).
- **Contributor License Agreement**: Required for external contributions — see [CLA.md](../CLA.md) and [CONTRIBUTING.md](../CONTRIBUTING.md).
- **Why `AGPL-3.0 + CLA`**:
  - Anyone can freely inspect, build, use, and modify Rynpace under an OSI-approved Open Source license.
  - Anyone who distributes modified APKs or hosts modified network services based on Rynpace must share their full source code under `AGPL-3.0`.
  - The Maintainer retains full copyright/sublicensing rights (via `CLA.md`) to distribute official store builds and commercial or dual-licensed editions in the future.

## 2. Source Code & Procedural Assets Inventory

| Category | Path | Authorship & License | Redistribution Notes |
| --- | --- | --- | --- |
| Android Kotlin sources & Compose UI | `app/src/main/java/app/rynpace/github/` | Original project code (`AGPL-3.0`) | Clean; migrated to `app.rynpace.github` namespace. |
| Native OpenGL ES 3 3D exercise player | `app/src/main/java/app/talktofit/exerciseplayer/` | Vendored from `cihataykas/talktofit-3d-exercises` (commit `61230a8e`, `MIT`) | MIT License compatible with `AGPL-3.0`; license bundled at `app/src/main/assets/talktofit/LICENSE-talktofit.txt`. |
| Bundled 3D anatomy rigs, skins, staple clips & equipment meshes | `app/src/main/assets/talktofit/` | `cihataykas/talktofit-3d-exercises` (`MIT`) + `gym3d` equipment meshes (`MIT`) | 49 core staple clips bundled offline; remaining 633 clips stream on demand from GitHub raw and cache locally. Licenses bundled at `LICENSE-talktofit.txt` and `equipment/gym3d-LICENSE.txt`. |
| Exercise library & coaching cues enrichment | `app/src/main/assets/talktofit/enriched_catalog.json` & `app/src/main/java/app/rynpace/github/data/` | Original project code (`AGPL-3.0`) + `yuhonas/free-exercise-db` (`Unlicense` / Public Domain) | Public Domain license bundled at `app/src/main/assets/talktofit/LICENSE-free-exercise-db.txt`. |
| Fallback procedural kinematics & anatomy renderer | `app/src/main/java/app/rynpace/github/ui/workout/Exercise3D*.kt` | Original procedural math & Compose Canvas (`AGPL-3.0`) | Retained as fallback/inspection renderer. |
| Automated tests & Android CLI QA previews | `app/src/test/`, `app/src/androidTest/`, `app/src/debug/` | Original (`AGPL-3.0`) | Synthetic fictional data only. |
| CI & verification scripts | `tools/` | Original Python/Bash (`AGPL-3.0`) | No secrets or proprietary binaries. |

## 3. Bundled Media, Icons & Typography Inventory

| Asset | Path | Format / Provenance | License / Attribution Status |
| --- | --- | --- | --- |
| App launcher & hero drawables (6 WebP assets) | `app/src/main/res/drawable-nodpi/*.webp` | Project-owned WebP brand and hero assets | Included under project copyright (`AGPL-3.0`). |
| Adaptive launcher icons | `app/src/main/res/mipmap-*/` | Project-owned launcher icons | Included under project copyright (`AGPL-3.0`). |
| Vector UI icons | `androidx.compose.material:material-icons-extended` | Google Material Symbols / Material Icons | Apache License 2.0 (compatible with AGPL-3.0). |
| Typography | Android system fonts (`FontFamily.Default`, `FontFamily.Monospace`) | Platform-provided at runtime | Zero custom proprietary font binaries bundled in APK. |

## 4. Runtime Dependencies & License Compatibility

All runtime dependencies declared in `gradle/libs.versions.toml` and audited in [DEPENDENCY_INVENTORY.md](../DEPENDENCY_INVENTORY.md) are compatible with `AGPL-3.0` distribution:

| Library Group | License | AGPL-3.0 Compatible? | Attribution Obligation |
| --- | --- | :---: | --- |
| AndroidX (`compose-bom`, `core-ktx`, `activity-compose`, `lifecycle`, `room`, `datastore`, `camera`, `health.connect`, `exifinterface`) | Apache-2.0 | Yes | Retain Apache-2.0 notice in source/about documentation. |
| Kotlin Standard Library & `kotlinx-coroutines` | Apache-2.0 | Yes | Retain Apache-2.0 notice. |
| `io.coil-kt:coil-compose` | Apache-2.0 | Yes | Retain Apache-2.0 notice. |
| `com.squareup.okhttp3:okhttp`, `com.squareup.retrofit2:*`, `com.squareup.moshi:*` | Apache-2.0 | Yes | Retain Apache-2.0 notice. |
| `com.google.mlkit:barcode-scanning` | Google ML Kit Terms of Service (binary SDK) | Store/app distribution allowed; review ML Kit ToS for F-Droid/strict-FOSS forks | Note in contributor docs that strict-FOSS builds without Google Play Services would need a ZXing/open-source scanner swap. |
| `org.robolectric:robolectric`, `junit:junit` *(testImplementation only)* | MIT / EPL-1.0 | Test-only (not shipped in APK) | Not bundled in release builds. |

> **F-Droid / Pure-FOSS Note**: Because `com.google.mlkit:barcode-scanning` is a precompiled Google binary artifact, official Google Play and GitHub APKs ship with ML Kit on-device scanning, while strict pure-FOSS repositories (like F-Droid) would require a separate FOSS flavor replacing ML Kit with an open-source barcode decoder.
