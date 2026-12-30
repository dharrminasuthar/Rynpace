package app.rynpace.github.data.preferences

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

enum class ReminderCategory(val label: String, val shortLabel: String) {
    SUPPLEMENT("Supplement", "Supplement"),
    FOOD("Food & Meal", "Food")
}

data class CustomTimedReminder(
    val id: String = UUID.randomUUID().toString(),
    val category: ReminderCategory = ReminderCategory.SUPPLEMENT,
    val title: String,
    val note: String = "",
    val hour: Int = 8,
    val minute: Int = 0,
    val daysOfWeek: Set<Int> = ALL_DAYS,
    val enabled: Boolean = true,
    /** Persisted unique positive slot identifier assigned per reminder to prevent hash collisions (#130). */
    val slotId: Int = 0,
    /** Optional stable habit row ID linked to a supplement reminder to avoid title ambiguity (#137). */
    val linkedHabitId: Long? = null
) {
    /** Legacy modulo-hash request code retained solely for cancelling pre-migration alarms. */
    val legacyAlarmRequestCode: Int
        get() = 6000 + ((id.hashCode() and 0x7fffffff) % 24000)

    /** Legacy modulo-hash notification ID retained for migration compatibility. */
    val legacyNotificationId: Int
        get() = 7000 + ((id.hashCode() and 0x7fffffff) % 20000)

    /** Collision-free AlarmManager PendingIntent request code when [slotId] is assigned. */
    val alarmRequestCode: Int
        get() = if (slotId > 0) SLOT_ALARM_BASE + slotId else legacyAlarmRequestCode

    /** Collision-free notification ID when [slotId] is assigned. */
    val notificationId: Int
        get() = if (slotId > 0) SLOT_NOTIF_BASE + slotId else legacyNotificationId

    companion object {
        const val SLOT_ALARM_BASE = 40_000
        const val SLOT_NOTIF_BASE = 70_000

        /** ISO-like days: 1=Mon, 2=Tue, 3=Wed, 4=Thu, 5=Fri, 6=Sat, 7=Sun */
        val ALL_DAYS: Set<Int> = setOf(1, 2, 3, 4, 5, 6, 7)
        val WEEKDAYS: Set<Int> = setOf(1, 2, 3, 4, 5)
        val WEEKENDS: Set<Int> = setOf(6, 7)
    }
}

data class ReminderPresetTemplate(
    val category: ReminderCategory,
    val title: String,
    val note: String,
    val hour: Int,
    val minute: Int
)

object CustomReminderCodec {

    val supplementPresets: List<ReminderPresetTemplate> = listOf(
        ReminderPresetTemplate(
            category = ReminderCategory.SUPPLEMENT,
            title = "Take Multivitamin",
            note = "1 capsule with morning meal",
            hour = 8,
            minute = 0
        ),
        ReminderPresetTemplate(
            category = ReminderCategory.SUPPLEMENT,
            title = "Take Magnesium",
            note = "400mg Glycinate 30 min before sleep",
            hour = 21,
            minute = 30
        ),
        ReminderPresetTemplate(
            category = ReminderCategory.SUPPLEMENT,
            title = "Creatine 5g",
            note = "5g daily with water or shake",
            hour = 12,
            minute = 30
        ),
        ReminderPresetTemplate(
            category = ReminderCategory.SUPPLEMENT,
            title = "Vitamin D3 + K2",
            note = "Take with a meal containing healthy fats",
            hour = 8,
            minute = 30
        ),
        ReminderPresetTemplate(
            category = ReminderCategory.SUPPLEMENT,
            title = "Omega-3 Fish Oil",
            note = "2g EPA/DHA with dinner",
            hour = 19,
            minute = 0
        )
    )

    val foodPresets: List<ReminderPresetTemplate> = listOf(
        ReminderPresetTemplate(
            category = ReminderCategory.FOOD,
            title = "Eat Boiled Eggs",
            note = "3 boiled eggs for quick clean protein",
            hour = 10,
            minute = 30
        ),
        ReminderPresetTemplate(
            category = ReminderCategory.FOOD,
            title = "High-Protein Breakfast",
            note = "Start the day with 30g+ protein",
            hour = 8,
            minute = 0
        ),
        ReminderPresetTemplate(
            category = ReminderCategory.FOOD,
            title = "Post-Workout Protein Shake",
            note = "Whey + banana within 1 hr of training",
            hour = 17,
            minute = 30
        ),
        ReminderPresetTemplate(
            category = ReminderCategory.FOOD,
            title = "Greek Yogurt & Berries",
            note = "Afternoon protein & recovery snack",
            hour = 15,
            minute = 30
        ),
        ReminderPresetTemplate(
            category = ReminderCategory.FOOD,
            title = "Evening Casein / Cottage Cheese",
            note = "Slow-digesting overnight muscle fuel",
            hour = 21,
            minute = 0
        )
    )

