# Rynpace Dependency Inventory & Compatibility Audit

Check production versions with `bash gradlew :app:dependencies --configuration releaseRuntimeClasspath`. The earlier policy check covered the previous dependency versions. Recheck updated libraries against current Play policies before publishing.

## Active Runtime Dependencies

| Library | Declared | Resolved | Policy Check | Notes |
| --- | --- | --- | --- | --- |
| `androidx.compose:compose-bom` | `2026.12.00` | `2026.12.00` | AndroidX (First-Party) | Provides consistent Compose artifact versions. |
| `androidx.core:core-ktx` | `1.20.0` | `1.20.0` | AndroidX | URI, graphics and preference extensions. |
| `androidx.activity:activity-compose` | `1.13.1` | `1.13.1` | AndroidX | Compose activity integration. |
| `androidx.lifecycle:lifecycle-{runtime-ktx,runtime-compose,viewmodel-compose}` | `2.11.1` | `2.11.1` | AndroidX | Lifecycle-aware UI and ViewModels. |
| `androidx.room:room-{runtime,ktx,compiler}` | `2.8.5` | `2.8.5` | AndroidX (First-Party) | KSP exports the schema to `app/schemas/`. No database version change. |
| `androidx.datastore:datastore-preferences` | `1.3.0` | `1.3.0` | AndroidX (First-Party) | Local preferences store. |
| `androidx.camera:camera-{core,camera2,lifecycle,view}` | `1.7.0` | `1.7.0` | AndroidX (First-Party) | On-demand barcode scanning only. |
| `androidx.health.connect:connect-client` | `1.1.0` | `1.1.0` | Allowed (`restricted_check`) | Optional Health Connect sync. |
| `com.google.mlkit:barcode-scanning` | `17.3.0` | `17.3.0` | Allowed (`restricted_check`) | On-device barcode scanning. |
| `androidx.exifinterface:exifinterface` | `1.4.2` | `1.4.2` | AndroidX | Reads orientation from bounded meal photo streams. |
| `org.jetbrains.kotlinx:kotlinx-coroutines-{core,android}` | `1.11.0` | `1.11.0` | Review before release | The test dispatcher uses the same version. |
| `io.coil-kt:coil-compose` | `2.7.0` | `2.7.0` | Allowed (`restricted_check`) | Image loading uses the app’s resolved OkHttp version. |
| `com.squareup.retrofit2:retrofit` | `3.0.0` | `3.0.0` | Review before release | Open Food Facts client. |
| `com.squareup.retrofit2:converter-moshi` | `3.0.0` | `3.0.0` | Review before release | JSON converter with Moshi codegen `1.15.2` (Allowed). |
| `com.squareup.okhttp3:okhttp` | `5.5.1` | `5.5.1` | Review before release | Shared HTTP client for image loading, food search and AI integrations. |
| `org.robolectric:robolectric` (test only) | `4.18.1` | `4.18.1` | Test only | Local JVM UI & unit regression suites. |

## Build Plugins & Compatibility Decisions

- **Gradle `9.9.4` / AGP `9.5.3` / Kotlin `2.5.0` / KSP `2.3.14` / `compileSdk = 37.1`** uses JDK 21. The wrapper checks the Gradle distribution SHA-256 digest.
- **D8 and R8 `9.5.29`** ship with the Android Gradle plugin and support Kotlin 2.5 metadata. Compose UI 1.13 requires the minor SDK 37.1 for compilation. Android 10 remains the minimum.
- **`com.google.android.libraries.mapsplatform.secrets-gradle-plugin` (`2.0.1`)** remains in use for `.env` / `.env.example` AI Studio Secrets compatibility (`BuildConfig` generation).
- **`com.google.gms.google-services` (`4.6.0`)** uses `MissingGoogleServicesStrategy.WARN`; no Firebase runtime SDKs are added to `dependencies`, so the release APK carries zero unused Firebase runtime weight while keeping build hooks compatible.
