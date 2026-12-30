#!/usr/bin/env bash
set -euo pipefail

# Rynpace Android CLI QA helper
# Requires Google Android CLI: https://developer.android.com/cli
#   Install on Linux: curl -fsSL https://dl.google.com/android/cli/latest/linux_x86_64/install.sh | bash

export PATH="$HOME/.local/bin:$HOME/.android/bin:$PATH"
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

require_android_cli() {
  if ! command -v android >/dev/null 2>&1; then
    echo "Android CLI ('android') not found on PATH." >&2
    echo "Install it via: curl -fsSL https://dl.google.com/android/cli/latest/linux_x86_64/install.sh | bash" >&2
    exit 1
  fi
}

cmd="${1:-help}"
shift || true

case "$cmd" in
  previews)
    require_android_cli
    OUT_DIR="${1:-$ROOT_DIR/app/build/qa-previews}"
    mkdir -p "$OUT_DIR"
    echo "Rendering Compose @Preview QA catalog to $OUT_DIR ..."
    android preview render \
      --build-working-dir="$ROOT_DIR/app" \
      --component-tree \
      --output="$OUT_DIR" \
      --fqn="app.rynpace.github.ShellAndDockQaPreviewsKt.RynpaceDockQaPreview" \
      --fqn="app.rynpace.github.ShellAndDockQaPreviewsKt.QuickLogSheetQaPreview" \
      --fqn="app.rynpace.github.ui.preview.RynpaceQaPreviewsKt.RynpaceHeaderAndCalendarQaPreview" \
      --fqn="app.rynpace.github.ui.preview.RynpaceQaPreviewsKt.RynpaceStatsChartsQaPreview" \
      --fqn="app.rynpace.github.ui.wellness.TodayDashboardQaPreviewsKt.TodayDashboardQaPreview" \
      --fqn="app.rynpace.github.ui.workout.WorkoutQaPreviewsKt.TrainHubQaPreview" \
      --fqn="app.rynpace.github.ui.workout.WorkoutQaPreviewsKt.ActiveWorkoutEditorQaPreview" \
      --fqn="app.rynpace.github.ui.workout.WorkoutQaPreviewsKt.Anatomy3DQaPreview" \
      --fqn="app.rynpace.github.ui.nutrition.FuelQaPreviewsKt.FuelDiaryQaPreview" \
      --fqn="app.rynpace.github.ui.settings.OnboardingAndPrivacyQaPreviewsKt.OnboardingQaPreview" \
      --fqn="app.rynpace.github.ui.settings.OnboardingAndPrivacyQaPreviewsKt.OnboardingStep3PlanAndThemeQaPreview" \
      --fqn="app.rynpace.github.ui.settings.OnboardingAndPrivacyQaPreviewsKt.OnboardingStep4PermissionsQaPreview" \
      --fqn="app.rynpace.github.ui.settings.OnboardingAndPrivacyQaPreviewsKt.PrivacyLockQaPreview" \
      --fqn="app.rynpace.github.ui.settings.ProfileHomeQaPreviewsKt.ProfileHomeQaPreview" \
      --fqn="app.rynpace.github.ui.family.FamilyQaPreviewsKt.FamilyZeroStateQaPreview" \
      --fqn="app.rynpace.github.ui.family.FamilyQaPreviewsKt.FamilyHouseholdQaPreview" \
      --fqn="app.rynpace.github.ui.ai.AiHubQaPreviewsKt.AiCoachTabQaPreview"
    echo "Rendered previews:"
    ls -la "$OUT_DIR"
    ;;

  analyze)
    require_android_cli
    APK_PATH="${1:-$ROOT_DIR/app/build/outputs/apk/debug/app-debug.apk}"
    if [[ ! -f "$APK_PATH" ]]; then
      echo "APK not found at $APK_PATH. Run ./gradlew :app:assembleDebug first." >&2
      exit 1
    fi
    echo "=== android analyze $APK_PATH ==="
    android analyze "$APK_PATH"
    if [[ -f "$ROOT_DIR/tools/check_apk.py" ]]; then
      echo "=== tools/check_apk.py $APK_PATH ==="
      python3 "$ROOT_DIR/tools/check_apk.py" "$APK_PATH"
    fi
    ;;

  live)
    require_android_cli
    OUT_DIR="${1:-$ROOT_DIR/app/build/qa-live}"
    mkdir -p "$OUT_DIR"
    echo "Checking connected devices/emulators (USB, AVD, or Android Device Streaming)..."
    adb devices -l
    echo "Building and launching debug APK with Android CLI..."
    android run
    sleep 3
    echo "Capturing live UI layout tree JSON -> $OUT_DIR/layout.json"
    android layout --pretty --output="$OUT_DIR/layout.json"
    echo "Capturing annotated screenshot -> $OUT_DIR/screen_annotated.png"
    android screen capture --annotate --output="$OUT_DIR/screen_annotated.png"
    echo "Live QA capture saved to $OUT_DIR"
    echo "Tip: Use 'android screen resolve --screenshot=$OUT_DIR/screen_annotated.png --string=\"input tap #N\"'"
    echo "     or 'android device remote create' for real cloud Pixel/Samsung devices via Android Device Streaming."
    ;;

  help|*)
    cat <<'USAGE'
Usage: ./tools/android_cli_qa.sh <command> [args]

Commands:
  previews [out_dir]   Headlessly render Compose @Preview PNGs + component-tree JSON (no emulator needed)
  analyze  [apk_path]  Run 'android analyze' (DEX/R8/size/permissions) + tools/check_apk.py
  live     [out_dir]   Deploy via 'android run', dump live JSON layout tree, and save annotated PNG screenshot
USAGE
    ;;
esac