    /**
     * Ensures every reminder in [reminders] has a distinct positive [CustomTimedReminder.slotId],
     * preserving existing unique slot IDs and assigning monotonically increasing unused IDs to
     * legacy or colliding entries (#130).
     */
    fun ensureUniqueSlotIds(reminders: List<CustomTimedReminder>): List<CustomTimedReminder> {
        if (reminders.isEmpty()) return emptyList()
        val usedSlots = mutableSetOf<Int>()
        var nextSlot = (reminders.maxOfOrNull { it.slotId } ?: 0).coerceAtLeast(0) + 1
        return reminders.map { item ->
            if (item.slotId > 0 && usedSlots.add(item.slotId)) {
                item
            } else {
                while (!usedSlots.add(nextSlot)) {
                    nextSlot++
                }
                val allocated = nextSlot
                nextSlot++
                item.copy(slotId = allocated)
            }
        }
    }

    fun encode(reminders: List<CustomTimedReminder>): String {
        val normalized = ensureUniqueSlotIds(reminders)
        val arr = JSONArray()
        normalized.forEach { item ->
            val daysArr = JSONArray()
            item.daysOfWeek.sorted().forEach { day -> daysArr.put(day) }
            val obj = JSONObject()
                .put("id", item.id)
                .put("category", item.category.name)
                .put("title", item.title.trim())
                .put("note", item.note.trim())
                .put("hour", item.hour.coerceIn(0, 23))
                .put("minute", item.minute.coerceIn(0, 59))
                .put("days", daysArr)
                .put("enabled", item.enabled)
                .put("slotId", item.slotId)
            item.linkedHabitId?.takeIf { it > 0L }?.let { obj.put("linkedHabitId", it) }
            arr.put(obj)
        }
        return arr.toString()
    }

    fun decode(rawJson: String): List<CustomTimedReminder> {
        if (rawJson.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(rawJson)
            val parsed = buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val title = obj.optString("title").trim()
                    if (title.isBlank()) continue
                    val id = obj.optString("id").trim().ifBlank { "rem_$i" }
                    val category = runCatching {
                        ReminderCategory.valueOf(obj.optString("category", ReminderCategory.SUPPLEMENT.name))
                    }.getOrDefault(ReminderCategory.SUPPLEMENT)
                    val daysJson = obj.optJSONArray("days")
                    val parsedDays = mutableSetOf<Int>()
                    if (daysJson != null) {
                        for (j in 0 until daysJson.length()) {
                            val d = daysJson.optInt(j, -1)
                            if (d in 1..7) parsedDays.add(d)
                        }
                    }
                    val linkedHabitId = obj.optLong("linkedHabitId", -1L).takeIf { it > 0L }
                    add(
                        CustomTimedReminder(
                            id = id,
                            category = category,
                            title = title,
                            note = obj.optString("note").trim(),
                            hour = obj.optInt("hour", 8).coerceIn(0, 23),
                            minute = obj.optInt("minute", 0).coerceIn(0, 59),
                            daysOfWeek = parsedDays.ifEmpty { CustomTimedReminder.ALL_DAYS },
                            enabled = obj.optBoolean("enabled", true),
                            slotId = obj.optInt("slotId", 0).coerceAtLeast(0),
                            linkedHabitId = linkedHabitId
                        )
                    )
                }
            }
            ensureUniqueSlotIds(parsed)
                .sortedWith(compareBy<CustomTimedReminder> { it.hour }.thenBy { it.minute }.thenBy { it.title })
        }.getOrDefault(emptyList())
    }

    fun formatTime12h(hour: Int, minute: Int): String {
        val safeHour = hour.coerceIn(0, 23)
        val safeMinute = minute.coerceIn(0, 59)
        val isPm = safeHour >= 12
        val hour12 = when {
            safeHour == 0 -> 12
            safeHour > 12 -> safeHour - 12
            else -> safeHour
        }
        val amPm = if (isPm) "PM" else "AM"
        return String.format(Locale.US, "%d:%02d %s", hour12, safeMinute, amPm)
    }

    fun formatDaysLabel(daysOfWeek: Set<Int>): String {
        val clean = daysOfWeek.filter { it in 1..7 }.toSet()
        return when {
            clean.isEmpty() || clean.size == 7 -> "Daily"
            clean == CustomTimedReminder.WEEKDAYS -> "Weekdays"
            clean == CustomTimedReminder.WEEKENDS -> "Weekends"
            else -> clean.sorted().joinToString(", ") { dayShortLabel(it) }
        }
    }

    fun dayShortLabel(isoDay: Int): String = when (isoDay) {
        1 -> "Mon"
        2 -> "Tue"
        3 -> "Wed"
        4 -> "Thu"
        5 -> "Fri"
        6 -> "Sat"
        7 -> "Sun"
        else -> "Day"
    }

    fun dayInitial(isoDay: Int): String = when (isoDay) {
        1 -> "M"
        2 -> "T"
        3 -> "W"
        4 -> "T"
        5 -> "F"
        6 -> "S"
        7 -> "S"
        else -> "?"
    }
}
