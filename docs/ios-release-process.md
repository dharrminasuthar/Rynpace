# Rynpace iOS Build & Release Process

Rynpace builds Android and iOS from a single Kotlin repository using **Kotlin Multiplatform (`:shared`)** and **Compose Multiplatform (`:shared-ui`)**, wrapped by a thin native Apple SDK host (`iosApp/`).

## 1. Installing the Unsigned `.ipa` on iPhone (Zero Apple Developer Fee)

Every GitHub Release and manual run of `Rynpace iOS & KMP Checks` (`workflow_dispatch`) produces:

- `Rynpace-iOS-<version>-v<build>-unsigned.ipa`
- `SHA256SUMS-iOS.txt`

Verify the checksum and sideload onto any iPhone running **iOS 17 or newer**:

```bash
sha256sum -c SHA256SUMS-iOS.txt
```

Supported sideloaders (free personal Apple ID):
- **[AltStore](https://altstore.io/)** / **[SideStore](https://sidestore.io/)**: Open the `.ipa` on your iPhone and sign with your personal Apple ID.
- **[Sideloadly](https://sideloadly.io/)**: Drag `Rynpace-iOS-*-unsigned.ipa` into Sideloadly over USB or Wi-Fi and click **Start**.

> **Note on Apple Health on sideloaded builds:** Apple restricts the `com.apple.developer.healthkit` entitlement to paid Apple Developer provisioning profiles. On free sideloaded builds, Rynpace detects this cleanly and continues working 100% offline with local step, sleep, weight, barcode scanner, Face ID/Keychain vault, and interactive anatomy features.

---

## 2. Building Locally on macOS (Xcode 16+)

### Prerequisites
- macOS 15+ with **Xcode 16+** and iOS 17+ Simulator runtime
- **JDK 21**
- **XcodeGen** (`brew install xcodegen`)

### Build & Run on iOS Simulator
```bash
# 1. Compile shared KMP engines + Compose Multiplatform iOS framework
./gradlew :shared:iosSimulatorArm64Test :shared-ui:linkDebugFrameworkIosSimulatorArm64

# 2. Generate Xcode project and open in Xcode
cd iosApp
xcodegen generate
open Rynpace.xcodeproj
```

Select an arm64 iOS Simulator (or your connected iPhone) and press **Run (`Cmd + R`)**.

### Build an Unsigned Release Device `.ipa` Locally
```bash
./gradlew :shared-ui:linkReleaseFrameworkIosArm64
cd iosApp
xcodegen generate
xcodebuild \
  -project Rynpace.xcodeproj \
  -scheme Rynpace \
  -sdk iphoneos \
  -destination 'generic/platform=iOS' \
  -configuration Release \
  ARCHS=arm64 \
  KOTLIN_IOS_TARGET=iosArm64 \
  KOTLIN_BUILD_CONFIG=release \
  CODE_SIGNING_ALLOWED=NO \
  CONFIGURATION_BUILD_DIR="$PWD/build/Release-iphoneos" \
  build

mkdir -p build/Payload
cp -R build/Release-iphoneos/Rynpace.app build/Payload/
(cd build && zip -r -q Rynpace-iOS-unsigned.ipa Payload)
```

---

## 3. Automated GitHub Actions Multiplatform Releases

`.github/workflows/release.yml` runs two coordinated jobs from a single tag or manual dispatch:
1. **`build-and-publish` (`ubuntu-24.04`)**: Compiles, signs, verifies, and publishes `Rynpace-<ver>-v<code>.apk`, `Rynpace-<ver>-v<code>.aab`, and `SHA256SUMS.txt` (plus optional Google Play upload).
2. **`build-and-attach-ios-ipa` (`macos-15`)**: Links `:shared-ui:linkReleaseFrameworkIosArm64`, compiles `iosApp/` with `xcodebuild`, packages `Rynpace-iOS-<ver>-v<code>-unsigned.ipa` + `SHA256SUMS-iOS.txt`, and attaches them to the same GitHub Release.

## 4. Optional Future App Store / TestFlight Signing

When ready to publish to TestFlight or the Apple App Store:
1. Enroll in the Apple Developer Program and register App ID `app.rynpace.ios` with the **HealthKit** capability enabled.
2. Export an Apple Distribution certificate (`.p12`), App Store provisioning profile (`.mobileprovision`), and App Store Connect API key (`.p8`) into the protected GitHub `release` environment.
3. Archive and upload via `xcodebuild -exportArchive` + `xcrun altool` / `xcrun notarytool` or Fastlane `pilot`.
