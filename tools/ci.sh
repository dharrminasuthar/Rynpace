#!/usr/bin/env bash
# Quick checks are a subset. Only full runs count as regression evidence.
set -euo pipefail
cd "$(dirname "$0")/.."
mode=${1:-quick}
gradle=(bash "${RYNPACE_GRADLE:-gradlew}" --console=plain --no-configuration-cache --max-workers=3
        -I "$PWD/tools/robolectric-fonts.gradle" -I "$PWD/tools/ci-workers.gradle")
case "$mode" in
  food-dialog) tasks=(:app:testDebugUnitTest
          --tests app.rynpace.github.CoreMetricP2AuditsComposeTest.issue74_decimalCommaFoodAndWeightUseCanonicalValues
          --tests 'app.rynpace.github.CoreMetricP2AuditsComposeTest.issue143*'
          --tests app.rynpace.github.CoreMetricP2AuditsComposeTest.issue144_longPlateStackHasScrollableEndAndLegend
          --tests 'app.rynpace.github.CoreMetricFollowupBatch3Test.landscape200PercentFont*Dialog*'
          :app:compileDebugAndroidTestKotlin)
      if [[ "${2:-}" == --apk ]]; then
        tasks+=(:app:assembleDebug :app:assembleDebugAndroidTest)
      fi ;;
  quick) tasks=(:app:testDebugUnitTest --tests app.rynpace.github.CoreMetricDomainAndSecurityUnitTest
          --tests app.rynpace.github.EnergyAndVolumeTest --tests app.rynpace.github.FuelRegressionTest
          --tests 'app.rynpace.github.BatchEight*' --tests 'app.rynpace.github.BatchNine*') ;;
  regression) tasks=(:app:testDebugUnitTest --rerun) ;;
  full) tasks=(:app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest --continue) ;;
  *) echo "Usage: bash tools/ci.sh food-dialog [--apk] | quick | regression | full" >&2; exit 2 ;;
esac
start=$SECONDS
trap 'echo "Rynpace $mode elapsed $((SECONDS - start)) seconds"' EXIT
if [[ "$mode" != food-dialog ]]; then
  python3 tools/check_ui_literals.py
  python3 -m unittest discover -s tools
fi
if [[ "$mode" == regression ]]; then
  python3 -u tools/regression_watch.py "${gradle[@]}" "${tasks[@]}"
else
  "${gradle[@]}" "${tasks[@]}"
fi
if [[ "$mode" == full ]]; then
  python3 tools/check_apk.py app/build/outputs/apk/debug/app-debug.apk
  for apk in app/build/outputs/apk/{debug/app-debug,androidTest/debug/app-debug-androidTest}.apk; do
    apksigner verify "$apk"
  done
fi
