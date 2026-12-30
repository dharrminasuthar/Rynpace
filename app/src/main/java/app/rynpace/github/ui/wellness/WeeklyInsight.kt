package app.rynpace.github.ui.wellness

import android.content.res.Resources
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import app.rynpace.github.R
import app.rynpace.github.data.local.NutritionProfileEntity
import app.rynpace.github.data.preferences.UnitFormatters
import app.rynpace.github.data.preferences.WeightUnit
import kotlin.math.abs

/** Keep the review independent of the language selected when Room emitted it. */
sealed interface WeeklyInsight {
    fun resolve(resources: Resources): String

    data class Message(@StringRes val id: Int, val arguments: List<Any>) : WeeklyInsight {
        override fun resolve(resources: Resources): String {
            val localized = arguments.map { value ->
                if (value is Int) resources.getString(R.string.tracking_whole_number, value) else value
            }
            return resources.getString(id, *localized.toTypedArray())
        }
    }

    data class Count(@PluralsRes val id: Int, val count: Int, val arguments: List<Int>) : WeeklyInsight {
        override fun resolve(resources: Resources) =
            resources.getQuantityString(id, count, count, *arguments.toTypedArray())
    }
}

internal fun weeklyCoachingInsights(
    loggedDays: Int,
    avgCal: Int,
    avgProtein: Int,
    profile: NutritionProfileEntity?,
    workouts: Int,
    weightDeltaKg: Double?,
    weightUnit: WeightUnit
): List<WeeklyInsight> = buildList {
    fun message(@StringRes id: Int, vararg args: Any) {
        add(WeeklyInsight.Message(id, args.toList()))
    }
    when {
        loggedDays == 0 -> message(R.string.weekly_log_meals)
        profile == null -> add(WeeklyInsight.Count(R.plurals.weekly_guest_meals, loggedDays, listOf(avgCal, avgProtein)))
        else -> {
            val difference = avgCal - profile.calorieTarget
            when {
                abs(difference) <= 150 -> message(R.string.weekly_on_target, avgCal, profile.calorieTarget)
                difference < 0 -> message(R.string.weekly_under_target, abs(difference))
                else -> message(R.string.weekly_over_target, difference)
            }
            if (avgProtein < profile.proteinTargetG * 0.85) {
                message(R.string.weekly_low_protein, avgProtein, profile.proteinTargetG - avgProtein)
            } else {
                message(R.string.weekly_protein_goal, avgProtein, profile.proteinTargetG)
            }
        }
    }
    when {
        workouts >= 4 -> add(WeeklyInsight.Count(R.plurals.weekly_session_momentum, workouts, emptyList()))
        workouts in 2..3 -> add(WeeklyInsight.Count(R.plurals.weekly_session_progress, workouts, emptyList()))
        workouts == 1 -> message(R.string.weekly_one_workout)
        else -> message(R.string.weekly_no_workouts)
    }
    if (weightDeltaKg != null && abs(weightDeltaKg) >= 0.2) {
        message(
            if (weightDeltaKg > 0) R.string.weekly_weight_up else R.string.weekly_weight_down,
            UnitFormatters.formatWeight(abs(weightDeltaKg), weightUnit, 1)
        )
    }
}
