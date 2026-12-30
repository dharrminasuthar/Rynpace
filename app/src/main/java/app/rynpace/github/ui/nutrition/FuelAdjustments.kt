package app.rynpace.github.ui.nutrition

import app.rynpace.github.data.UnifiedFitnessIntelligence
import app.rynpace.github.data.local.CycleLogEntity
import app.rynpace.github.data.preferences.UserPreferences
import app.rynpace.github.ui.workout.TrainingPlan
import java.time.LocalDate

/** Only use information available on the requested diary date. */
internal class FuelAdjustments(
    dateKey: String, prefs: UserPreferences, logs: List<CycleLogEntity>, hasSession: Boolean
) {
    private val scheduled = prefs.weeklySplitScheduleJson.takeIf { it.isNotBlank() }
        ?.let { TrainingPlan.read(it).slot(runCatching { LocalDate.parse(dateKey) }.getOrElse { LocalDate.now() }).activeTitle }
    val training = prefs.trainingDayBoostEnabled &&
        (hasSession || (!scheduled.isNullOrBlank() && !scheduled.equals("Rest", true)))
    val guidance = if (prefs.cycleTrackingEnabled) {
        UnifiedFitnessIntelligence.computeCycleGuidance(logs.filter { it.dateKey <= dateKey }, prefs.cycleLengthDays, dateKey)
    } else null
    val kcal = (if (training) prefs.trainingDayExtraKcal else 0) + (guidance?.phase?.lutealKcalBuffer ?: 0)
    val carbsG = if (training) prefs.trainingDayExtraCarbsG else 0
}
