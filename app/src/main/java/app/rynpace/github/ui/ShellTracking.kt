package app.rynpace.github.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.rynpace.github.data.local.NutritionProfileEntity
import app.rynpace.github.data.platform.HealthConnectAvailability
import app.rynpace.github.ui.nutrition.NutritionUiState
import app.rynpace.github.ui.wellness.HealthConnectFeedback
import app.rynpace.github.ui.wellness.WellnessUiState
import kotlinx.coroutines.flow.StateFlow

/** The app shell needs settings and sync status, not each step, serving or hydration edit. */
internal data class ShellTracking(
    val profile: NutritionProfileEntity,
    val hasConfiguredTargets: Boolean,
    val stepGoal: Int,
    val healthConnectAvailability: HealthConnectAvailability,
    val healthConnectPermissionsGranted: Boolean,
    val healthConnectGrantedCount: Int,
    val healthConnectTotalPermissions: Int,
    val isSyncingHealthConnect: Boolean,
    val snapshot: app.rynpace.github.data.platform.HealthConnectSnapshot?,
    val healthConnectFeedback: HealthConnectFeedback?
)

@Composable
internal fun rememberShellTracking(
    nutrition: StateFlow<NutritionUiState>,
    wellness: StateFlow<WellnessUiState>
): State<ShellTracking> {
    val food = nutrition.collectAsStateWithLifecycle()
    val activity = wellness.collectAsStateWithLifecycle()
    return remember(food, activity) {
        derivedStateOf {
            val diet = food.value
            val health = activity.value
            ShellTracking(
                diet.profile, diet.hasConfiguredTargets, health.todaySteps.goalSteps,
                health.healthConnectAvailability, health.healthConnectPermissionsGranted,
                health.healthConnectGrantedCount, health.healthConnectTotalPermissions,
                health.isSyncingHealthConnect, health.healthConnectSnapshot, health.healthConnectFeedback
            )
        }
    }
}
