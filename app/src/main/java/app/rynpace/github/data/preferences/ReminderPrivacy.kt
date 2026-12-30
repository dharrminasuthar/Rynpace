package app.rynpace.github.data.preferences

import org.json.JSONObject

/** Local wall-clock hours. Timers and manual test alerts are deliberately independent. */
data class ReminderPrivacy(
    val quiet: Boolean = false,
    val from: Int = 22,
    val until: Int = 7,
    val weighIn: Boolean = false,
    val weighHour: Int = 8,
    val neutral: Boolean = false,
    val hideCalories: Boolean = false
) {
    fun mutedAt(hour: Int): Boolean = quiet && when {
        from < until -> hour in from until until
        from > until -> hour >= from || hour < until
        else -> false
    }

    fun encode(): String = JSONObject().put("quiet", quiet).put("from", from).put("until", until)
        .put("weighIn", weighIn).put("hour", weighHour).put("neutral", neutral)
        .put("hideCalories", hideCalories).toString()

    companion object {
        fun read(raw: String?): ReminderPrivacy {
            val obj = runCatching { JSONObject(raw.orEmpty()) }.getOrNull() ?: return ReminderPrivacy()
            fun hour(key: String, default: Int) = obj.optInt(key, default).takeIf { it in 0..23 } ?: default
            val start = hour("from", 22)
            val end = hour("until", 7)
            return ReminderPrivacy(obj.optBoolean("quiet") && start != end, start, end,
                obj.optBoolean("weighIn"), hour("hour", 8), obj.optBoolean("neutral"),
                obj.optBoolean("hideCalories"))
        }
    }
}
