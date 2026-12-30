package app.rynpace.github.ui.nutrition

import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.MealSlot
import java.util.Calendar

/**
 * Single shared meal slot selection rule across Barcode Scanner, Food Search,
 * Recipes, Quick Add, and meal-specific entry points (CoreMetric Audit 08).
 */
object MealSlotSelector {

    /**
     * Resolves the initial [MealSlot] for a food-logging entry point:
     * 1. Explicit meal-row context always wins (e.g., tapping "+" or "Scan" inside Dinner).
     * 2. User-selected override / last chosen slot for the current diary session is honored next.
     * 3. For today's date, chooses a time-of-day default:
     *    - 05:00..10:59 -> BREAKFAST
     *    - 11:00..15:59 -> LUNCH
     *    - 16:00..20:59 -> DINNER
     *    - 21:00..04:59 -> SNACKS
     * 4. For historical (or future) dates with no explicit or user-selected slot, defaults to
     *    [MealSlot.BREAKFAST] so past-day diary logging starts cleanly at the first meal of the day
     *    instead of assuming Lunch.
     */
    fun resolveInitialSlot(
        explicitSlot: MealSlot? = null,
        userSelectedSlot: MealSlot? = null,
        selectedDateKey: String = CoreMetricDomain.todayDateKey(),
        todayDateKey: String = CoreMetricDomain.todayDateKey(),
        hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    ): MealSlot {
        if (explicitSlot != null) return explicitSlot
        if (userSelectedSlot != null) return userSelectedSlot
        if (selectedDateKey != todayDateKey) {
            return MealSlot.BREAKFAST
        }
        return slotForHour(hourOfDay)
    }

    fun slotForHour(hourOfDay: Int): MealSlot {
        val normalized = ((hourOfDay % 24) + 24) % 24
        return when (normalized) {
            in 5..10 -> MealSlot.BREAKFAST
            in 11..15 -> MealSlot.LUNCH
            in 16..20 -> MealSlot.DINNER
            else -> MealSlot.SNACKS
        }
    }
}
