package app.rynpace.github.ui.wellness

import android.content.res.Configuration
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.rynpace.github.R
import app.rynpace.github.data.local.DailyStepEntity
import app.rynpace.github.data.preferences.UserPreferences
import app.rynpace.github.ui.theme.CoreMetricTheme

@Preview(name = "Today Dashboard Light 360dp", widthDp = 360, showBackground = true)
@Preview(name = "Today Dashboard Dark 360dp", widthDp = 360, showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Today Dashboard Light 200% Font", widthDp = 360, fontScale = 2.0f, showBackground = true)
@Composable
fun TodayDashboardQaPreview() {
    val state = WellnessUiState(
        todayDateKey = "2026-12-28",
        todaySteps = DailyStepEntity(dateKey = "2026-12-28", steps = 7840, goalSteps = 10000)
    )
    val summary = TodayCrossTabSummary(
        hasNutritionTargets = true,
        consumedCalories = 1640,
        calorieTarget = 2250,
        consumedProteinG = 132,
        proteinTargetG = 165,
        waterMl = 1750,
        waterTargetMl = 2500,
        workoutsTodayCount = 1,
        workoutVolumeTodayKg = 8420.0,
        restingHrBpm = 56,
        carbsG = 178,
        fatG = 52,
        carbsTargetG = 240,
        fatTargetG = 70
    )
    val verdict = CompositeReadinessVerdict(
        score = 84,
        hasSufficientData = true,
        tierTag = WellnessNotice.Value("Primed"),
        verdictHeadline = WellnessNotice.Value("Ready for a heavy strength session"),
        guidance = WellnessNotice.Value("Sleep and recovery markers look strong today."),
        sleepHours = 7.6,
        sleepDateKey = "2026-12-28",
        sleepFactor = WellnessNotice.Value("7h 36m sleep"),
        loadFactor = WellnessNotice.Label(R.string.wellness_48h_load_fresh),
        hydrationFactor = WellnessNotice.Value("70% water goal"),
        hasManualCheckIn = true,
        limitedEvidence = false
    )
    CoreMetricTheme(darkTheme = isSystemInDarkTheme(), dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                TodayDashboard(
                    state = state,
                    summary = summary,
                    verdict = verdict,
                    prefs = UserPreferences(displayName = "Alex"),
                    onFuel = {},
                    onLogMeal = {},
                    onWater = {},
                    onSettings = {},
                    onReadiness = {},
                    onRecovery = {}
                )
            }
        }
    }
}
