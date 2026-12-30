package app.rynpace.github.ui.workout

import android.content.res.Configuration
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.rynpace.github.data.preferences.AvatarGender
import app.rynpace.github.ui.theme.CoreMetricTheme
import java.time.LocalDate

@Preview(name = "Train Hub Light 360dp", widthDp = 360, showBackground = true)
@Preview(name = "Train Hub Dark 360dp", widthDp = 360, showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun TrainHubQaPreview() {
    val today = LocalDate.of(2026, 12, 28)
    val catalog = PlanRoutine.catalog(emptyList())
    val plan = TrainingPlan.read("").bind(catalog)
    CoreMetricTheme(darkTheme = isSystemInDarkTheme(), dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TrainingTabs(index = 0, choose = {})
                Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    DayHeader(
                        today = today,
                        day = today,
                        plan = plan,
                        catalog = catalog,
                        gender = AvatarGender.MALE,
                        select = {},
                        open = {},
                        start = {},
                        startPlanned = {},
                        guide = { _, _ -> }
                    )
                }
            }
        }
    }
}

@Preview(name = "Active Workout Set Editor Light 360dp", widthDp = 360, showBackground = true)
@Preview(name = "Active Workout Set Editor Dark 360dp", widthDp = 360, showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Active Workout Set Editor Light 200% Font", widthDp = 360, heightDp = 1950, fontScale = 2.0f, showBackground = true)
@Composable
fun ActiveWorkoutEditorQaPreview() {
    val sampleExercise = DraftExercise(
        localId = 1L,
        name = "Barbell Bench Press",
        muscleGroup = "Chest",
        sets = listOf(
            DraftSet(localId = 10L, weightKg = "60", reps = "10", completed = true, setType = "WARMUP", rpe = "6"),
            DraftSet(localId = 11L, weightKg = "85", reps = "8", completed = true, setType = "NORMAL", rpe = "8"),
            DraftSet(localId = 12L, weightKg = "87.5", reps = "6", completed = false, setType = "NORMAL", rpe = "9")
        ),
        overloadHint = "Target +2.5 kg vs last session",
        targetWeightDisplay = "87.5",
        targetReps = 6,
        supersetGroup = "A"
    )
    CoreMetricTheme(darkTheme = isSystemInDarkTheme(), dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GymTimerDockedBar(
                    restTimer = RestTimerState(secondsLeft = 74, totalSeconds = 90, isRunning = true),
                    stopwatch = StopwatchState(),
                    defaultRestSeconds = 90,
                    vibrationEnabled = true,
                    onStartRest = {},
                    onTogglePauseRest = {},
                    onAdjustRest = {},
                    onStopRest = {},
                    onToggleStopwatch = {},
                    onOpenFullTimerSheet = {}
                )
                ActiveExerciseCard(
                    simple = false,
                    onSimpleModeChange = {},
                    exercise = sampleExercise,
                    supersetPartners = listOf("Incline Dumbbell Row"),
                    painSwap = null,
                    weightUnitLabel = "kg",
                    showCoachingHints = true,
                    onShowGuide = {},
                    onSwapExercise = { _, _ -> },
                    onCycleSuperset = {},
                    onApplyOverload = {},
                    onGenerateWarmups = {},
                    onRemoveExercise = {},
                    onAddSet = {},
                    onUpdateSet = { _, _, _ -> },
                    onCycleSetType = {},
                    onUpdateSetRpe = { _, _ -> },
                    onToggleComplete = {},
                    onRemoveSet = {}
                )
            }
        }
    }
}

@Preview(name = "3D Anatomy Map Light 360dp", widthDp = 360, showBackground = true)
@Preview(name = "3D Anatomy Map Dark 360dp", widthDp = 360, showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun Anatomy3DQaPreview() {
    CoreMetricTheme(darkTheme = isSystemInDarkTheme(), dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                AnatomyMuscleMap3D(
                    primaryZones = listOf(MuscleZone.CHEST, MuscleZone.SHOULDERS),
                    secondaryZones = listOf(MuscleZone.TRICEPS, MuscleZone.ABS),
                    modifier = Modifier.fillMaxWidth().height(260.dp),
                    gender = AvatarGender.MALE
                )
            }
        }
    }
}
