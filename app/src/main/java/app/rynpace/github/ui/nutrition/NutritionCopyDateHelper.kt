package app.rynpace.github.ui.nutrition

import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.MealSlot
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Shared localized date & copy helper for full-day and per-meal nutrition copy actions (Audit 22).
 *
 * Reserves relative wording ("Yesterday" / "Today") strictly for unambiguous current-day copies,
 * and derives explicit localized source & destination dates (including month/year boundaries)
 * whenever browsing historical or future dates.
 */
object NutritionCopyDateHelper {

    fun previousDateKey(selectedDateKey: String): String =
        CoreMetricDomain.shiftDateKey(selectedDateKey, -1)

    fun isViewingToday(
        selectedDateKey: String,
        todayDateKey: String = CoreMetricDomain.todayDateKey()
    ): Boolean = selectedDateKey == todayDateKey

    /**
     * Formats a yyyy-MM-dd key as a localized short date (e.g. "Apr 11", or "Dec 31, 2025" when
     * the date falls in a different calendar year than [referenceDateKey]).
     */
    fun formatLocalizedDate(
        dateKey: String,
        referenceDateKey: String,
        locale: Locale = Locale.getDefault()
    ): String {
        val parsed = parseDateKey(dateKey) ?: return dateKey
        val reference = parseDateKey(referenceDateKey)
        val sameYear = reference != null && parsed.get(Calendar.YEAR) == reference.get(Calendar.YEAR)
        val pattern = if (sameYear) "MMM d" else "MMM d, yyyy"
        return SimpleDateFormat(pattern, locale).format(parsed.time)
    }

    /**
     * Returns a clear display label for a date key: uses "Today" or "Yesterday" ONLY when the
     * active copy target is unambiguously [todayDateKey], otherwise returns a localized calendar date.
     */
    fun formatContextDateLabel(
        dateKey: String,
        destinationDateKey: String,
        todayDateKey: String = CoreMetricDomain.todayDateKey(),
        locale: Locale = Locale.getDefault()
    ): String {
        val referenceDate = destinationDateKey.ifBlank { todayDateKey }
        if (destinationDateKey == todayDateKey) {
            if (dateKey == todayDateKey) return "Today"
            if (dateKey == CoreMetricDomain.shiftDateKey(todayDateKey, -1)) return "Yesterday"
        }
        return formatLocalizedDate(dateKey = dateKey, referenceDateKey = referenceDate, locale = locale)
    }

    fun copyFullDayButtonLabel(
        selectedDateKey: String,
        isCopying: Boolean,
        todayDateKey: String = CoreMetricDomain.todayDateKey(),
        locale: Locale = Locale.getDefault()
    ): String {
        if (isCopying) return "Copying..."
        if (isViewingToday(selectedDateKey, todayDateKey)) return "Copy Yesterday"
        val sourceKey = previousDateKey(selectedDateKey)
        return "Copy ${formatLocalizedDate(sourceKey, selectedDateKey, locale)}"
    }

    fun copyMealSlotButtonLabel(
        selectedDateKey: String,
        todayDateKey: String = CoreMetricDomain.todayDateKey(),
        locale: Locale = Locale.getDefault()
    ): String {
        if (isViewingToday(selectedDateKey, todayDateKey)) return "Yesterday"
        val sourceKey = previousDateKey(selectedDateKey)
        return formatLocalizedDate(sourceKey, selectedDateKey, locale)
    }

    fun emptySourceMessage(
        fromDateKey: String,
        toDateKey: String,
        mealSlot: String?,
        todayDateKey: String = CoreMetricDomain.todayDateKey(),
        locale: Locale = Locale.getDefault()
    ): String {
        val fromLabel = formatContextDateLabel(fromDateKey, toDateKey, todayDateKey, locale)
        val toLabel = formatContextDateLabel(toDateKey, toDateKey, todayDateKey, locale)
        val slotLabel = mealSlot?.let { MealSlot.fromKey(it).label.lowercase(locale) }
        return if (slotLabel != null) {
            "No $slotLabel logged on $fromLabel to copy to $toLabel."
        } else {
            "No meals logged on $fromLabel to copy to $toLabel."
        }
    }

    fun overlapPromptHeader(
        fromDateKey: String,
        toDateKey: String,
        mealSlot: String?,
        todayDateKey: String = CoreMetricDomain.todayDateKey(),
        locale: Locale = Locale.getDefault()
    ): String {
        val scopeLabel = mealSlot?.let { MealSlot.fromKey(it).label } ?: "Full Day"
        val fromLabel = formatContextDateLabel(fromDateKey, toDateKey, todayDateKey, locale)
        val toLabel = formatContextDateLabel(toDateKey, toDateKey, todayDateKey, locale)
        return "Copying $scopeLabel from $fromLabel to $toLabel:"
    }

    fun overlapTargetCountLine(
        toDateKey: String,
        overlapCount: Int,
        todayDateKey: String = CoreMetricDomain.todayDateKey(),
        locale: Locale = Locale.getDefault()
    ): String {
        val toLabel = formatContextDateLabel(toDateKey, toDateKey, todayDateKey, locale)
        return "$overlapCount item(s) already logged on $toLabel"
    }

    fun copiedSuccessMessage(
        fromDateKey: String,
        toDateKey: String,
        mealSlot: String?,
        insertedCount: Int,
        skippedDuplicates: Int = 0,
        todayDateKey: String = CoreMetricDomain.todayDateKey(),
        locale: Locale = Locale.getDefault()
    ): String {
        val fromLabel = formatContextDateLabel(fromDateKey, toDateKey, todayDateKey, locale)
        val toLabel = formatContextDateLabel(toDateKey, toDateKey, todayDateKey, locale)
        val slotPart = mealSlot?.let { "${MealSlot.fromKey(it).label.lowercase(locale)} item(s)" } ?: "item(s)"
        val dupNote = if (skippedDuplicates > 0) " (skipped $skippedDuplicates overlapping)" else ""
        return "Copied $insertedCount $slotPart from $fromLabel to $toLabel$dupNote."
    }

    fun skippedAllOverlapMessage(
        fromDateKey: String,
        toDateKey: String,
        skippedDuplicates: Int,
        todayDateKey: String = CoreMetricDomain.todayDateKey(),
        locale: Locale = Locale.getDefault()
    ): String {
        val fromLabel = formatContextDateLabel(fromDateKey, toDateKey, todayDateKey, locale)
        val toLabel = formatContextDateLabel(toDateKey, toDateKey, todayDateKey, locale)
        return "Skipped $skippedDuplicates overlapping item(s) from $fromLabel — nothing new to copy to $toLabel."
    }

    private fun parseDateKey(dateKey: String): Calendar? {
        return runCatching {
            val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }
            val date = fmt.parse(dateKey) ?: return null
            Calendar.getInstance().apply { time = date }
        }.getOrNull()
    }
}
