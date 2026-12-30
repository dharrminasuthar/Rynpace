package app.rynpace.github

import org.junit.Assert.assertEquals
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import app.rynpace.github.data.local.MobilityRomLogEntity
import app.rynpace.github.data.local.NutritionProfileEntity
import app.rynpace.github.data.preferences.LengthUnit
import app.rynpace.github.data.preferences.ProgressUnitFormatter
import app.rynpace.github.data.preferences.WaterUnit
import app.rynpace.github.data.preferences.WeightUnit
import app.rynpace.github.ui.nutrition.CalorieCalculatorSheet
import app.rynpace.github.ui.progress.ChartPoint
import app.rynpace.github.ui.progress.StrengthLineChart
import app.rynpace.github.ui.theme.CoreMetricTheme
import app.rynpace.github.ui.wellness.MobilityRomTrackerCard
import app.rynpace.github.ui.workout.BarbellPlateCalculatorDialog
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Compose UI regression tests for Batch 4 P1 issues:
 * #20/#26 (chart labels switch cleanly between kg and lb),
 * #97 (calculators respect preferred units),
 * #116 (mobility ROM card displays side-specific series & deltas).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CoreMetricP1Batch4ComposeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun issue91_recalculationNeedsExplicitConfirmation() {
        var saves = 0
        composeRule.setContent {
            CoreMetricTheme {
                CalorieCalculatorSheet(currentProfile = app.rynpace.github.data.local.NutritionProfileEntity(calorieTarget = 2123),
                    onApplyTargets = { _, _, _, _, _, _, _, _, _ -> saves++ })
            }
        }
        fun tap(tag: String) { composeRule.onNodeWithTag(tag).performScrollTo().performClick() }
        tap("apply_calorie_targets_button")
        tap("cancel_targets")
        assertEquals(0, saves)
        tap("apply_calorie_targets_button")
        tap("confirm_targets")
        assertEquals(1, saves)
    }

    @Test
    fun issue91_missingInputsNeverExposeAnAssumedTarget() {
        composeRule.setContent {
            CoreMetricTheme {
                CalorieCalculatorSheet(currentProfile = app.rynpace.github.data.local.NutritionProfileEntity(),
                    hasSavedTargets = false, onApplyTargets = { _, _, _, _, _, _, _, _, _ -> error("Unexpected save") })
            }
        }
        composeRule.onNodeWithTag("calorie_calc_target_kcal").assertDoesNotExist()
        composeRule.onNodeWithTag("apply_calorie_targets_button").assertIsNotEnabled()
    }

    @Test
    fun issue20_issue26_strengthLineChart_rendersImperialLbAndSwitchesImmediatelyWithoutKgLeak() {
        var activeUnit by mutableStateOf(WeightUnit.LB)
        val canonicalKgPoints = listOf("W1" to 90.0, "W2" to 100.0)

        composeRule.setContent {
            CoreMetricTheme(darkTheme = true) {
                val formatter = ProgressUnitFormatter(activeUnit)
                val displayPoints = canonicalKgPoints.map { (label, kg) ->
                    ChartPoint(label = label, value = formatter.convertWeightFromKg(kg).toFloat())
                }
                StrengthLineChart(
                    points = displayPoints,
                    lineColor = Color.Green,
                    gridColor = Color.Gray,
                    valueFormatter = { formatter.formatAlreadyConvertedWeight(it.toDouble()) },
                    seriesDescription = formatter.strengthChartHeading(),
                    peakTestTag = "test_peak_label",
                    latestTestTag = "test_latest_label"
                )
            }
        }

        // Imperial mode: 100 kg -> 220.5 lb, NO hardcoded "kg"
        composeRule.onNodeWithTag("test_peak_label").assertTextEquals("Peak 220.5 lb")
        composeRule.onNodeWithTag("test_latest_label").assertTextEquals("Latest 220.5 lb")

        // Switch to metric -> immediately renders 100.0 kg
        composeRule.runOnIdle { activeUnit = WeightUnit.KG }
        composeRule.onNodeWithTag("test_peak_label").assertTextEquals("Peak 100.0 kg")
        composeRule.onNodeWithTag("test_latest_label").assertTextEquals("Latest 100.0 kg")
    }

    @Test
    fun issue97_barbellPlateCalculator_displaysConvertedWeightInImperialInsteadOfHardcoded185() {
        composeRule.setContent {
            CoreMetricTheme(darkTheme = true) {
                BarbellPlateCalculatorDialog(
                    weightUnit = WeightUnit.LB,
                    defaultBarWeightKg = 20.0,
                    initialWeightKg = 100.0,
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag("plate_calc_weight_input")
            .assertIsDisplayed()
            .assertTextContains("220.5", substring = true)
    }

    @Test
    fun issue97_calorieCalculatorSheet_displaysImperialLabelsAndFluidOunces() {
        composeRule.setContent {
            CoreMetricTheme(darkTheme = true) {
                CalorieCalculatorSheet(
                    currentProfile = NutritionProfileEntity(weightKg = 74.6, heightCm = 175.5, ageYears = 29),
                    weightUnit = WeightUnit.LB,
                    lengthUnit = LengthUnit.IN,
                    waterUnit = WaterUnit.OZ,
                    onApplyTargets = { _, _, _, _, _, _, _, _, _ -> }
                )
            }
        }

        composeRule.onNodeWithText("Weight (lb)").assertIsDisplayed()
        composeRule.onNodeWithText("Height (in)").assertIsDisplayed()
        composeRule.onNodeWithTag("calorie_calc_weight_input").assertTextContains("164.5", substring = true)
        composeRule.onNodeWithTag("calorie_calc_water_preview").assertTextContains("fl oz", substring = true)
    }

    @Test
    fun issue116_mobilityRomTrackerCard_showsSeparateSideRowsWithAccurateDeltas() {
        val logs = listOf(
            MobilityRomLogEntity(id = 1, dateKey = "2026-04-01", jointMetric = "Ankle Dorsiflexion", scoreValue = 10.0, unit = "cm", side = "Left", createdAtEpochMs = 1000L),
            MobilityRomLogEntity(id = 2, dateKey = "2026-04-02", jointMetric = "Ankle Dorsiflexion", scoreValue = 20.0, unit = "cm", side = "Right", createdAtEpochMs = 2000L),
            MobilityRomLogEntity(id = 3, dateKey = "2026-04-03", jointMetric = "Ankle Dorsiflexion", scoreValue = 12.0, unit = "cm", side = "Left", createdAtEpochMs = 3000L)
        )

        composeRule.setContent {
            CoreMetricTheme(darkTheme = true) {
                MobilityRomTrackerCard(
                    romLogs = logs,
                    onAddRomClick = {},
                    onDeleteRom = {}
                )
            }
        }

        composeRule.onNodeWithTag("rom_series_ankle_dorsiflexion_left_cm").assertIsDisplayed()
        composeRule.onNodeWithTag("rom_series_ankle_dorsiflexion_right_cm").assertIsDisplayed()
        composeRule.onNodeWithText("12 cm (+2.0 cm) • 2026-04-03").assertIsDisplayed()
        composeRule.onNodeWithText("20 cm • 2026-04-02").assertIsDisplayed()
    }
}
