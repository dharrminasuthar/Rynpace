package app.rynpace.github.data.platform

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.net.toUri
import app.rynpace.github.MainActivity
import app.rynpace.github.R
import app.rynpace.github.data.preferences.CustomReminderCodec
import app.rynpace.github.data.preferences.CustomTimedReminder
import app.rynpace.github.data.preferences.ReminderCategory
import app.rynpace.github.data.preferences.UserPreferences
import app.rynpace.github.data.preferences.UserPreferencesRepository
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import kotlin.math.abs
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

object CoreMetricNotificationChannels {
    const val CHANNEL_WORKOUT_ALERTS = "coremetric_workout_alerts"
    const val CHANNEL_HYDRATION_REMINDERS = "coremetric_hydration_reminders"
    const val CHANNEL_MEAL_REMINDERS = "coremetric_meal_reminders"
    const val CHANNEL_SUPPLEMENT_REMINDERS = "coremetric_supplement_reminders"
}

enum class ReminderTapDestination(val key: String) {
    WEIGH_IN("weigh_in"),
    WORKOUT("workout"),
    HYDRATION("hydration"),
    MEAL("meal"),
    CUSTOM_SUPPLEMENT("custom_supplement"),
    CUSTOM_FOOD("custom_food");

    companion object {
        fun fromKey(raw: String?): ReminderTapDestination? {
            if (raw.isNullOrBlank()) return null
            return entries.firstOrNull { it.key == raw }
        }
    }
}

data class ReminderTapPayload(
    val destination: ReminderTapDestination,
    val reminderId: String,
    val title: String,
    val note: String = "",
    val eventToken: String = UUID.randomUUID().toString(),
    val linkedHabitId: Long? = null
)

data class ReconciledReminderOccurrence(
    val shouldDeliver: Boolean,
    val intendedDateKey: String?,
    val intendedIsoDay: Int?,
    val nextTriggerEpochMs: Long,
    val reason: String
)

/**
 * Reminder occurrence & midnight/DST reconciler (#130).
 */
object ReminderOccurrenceReconciler {

    const val DEFAULT_LATE_GRACE_MINUTES = 180L
    const val DEFAULT_EARLY_TOLERANCE_MINUTES = 15L

    fun isoDayOfWeek(calendar: Calendar): Int {
        return when (calendar.get(Calendar.DAY_OF_WEEK)) {
            Calendar.MONDAY -> 1
            Calendar.TUESDAY -> 2
            Calendar.WEDNESDAY -> 3
            Calendar.THURSDAY -> 4
            Calendar.FRIDAY -> 5
            Calendar.SATURDAY -> 6
            Calendar.SUNDAY -> 7
            else -> 1
        }
    }

    fun formatDateKey(calendar: Calendar): String {
        return String.format(
            Locale.US,
            "%04d-%02d-%02d",
            calendar.get(Calendar.YEAR),
            calendar.get(Calendar.MONTH) + 1,
            calendar.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun parseAllowedDays(daysCsv: String?): Set<Int> {
        if (daysCsv.isNullOrBlank()) return CustomTimedReminder.ALL_DAYS
        val parsed = daysCsv.split(",")
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it in 1..7 }
            .toSet()
        return parsed.ifEmpty { CustomTimedReminder.ALL_DAYS }
    }

    /**
     * Computes the next valid wall-clock trigger epoch strictly after [nowEpochMs] in [timeZone],
     * respecting allowed ISO days of week, DST transitions, and skipping [skipDateKey] when that
     * occurrence was already delivered.
     */
    fun computeNextTriggerTimeMillis(
        hour: Int,
        minute: Int,
        allowedIsoDays: Set<Int>,
        nowEpochMs: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
        skipDateKey: String? = null
    ): Long {
        val safeHour = hour.coerceIn(0, 23)
        val safeMinute = minute.coerceIn(0, 59)
        val days = allowedIsoDays.filter { it in 1..7 }.toSet().ifEmpty { CustomTimedReminder.ALL_DAYS }
        val base = Calendar.getInstance(timeZone).apply { timeInMillis = nowEpochMs }

        for (dayOffset in 0..14) {
            val candidate = Calendar.getInstance(timeZone).apply {
                clear()
                set(
                    base.get(Calendar.YEAR),
                    base.get(Calendar.MONTH),
                    base.get(Calendar.DAY_OF_MONTH) + dayOffset,
                    safeHour,
                    safeMinute,
                    0
                )
                set(Calendar.MILLISECOND, 0)
            }
            val candidateDateKey = formatDateKey(candidate)
            if (skipDateKey != null && candidateDateKey == skipDateKey) continue
            if (isoDayOfWeek(candidate) !in days) continue
            if (candidate.timeInMillis > nowEpochMs) {
                return candidate.timeInMillis
            }
        }
        // Fallback 24h from now if calendar unexpectedly missed
        return nowEpochMs + AlarmManager.INTERVAL_DAY
    }

    /**
     * Reconciles a potentially delayed alarm firing at [receivedAtEpochMs] against the reminder's
     * intended scheduled occurrence (including rollovers past midnight and DST shifts) and
     * deduplicates against [lastDeliveredDateKey] (#130).
     */
    fun reconcileDelivery(
        scheduledHour: Int,
        scheduledMinute: Int,
        allowedIsoDays: Set<Int>,
        receivedAtEpochMs: Long,
        lastDeliveredDateKey: String?,
        timeZone: TimeZone = TimeZone.getDefault(),
        lateGraceMinutes: Long = DEFAULT_LATE_GRACE_MINUTES,
        earlyToleranceMinutes: Long = DEFAULT_EARLY_TOLERANCE_MINUTES
    ): ReconciledReminderOccurrence {
        val safeHour = scheduledHour.coerceIn(0, 23)
        val safeMinute = scheduledMinute.coerceIn(0, 59)
        val days = allowedIsoDays.filter { it in 1..7 }.toSet().ifEmpty { CustomTimedReminder.ALL_DAYS }
        val receivedCal = Calendar.getInstance(timeZone).apply { timeInMillis = receivedAtEpochMs }

        val lateGraceMs = lateGraceMinutes.coerceAtLeast(1L) * 60_000L
        val earlyTolMs = earlyToleranceMinutes.coerceAtLeast(0L) * 60_000L

        val matchedCandidate = listOf(0, -1, 1)
            .map { offset ->
                Calendar.getInstance(timeZone).apply {
                    clear()
                    set(
                        receivedCal.get(Calendar.YEAR),
                        receivedCal.get(Calendar.MONTH),
                        receivedCal.get(Calendar.DAY_OF_MONTH) + offset,
                        safeHour,
                        safeMinute,
                        0
                    )
                    set(Calendar.MILLISECOND, 0)
                }
            }
            .map { cal -> cal to (receivedAtEpochMs - cal.timeInMillis) }
            .filter { (_, deltaMs) -> deltaMs in -earlyTolMs..lateGraceMs }
            .minWithOrNull(compareBy<Pair<Calendar, Long>> { abs(it.second) }.thenBy { if (it.second >= 0) 0 else 1 })
            ?.first

        if (matchedCandidate == null) {
            val nextMs = computeNextTriggerTimeMillis(
                hour = safeHour,
                minute = safeMinute,
                allowedIsoDays = days,
                nowEpochMs = receivedAtEpochMs,
                timeZone = timeZone,
                skipDateKey = lastDeliveredDateKey
            )
            return ReconciledReminderOccurrence(
                shouldDeliver = false,
                intendedDateKey = null,
                intendedIsoDay = null,
                nextTriggerEpochMs = nextMs,
                reason = "outside_grace_window"
            )
        }

        val intendedDateKey = formatDateKey(matchedCandidate)
        val intendedIsoDay = isoDayOfWeek(matchedCandidate)

        if (intendedIsoDay !in days) {
            val nextMs = computeNextTriggerTimeMillis(
                hour = safeHour,
                minute = safeMinute,
                allowedIsoDays = days,
                nowEpochMs = receivedAtEpochMs,
                timeZone = timeZone,
                skipDateKey = lastDeliveredDateKey
            )
            return ReconciledReminderOccurrence(
                shouldDeliver = false,
                intendedDateKey = intendedDateKey,
                intendedIsoDay = intendedIsoDay,
                nextTriggerEpochMs = nextMs,
                reason = "intended_day_not_allowed"
            )
        }

        val nextAfterIntendedMs = computeNextTriggerTimeMillis(
            hour = safeHour,
            minute = safeMinute,
            allowedIsoDays = days,
            nowEpochMs = maxOf(receivedAtEpochMs, matchedCandidate.timeInMillis),
            timeZone = timeZone,
            skipDateKey = intendedDateKey
        )

        if (lastDeliveredDateKey == intendedDateKey) {
            return ReconciledReminderOccurrence(
                shouldDeliver = false,
                intendedDateKey = intendedDateKey,
                intendedIsoDay = intendedIsoDay,
                nextTriggerEpochMs = nextAfterIntendedMs,
                reason = "already_delivered"
            )
        }

        return ReconciledReminderOccurrence(
            shouldDeliver = true,
            intendedDateKey = intendedDateKey,
            intendedIsoDay = intendedIsoDay,
            nextTriggerEpochMs = nextAfterIntendedMs,
            reason = "deliver"
        )
    }
}

class NotificationHelper(private val context: Context) {

    companion object {
        const val EXTRA_REMINDER_TYPE = "extra_reminder_type"
        const val EXTRA_REMINDER_ID = "extra_reminder_id"
        const val EXTRA_REMINDER_TITLE = "extra_reminder_title"
        const val EXTRA_REMINDER_NOTE = "extra_reminder_note"
        const val EXTRA_REMINDER_NOTIF_ID = "extra_reminder_notif_id"
        const val EXTRA_REMINDER_DAYS_CSV = "extra_reminder_days_csv"
        const val EXTRA_REMINDER_HOUR = "extra_reminder_hour"
        const val EXTRA_REMINDER_MINUTE = "extra_reminder_minute"
        const val EXTRA_REMINDER_ALARM_REQ_CODE = "extra_reminder_alarm_req_code"
        const val EXTRA_REMINDER_LINKED_HABIT_ID = "extra_reminder_linked_habit_id"

        // Tap-routing extras delivered to MainActivity (#137)
        const val EXTRA_TAP_DESTINATION = "extra_reminder_tap_destination"
        const val EXTRA_TAP_REMINDER_ID = "extra_reminder_tap_id"
        const val EXTRA_TAP_REMINDER_TITLE = "extra_reminder_tap_title"
        const val EXTRA_TAP_REMINDER_NOTE = "extra_reminder_tap_note"
        const val EXTRA_TAP_EVENT_TOKEN = "extra_reminder_tap_event_token"
        const val EXTRA_TAP_LINKED_HABIT_ID = "extra_reminder_tap_linked_habit_id"

        const val TYPE_WEIGH_IN = "weigh_in"
        private const val REQ_WEIGH_IN = 4105
        const val TYPE_WORKOUT = "workout"
        const val TYPE_HYDRATION = "hydration"
        const val TYPE_MEAL = "meal"
        const val TYPE_CUSTOM_SUPPLEMENT = "custom_supplement"
        const val TYPE_CUSTOM_FOOD = "custom_food"

        private const val PREFS_ALARM_REGISTRY = "coremetric_scheduled_custom_alarms"
        private const val KEY_ACTIVE_REQUEST_CODES = "active_custom_request_codes"
        private const val KEY_ACTIVE_CUSTOM_RECORDS = "active_custom_alarm_records"
        private const val PREFS_DELIVERY_LEDGER = "coremetric_reminder_delivery_ledger"

        private const val REQ_WORKOUT_REMINDER = 4101
        private const val REQ_HYDRATION_REMINDER_MORNING = 4102
        private const val REQ_MEAL_REMINDER = 4103
        private const val REQ_HYDRATION_REMINDER_AFTERNOON = 4104

        private const val NOTIF_ID_REST_DONE = 5001
        private const val NOTIF_ID_HIIT_DONE = 5002
        private const val NOTIF_ID_TEST = 5003
        private const val NOTIF_ID_WORKOUT_REMINDER = 5101
        private const val NOTIF_ID_HYDRATION_REMINDER = 5102
        private const val NOTIF_ID_MEAL_REMINDER = 5103

        fun currentIsoDayOfWeek(calendar: Calendar = Calendar.getInstance()): Int {
            return ReminderOccurrenceReconciler.isoDayOfWeek(calendar)
        }

        fun shouldTriggerOnDay(daysCsv: String?, isoDay: Int): Boolean {
            if (daysCsv.isNullOrBlank()) return true
            val allowed = daysCsv.split(",")
                .mapNotNull { it.trim().toIntOrNull() }
                .filter { it in 1..7 }
                .toSet()
            return allowed.isEmpty() || isoDay in allowed
        }

        fun buildCustomAlarmUri(reminderId: String): Uri {
            return "coremetric://reminder/custom/${Uri.encode(reminderId)}".toUri()
        }

        fun buildBuiltinAlarmUri(type: String, requestCode: Int): Uri {
            return "coremetric://reminder/builtin/${Uri.encode(type)}/$requestCode".toUri()
        }

        fun buildReminderTapLaunchIntent(
            context: Context,
            payload: ReminderTapPayload
        ): Intent {
            return Intent(context, app.rynpace.github.MainActivity::class.java).apply {
                data = "coremetric://reminder-tap/${payload.destination.key}/${Uri.encode(payload.reminderId)}".toUri()
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(EXTRA_TAP_DESTINATION, payload.destination.key)
                putExtra(EXTRA_TAP_REMINDER_ID, payload.reminderId)
                putExtra(EXTRA_TAP_REMINDER_TITLE, payload.title)
                putExtra(EXTRA_TAP_REMINDER_NOTE, payload.note)
                putExtra(EXTRA_TAP_EVENT_TOKEN, payload.eventToken)
                payload.linkedHabitId?.takeIf { it > 0L }?.let { putExtra(EXTRA_TAP_LINKED_HABIT_ID, it) }
            }
        }

        /**
         * Extracts a [ReminderTapPayload] from a launch/new intent and optionally strips its
         * extras so configuration changes / activity recreation never replay a consumed tap (#137).
         */
        fun extractReminderTapPayload(
            intent: Intent?,
            consumeExtras: Boolean = true
        ): ReminderTapPayload? {
            if (intent == null) return null
            val destination = ReminderTapDestination.fromKey(intent.getStringExtra(EXTRA_TAP_DESTINATION))
                ?: return null
            val reminderId = intent.getStringExtra(EXTRA_TAP_REMINDER_ID).orEmpty()
            val title = intent.getStringExtra(EXTRA_TAP_REMINDER_TITLE).orEmpty()
            val note = intent.getStringExtra(EXTRA_TAP_REMINDER_NOTE).orEmpty()
            val linkedHabitId = intent.getLongExtra(EXTRA_TAP_LINKED_HABIT_ID, -1L).takeIf { it > 0L }
            val token = intent.getStringExtra(EXTRA_TAP_EVENT_TOKEN).orEmpty()
                .ifBlank { "${destination.key}_${reminderId}_${System.nanoTime()}" }
            if (consumeExtras) {
                intent.removeExtra(EXTRA_TAP_DESTINATION)
                intent.removeExtra(EXTRA_TAP_REMINDER_ID)
                intent.removeExtra(EXTRA_TAP_REMINDER_TITLE)
                intent.removeExtra(EXTRA_TAP_REMINDER_NOTE)
                intent.removeExtra(EXTRA_TAP_EVENT_TOKEN)
                intent.removeExtra(EXTRA_TAP_LINKED_HABIT_ID)
            }
            return ReminderTapPayload(
                destination = destination,
                reminderId = reminderId,
                title = title,
                note = note,
                eventToken = token,
                linkedHabitId = linkedHabitId
            )
        }
    }

    fun getLastDeliveredDateKey(ledgerKey: String): String? {
        val prefs = context.getSharedPreferences(PREFS_DELIVERY_LEDGER, Context.MODE_PRIVATE)
        return prefs.getString(ledgerKey, null)?.takeIf { it.isNotBlank() }
    }

    fun markOccurrenceDelivered(ledgerKey: String, dateKey: String) {
        val prefs = context.getSharedPreferences(PREFS_DELIVERY_LEDGER, Context.MODE_PRIVATE)
        prefs.edit { putString(ledgerKey, dateKey) }
    }

    fun clearDeliveredRecord(ledgerKey: String) {
        val prefs = context.getSharedPreferences(PREFS_DELIVERY_LEDGER, Context.MODE_PRIVATE)
        prefs.edit { remove(ledgerKey) }
    }

    fun createChannels() {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return

        val workoutChannel = NotificationChannel(
            CoreMetricNotificationChannels.CHANNEL_WORKOUT_ALERTS,
            "Workout & Timer Alerts",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Rest timer completions, HIIT alerts, and daily training reminders."
        }

        val hydrationChannel = NotificationChannel(
            CoreMetricNotificationChannels.CHANNEL_HYDRATION_REMINDERS,
            "Hydration Reminders",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Gentle reminders to hit your daily water intake target."
        }

        val mealChannel = NotificationChannel(
            CoreMetricNotificationChannels.CHANNEL_MEAL_REMINDERS,
            "Meal & Food Reminders",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Timed food, snack, and meal reminders to stay on top of your nutrition."
        }

        val supplementChannel = NotificationChannel(
            CoreMetricNotificationChannels.CHANNEL_SUPPLEMENT_REMINDERS,
            "Supplement Reminders",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Timed daily alerts for magnesium, multivitamins, creatine, and custom supplements."
        }

        manager.createNotificationChannel(workoutChannel)
        manager.createNotificationChannel(hydrationChannel)
        manager.createNotificationChannel(mealChannel)
        manager.createNotificationChannel(supplementChannel)
    }

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }

    fun sendRestCompleteNotification(exerciseName: String?) {
        val body = if (exerciseName.isNullOrBlank()) {
            "Rest interval complete — time for your next set!"
        } else {
            "Rest complete — ready for your next set of $exerciseName."
        }
        postNotification(
            channelId = CoreMetricNotificationChannels.CHANNEL_WORKOUT_ALERTS,
            notificationId = NOTIF_ID_REST_DONE,
            title = "Rest Complete",
            body = body,
            tapPayload = ReminderTapPayload(
                destination = ReminderTapDestination.WORKOUT,
                reminderId = "rest_timer",
                title = exerciseName?.takeIf { it.isNotBlank() } ?: "Rest Complete"
            )
        )
    }

    fun sendHiitCompleteNotification(protocolLabel: String) {
        postNotification(
            channelId = CoreMetricNotificationChannels.CHANNEL_WORKOUT_ALERTS,
            notificationId = NOTIF_ID_HIIT_DONE,
            title = "$protocolLabel Session Finished",
            body = "Great work! Your interval timer is complete.",
            tapPayload = ReminderTapPayload(
                destination = ReminderTapDestination.WORKOUT,
                reminderId = "hiit_timer",
                title = protocolLabel
            )
        )
    }

    fun sendTestNotification(): Boolean {
        if (!hasNotificationPermission()) return false
        createChannels()
        postNotification(
            channelId = CoreMetricNotificationChannels.CHANNEL_WORKOUT_ALERTS,
            notificationId = NOTIF_ID_TEST,
            title = "Rynpace Notifications Active",
            body = "Rest alerts, hydration check-ins, and supplement & food reminders are ready."
        )
        return true
    }

    fun sendCustomReminderPreview(reminder: CustomTimedReminder): Boolean {
        if (!hasNotificationPermission()) return false
        createChannels()
        postCustomReminderNotification(
            category = reminder.category,
            title = reminder.title,
            note = reminder.note,
            notificationId = reminder.notificationId,
            reminderId = reminder.id
        )
        return true
    }

    fun postReminderNotification(type: String) {
        createChannels()
        when (type) {
            TYPE_WEIGH_IN -> postNotification(
                CoreMetricNotificationChannels.CHANNEL_WORKOUT_ALERTS, 5105,
                "Daily check-in", "Open Stats to log a measurement.",
                ReminderTapPayload(destination = ReminderTapDestination.WEIGH_IN, reminderId = "builtin_weigh_in", title = "Daily check-in")
            )
            TYPE_WORKOUT -> postNotification(
                channelId = CoreMetricNotificationChannels.CHANNEL_WORKOUT_ALERTS,
                notificationId = NOTIF_ID_WORKOUT_REMINDER,
                title = "Time to Train",
                body = "Your scheduled Rynpace workout reminder — let's log some sets!",
                tapPayload = ReminderTapPayload(
                    destination = ReminderTapDestination.WORKOUT,
                    reminderId = "builtin_workout",
                    title = "Daily Workout"
                )
            )
            TYPE_HYDRATION -> postNotification(
                channelId = CoreMetricNotificationChannels.CHANNEL_HYDRATION_REMINDERS,
                notificationId = NOTIF_ID_HYDRATION_REMINDER,
                title = "Hydration Check-In",
                body = "Take a sip of water and log it in Fuel to stay on target.",
                tapPayload = ReminderTapPayload(
                    destination = ReminderTapDestination.HYDRATION,
                    reminderId = "builtin_hydration",
                    title = "Hydration Check-In"
                )
            )
            TYPE_MEAL -> postNotification(
                channelId = CoreMetricNotificationChannels.CHANNEL_MEAL_REMINDERS,
                notificationId = NOTIF_ID_MEAL_REMINDER,
                title = "Log Your Meals",
                body = "Scan a barcode or search foods to keep your macros and streak up to date.",
                tapPayload = ReminderTapPayload(
                    destination = ReminderTapDestination.MEAL,
                    reminderId = "builtin_meal",
                    title = "Log Your Meals"
                )
            )
        }
    }

    fun postCustomReminderNotification(
        category: ReminderCategory,
        title: String,
        note: String,
        notificationId: Int,
        reminderId: String = "",
        linkedHabitId: Long? = null
    ) {
        createChannels()
        val cleanTitle = title.trim().ifBlank {
            if (category == ReminderCategory.SUPPLEMENT) "Supplement Check-In" else "Food Reminder"
        }
        val cleanNote = note.trim()
        val (channelId, notifTitle, notifBody) = when (category) {
            ReminderCategory.SUPPLEMENT -> Triple(
                CoreMetricNotificationChannels.CHANNEL_SUPPLEMENT_REMINDERS,
                "Supplement Time: $cleanTitle",
                if (cleanNote.isNotBlank()) {
                    "$cleanNote • Tap to check it off in Rynpace."
                } else {
                    "Time to take $cleanTitle and keep your streak going."
                }
            )
            ReminderCategory.FOOD -> Triple(
                CoreMetricNotificationChannels.CHANNEL_MEAL_REMINDERS,
                "Food Reminder: $cleanTitle",
                if (cleanNote.isNotBlank()) {
                    "$cleanNote • Tap to log it in Fuel."
                } else {
                    "Scheduled nutrition check-in: $cleanTitle."
                }
            )
        }
        val destination = when (category) {
            ReminderCategory.SUPPLEMENT -> ReminderTapDestination.CUSTOM_SUPPLEMENT
            ReminderCategory.FOOD -> ReminderTapDestination.CUSTOM_FOOD
        }
        postNotification(
            channelId = channelId,
            notificationId = notificationId,
            title = notifTitle,
            body = notifBody,
            tapPayload = ReminderTapPayload(
                destination = destination,
                reminderId = reminderId.ifBlank { "custom_$notificationId" },
                title = cleanTitle,
                note = cleanNote,
                linkedHabitId = linkedHabitId?.takeIf { it > 0L }
            )
        )
    }

    fun syncScheduledReminders(
        prefs: UserPreferences,
        nowEpochMs: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ) {
        createChannels()
        val customReminders = CustomReminderCodec.ensureUniqueSlotIds(
            CustomReminderCodec.decode(prefs.customRemindersJson)
        )
        neutral = prefs.privacy.neutral || prefs.privacyLockEnabled || prefs.hideWeightGoal || prefs.privacy.hideCalories
        if (prefs.notificationsEnabled && prefs.privacy.weighIn) {
            scheduleBuiltinReminder(REQ_WEIGH_IN, TYPE_WEIGH_IN, prefs.privacy.weighHour, 0, nowEpochMs, timeZone)
        } else cancelReminder(REQ_WEIGH_IN, TYPE_WEIGH_IN)
        if (!prefs.notificationsEnabled) {
            cancelReminder(REQ_WORKOUT_REMINDER, TYPE_WORKOUT)
            cancelReminder(REQ_HYDRATION_REMINDER_MORNING, TYPE_HYDRATION)
            cancelReminder(REQ_HYDRATION_REMINDER_AFTERNOON, TYPE_HYDRATION)
            cancelReminder(REQ_MEAL_REMINDER, TYPE_MEAL)
            cancelAllTrackedCustomReminders()
            return
        }

        if (prefs.workoutReminderEnabled) {
            scheduleBuiltinReminder(
                requestCode = REQ_WORKOUT_REMINDER,
                type = TYPE_WORKOUT,
                hourOfDay = prefs.workoutReminderHour,
                minute = 0,
                nowEpochMs = nowEpochMs,
                timeZone = timeZone
            )
        } else {
            cancelReminder(REQ_WORKOUT_REMINDER, TYPE_WORKOUT)
        }

        if (prefs.hydrationReminderEnabled) {
            scheduleBuiltinReminder(
                requestCode = REQ_HYDRATION_REMINDER_MORNING,
                type = TYPE_HYDRATION,
                hourOfDay = 10,
                minute = 30,
                nowEpochMs = nowEpochMs,
                timeZone = timeZone
            )
            scheduleBuiltinReminder(
                requestCode = REQ_HYDRATION_REMINDER_AFTERNOON,
                type = TYPE_HYDRATION,
                hourOfDay = 16,
                minute = 30,
                nowEpochMs = nowEpochMs,
                timeZone = timeZone
            )
        } else {
            cancelReminder(REQ_HYDRATION_REMINDER_MORNING, TYPE_HYDRATION)
            cancelReminder(REQ_HYDRATION_REMINDER_AFTERNOON, TYPE_HYDRATION)
        }

        if (prefs.mealReminderEnabled) {
            scheduleBuiltinReminder(
                requestCode = REQ_MEAL_REMINDER,
                type = TYPE_MEAL,
                hourOfDay = 13,
                minute = 0,
                nowEpochMs = nowEpochMs,
                timeZone = timeZone
            )
        } else {
            cancelReminder(REQ_MEAL_REMINDER, TYPE_MEAL)
        }

        syncCustomTimedReminders(customReminders, nowEpochMs, timeZone)
    }

    internal fun syncCustomTimedReminders(
        reminders: List<CustomTimedReminder>,
        nowEpochMs: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ) {
        val registry = context.getSharedPreferences(PREFS_ALARM_REGISTRY, Context.MODE_PRIVATE)
        val legacyCodes = registry.getStringSet(KEY_ACTIVE_REQUEST_CODES, emptySet()).orEmpty()
            .mapNotNull { it.toIntOrNull() }
            .toSet()
        val previousRecords = registry.getStringSet(KEY_ACTIVE_CUSTOM_RECORDS, emptySet()).orEmpty()

        val normalized = CustomReminderCodec.ensureUniqueSlotIds(reminders)
        val activeReminders = normalized.filter { it.enabled && it.title.isNotBlank() }
        val activeRecords = activeReminders.map { encodeTrackedRecord(it.id, it.alarmRequestCode) }.toSet()

        // One-time cleanup of legacy hash-only alarms (no data URI) so migration never leaves duplicates (#130)
        legacyCodes.forEach { legacyCode ->
            cancelLegacyCustomReminderByCode(legacyCode)
        }

        // Cancel only reminders that were deleted, disabled, or changed request code
        (previousRecords - activeRecords).forEach { encoded ->
            decodeTrackedRecord(encoded)?.let { (remId, reqCode) ->
                cancelCustomReminderByIdentity(remId, reqCode)
            }
        }

        // Schedule or refresh every active custom supplement / food reminder with its own distinct identity
        activeReminders.forEach { reminder ->
            scheduleCustomTimedReminder(reminder, nowEpochMs = nowEpochMs, timeZone = timeZone)
        }

        registry.edit {
            remove(KEY_ACTIVE_REQUEST_CODES)
            putStringSet(KEY_ACTIVE_CUSTOM_RECORDS, activeRecords)
        }
    }

    private fun cancelAllTrackedCustomReminders() {
        val registry = context.getSharedPreferences(PREFS_ALARM_REGISTRY, Context.MODE_PRIVATE)
        val legacyCodes = registry.getStringSet(KEY_ACTIVE_REQUEST_CODES, emptySet()).orEmpty()
            .mapNotNull { it.toIntOrNull() }
        legacyCodes.forEach { code -> cancelLegacyCustomReminderByCode(code) }

        val previousRecords = registry.getStringSet(KEY_ACTIVE_CUSTOM_RECORDS, emptySet()).orEmpty()
        previousRecords.forEach { encoded ->
            decodeTrackedRecord(encoded)?.let { (remId, reqCode) ->
                cancelCustomReminderByIdentity(remId, reqCode)
            }
        }
        registry.edit {
            remove(KEY_ACTIVE_REQUEST_CODES)
            remove(KEY_ACTIVE_CUSTOM_RECORDS)
        }
    }

    internal fun scheduleCustomTimedReminder(
        reminder: CustomTimedReminder,
        nowEpochMs: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
        explicitTriggerEpochMs: Long? = null
    ): Long {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return 0L
        val pendingIntent = buildCustomReminderPendingIntent(reminder)
        val ledgerKey = customLedgerKey(reminder.id)
        val triggerAtMs = explicitTriggerEpochMs ?: ReminderOccurrenceReconciler.computeNextTriggerTimeMillis(
            hour = reminder.hour,
            minute = reminder.minute,
            allowedIsoDays = reminder.daysOfWeek,
            nowEpochMs = nowEpochMs,
            timeZone = timeZone,
            skipDateKey = getLastDeliveredDateKey(ledgerKey)
        )
        scheduleInexactSingleAlarm(alarmManager, triggerAtMs, pendingIntent)
        return triggerAtMs
    }

    internal fun scheduleNextCustomOccurrenceFromIntent(
        sourceIntent: Intent,
        nextTriggerEpochMs: Long
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val reminderId = sourceIntent.getStringExtra(EXTRA_REMINDER_ID).orEmpty()
        val reqCode = sourceIntent.getIntExtra(EXTRA_REMINDER_ALARM_REQ_CODE, 0)
        if (reminderId.isBlank() || reqCode <= 0) return
        val nextIntent = Intent(context, app.rynpace.github.data.platform.CoreMetricReminderReceiver::class.java).apply {
            data = buildCustomAlarmUri(reminderId)
            putExtra(EXTRA_REMINDER_TYPE, sourceIntent.getStringExtra(EXTRA_REMINDER_TYPE))
            putExtra(EXTRA_REMINDER_ID, reminderId)
            putExtra(EXTRA_REMINDER_TITLE, sourceIntent.getStringExtra(EXTRA_REMINDER_TITLE))
            putExtra(EXTRA_REMINDER_NOTE, sourceIntent.getStringExtra(EXTRA_REMINDER_NOTE))
            putExtra(EXTRA_REMINDER_NOTIF_ID, sourceIntent.getIntExtra(EXTRA_REMINDER_NOTIF_ID, 70001))
            putExtra(EXTRA_REMINDER_DAYS_CSV, sourceIntent.getStringExtra(EXTRA_REMINDER_DAYS_CSV))
            putExtra(EXTRA_REMINDER_HOUR, sourceIntent.getIntExtra(EXTRA_REMINDER_HOUR, 8))
            putExtra(EXTRA_REMINDER_MINUTE, sourceIntent.getIntExtra(EXTRA_REMINDER_MINUTE, 0))
            putExtra(EXTRA_REMINDER_ALARM_REQ_CODE, reqCode)
            val linkedHabitId = sourceIntent.getLongExtra(EXTRA_REMINDER_LINKED_HABIT_ID, -1L)
            if (linkedHabitId > 0L) {
                putExtra(EXTRA_REMINDER_LINKED_HABIT_ID, linkedHabitId)
            }
        }
        val pi = PendingIntent.getBroadcast(
            context,
            reqCode,
            nextIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        scheduleInexactSingleAlarm(alarmManager, nextTriggerEpochMs, pi)
    }

    private fun cancelLegacyCustomReminderByCode(requestCode: Int) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, app.rynpace.github.data.platform.CoreMetricReminderReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        alarmManager.cancel(pendingIntent)
        pendingIntent.cancel()
    }

    private fun cancelCustomReminderByIdentity(reminderId: String, requestCode: Int) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, app.rynpace.github.data.platform.CoreMetricReminderReceiver::class.java).apply {
            data = buildCustomAlarmUri(reminderId)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        alarmManager.cancel(pendingIntent)
        pendingIntent.cancel()
    }

    internal fun buildCustomReminderPendingIntent(reminder: CustomTimedReminder): PendingIntent {
        val type = when (reminder.category) {
            ReminderCategory.SUPPLEMENT -> TYPE_CUSTOM_SUPPLEMENT
            ReminderCategory.FOOD -> TYPE_CUSTOM_FOOD
        }
        val intent = Intent(context, app.rynpace.github.data.platform.CoreMetricReminderReceiver::class.java).apply {
            // Distinct Intent.data guarantees PendingIntent filter-equality separation even across edits (#130)
            data = buildCustomAlarmUri(reminder.id)
            putExtra(EXTRA_REMINDER_TYPE, type)
            putExtra(EXTRA_REMINDER_ID, reminder.id)
            putExtra(EXTRA_REMINDER_TITLE, reminder.title)
            putExtra(EXTRA_REMINDER_NOTE, reminder.note)
            putExtra(EXTRA_REMINDER_NOTIF_ID, reminder.notificationId)
            putExtra(EXTRA_REMINDER_DAYS_CSV, reminder.daysOfWeek.sorted().joinToString(","))
            putExtra(EXTRA_REMINDER_HOUR, reminder.hour.coerceIn(0, 23))
            putExtra(EXTRA_REMINDER_MINUTE, reminder.minute.coerceIn(0, 59))
            putExtra(EXTRA_REMINDER_ALARM_REQ_CODE, reminder.alarmRequestCode)
            reminder.linkedHabitId?.takeIf { it > 0L }?.let { putExtra(EXTRA_REMINDER_LINKED_HABIT_ID, it) }
        }
        return PendingIntent.getBroadcast(
            context,
            reminder.alarmRequestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun scheduleBuiltinReminder(
        requestCode: Int,
        type: String,
        hourOfDay: Int,
        minute: Int,
        nowEpochMs: Long,
        timeZone: TimeZone
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pendingIntent = buildReminderPendingIntent(requestCode, type, hourOfDay, minute)
        val ledgerKey = builtinLedgerKey(type, requestCode)
        val triggerAtMs = ReminderOccurrenceReconciler.computeNextTriggerTimeMillis(
            hour = hourOfDay,
            minute = minute,
            allowedIsoDays = CustomTimedReminder.ALL_DAYS,
            nowEpochMs = nowEpochMs,
            timeZone = timeZone,
            skipDateKey = getLastDeliveredDateKey(ledgerKey)
        )
        scheduleInexactSingleAlarm(alarmManager, triggerAtMs, pendingIntent)
    }

    internal fun scheduleNextBuiltinOccurrenceFromIntent(
        sourceIntent: Intent,
        nextTriggerEpochMs: Long
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val type = sourceIntent.getStringExtra(EXTRA_REMINDER_TYPE) ?: return
        val reqCode = sourceIntent.getIntExtra(EXTRA_REMINDER_ALARM_REQ_CODE, 0)
        if (reqCode <= 0) return
        val hour = sourceIntent.getIntExtra(EXTRA_REMINDER_HOUR, 12)
        val minute = sourceIntent.getIntExtra(EXTRA_REMINDER_MINUTE, 0)
        val pi = buildReminderPendingIntent(reqCode, type, hour, minute)
        scheduleInexactSingleAlarm(alarmManager, nextTriggerEpochMs, pi)
    }

    private fun cancelReminder(requestCode: Int, type: String) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        // Cancel both current URI-scoped alarm and legacy URI-less alarm
        val uriIntent = Intent(context, app.rynpace.github.data.platform.CoreMetricReminderReceiver::class.java).apply {
            data = buildBuiltinAlarmUri(type, requestCode)
            putExtra(EXTRA_REMINDER_TYPE, type)
        }
        PendingIntent.getBroadcast(
            context,
            requestCode,
            uriIntent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )?.let {
            alarmManager.cancel(it)
            it.cancel()
        }
        val legacyIntent = Intent(context, app.rynpace.github.data.platform.CoreMetricReminderReceiver::class.java).apply {
            putExtra(EXTRA_REMINDER_TYPE, type)
        }
        PendingIntent.getBroadcast(
            context,
            requestCode,
            legacyIntent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )?.let {
            alarmManager.cancel(it)
            it.cancel()
        }
    }

    private fun buildReminderPendingIntent(
        requestCode: Int,
        type: String,
        hourOfDay: Int,
        minute: Int
    ): PendingIntent {
        val intent = Intent(context, app.rynpace.github.data.platform.CoreMetricReminderReceiver::class.java).apply {
            data = buildBuiltinAlarmUri(type, requestCode)
            putExtra(EXTRA_REMINDER_TYPE, type)
            putExtra(EXTRA_REMINDER_HOUR, hourOfDay.coerceIn(0, 23))
            putExtra(EXTRA_REMINDER_MINUTE, minute.coerceIn(0, 59))
            putExtra(EXTRA_REMINDER_ALARM_REQ_CODE, requestCode)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /**
     * Policy-compliant inexact alarm scheduling (requires NO exact-alarm special permission).
     * Uses `setAndAllowWhileIdle` for reliable Doze delivery while staying inexact.
     */
    private fun scheduleInexactSingleAlarm(
        alarmManager: AlarmManager,
        triggerAtMs: Long,
        pendingIntent: PendingIntent
    ) {
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pendingIntent)
    }

    internal var neutral = false

    private fun postNotification(
        channelId: String,
        notificationId: Int,
        title: String,
        body: String,
        tapPayload: ReminderTapPayload? = null
    ) {
        if (!hasNotificationPermission()) return
        createChannels()

        val launchIntent = if (tapPayload != null) {
            buildReminderTapLaunchIntent(context, tapPayload)
        } else {
            Intent(context, app.rynpace.github.MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_coremetric)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentTitle(if (neutral) "Rynpace" else title)
            .setContentText(if (neutral) "Open Rynpace to continue." else body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(if (neutral) "Open Rynpace to continue." else body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .build()

        val canNotify = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (canNotify) {
            try {
                NotificationManagerCompat.from(context).notify(notificationId, notification)
            } catch (_: SecurityException) {
                // Gracefully ignore if notification permission was revoked concurrently
            }
        }
    }

    internal fun customLedgerKey(reminderId: String): String = "custom_$reminderId"
    internal fun builtinLedgerKey(type: String, requestCode: Int): String = "builtin_${type}_$requestCode"

    private fun encodeTrackedRecord(id: String, requestCode: Int): String = "$requestCode|$id"

    private fun decodeTrackedRecord(encoded: String): Pair<String, Int>? {
        val sep = encoded.indexOf('|')
        if (sep <= 0 || sep >= encoded.lastIndex) return null
        val reqCode = encoded.substring(0, sep).toIntOrNull() ?: return null
        val remId = encoded.substring(sep + 1)
        return remId to reqCode
    }
}

open class CoreMetricReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null) return
        val pending = goAsync()
        val app = context.applicationContext
        val received = System.currentTimeMillis()
        val zone = TimeZone.getDefault()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val prefs = try {
                    withTimeoutOrNull(7_000) { UserPreferencesRepository(app).preferencesFlow.first() }
                } catch (cancel: kotlinx.coroutines.CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    null
                }
                // Reconcile once even when settings are temporarily unavailable. Never show
                // the alarm's private extras until its notification policy can be read.
                handleReceive(app, intent, received, zone, prefs, suppress = prefs == null)
            } finally {
                pending?.finish()
            }
        }
    }

    internal fun handleReceive(
        context: Context,
        intent: Intent?,
        nowEpochMs: Long,
        timeZone: TimeZone,
        prefs: UserPreferences? = null,
        suppress: Boolean = false
    ): ReconciledReminderOccurrence? {
        val type = intent?.getStringExtra(NotificationHelper.EXTRA_REMINDER_TYPE) ?: return null
        val helper = NotificationHelper(context.applicationContext)
        if (prefs != null) {
            if (!prefs.notificationsEnabled || (type == NotificationHelper.TYPE_WEIGH_IN && !prefs.privacy.weighIn)) return null
            helper.neutral = prefs.privacy.neutral || prefs.privacyLockEnabled || prefs.hideWeightGoal || prefs.privacy.hideCalories
        }
        val hour = Calendar.getInstance(timeZone).apply { timeInMillis = nowEpochMs }.get(Calendar.HOUR_OF_DAY)
        val muted = suppress || prefs?.privacy?.mutedAt(hour) == true
        return when (type) {
            NotificationHelper.TYPE_CUSTOM_SUPPLEMENT,
            NotificationHelper.TYPE_CUSTOM_FOOD -> {
                val reminderId = intent.getStringExtra(NotificationHelper.EXTRA_REMINDER_ID).orEmpty()
                val daysCsv = intent.getStringExtra(NotificationHelper.EXTRA_REMINDER_DAYS_CSV)
                val allowedDays = ReminderOccurrenceReconciler.parseAllowedDays(daysCsv)
                val hasExplicitSchedule = intent.hasExtra(NotificationHelper.EXTRA_REMINDER_HOUR) &&
                    intent.hasExtra(NotificationHelper.EXTRA_REMINDER_MINUTE)
                val scheduledHour = intent.getIntExtra(NotificationHelper.EXTRA_REMINDER_HOUR, 8)
                val scheduledMinute = intent.getIntExtra(NotificationHelper.EXTRA_REMINDER_MINUTE, 0)

                val ledgerKey = helper.customLedgerKey(
                    reminderId.ifBlank {
                        intent.getIntExtra(NotificationHelper.EXTRA_REMINDER_NOTIF_ID, 70001).toString()
                    }
                )
                val reconciled = if (hasExplicitSchedule) {
                    ReminderOccurrenceReconciler.reconcileDelivery(
                        scheduledHour = scheduledHour,
                        scheduledMinute = scheduledMinute,
                        allowedIsoDays = allowedDays,
                        receivedAtEpochMs = nowEpochMs,
                        lastDeliveredDateKey = helper.getLastDeliveredDateKey(ledgerKey),
                        timeZone = timeZone
                    )
                } else {
                    val cal = Calendar.getInstance(timeZone).apply { timeInMillis = nowEpochMs }
                    val todayKey = ReminderOccurrenceReconciler.formatDateKey(cal)
                    val todayIso = ReminderOccurrenceReconciler.isoDayOfWeek(cal)
                    val allowed = todayIso in allowedDays && helper.getLastDeliveredDateKey(ledgerKey) != todayKey
                    ReconciledReminderOccurrence(
                        shouldDeliver = allowed,
                        intendedDateKey = todayKey,
                        intendedIsoDay = todayIso,
                        nextTriggerEpochMs = nowEpochMs + AlarmManager.INTERVAL_DAY,
                        reason = if (allowed) "deliver" else "skipped"
                    )
                }

                if (!muted && reconciled.shouldDeliver) {
                    reconciled.intendedDateKey?.let { helper.markOccurrenceDelivered(ledgerKey, it) }
                    val category = if (type == NotificationHelper.TYPE_CUSTOM_SUPPLEMENT) {
                        ReminderCategory.SUPPLEMENT
                    } else {
                        ReminderCategory.FOOD
                    }
                    val title = intent.getStringExtra(NotificationHelper.EXTRA_REMINDER_TITLE).orEmpty()
                    val note = intent.getStringExtra(NotificationHelper.EXTRA_REMINDER_NOTE).orEmpty()
                    val notifId = intent.getIntExtra(NotificationHelper.EXTRA_REMINDER_NOTIF_ID, 70001)
                    val linkedHabitId = intent.getLongExtra(NotificationHelper.EXTRA_REMINDER_LINKED_HABIT_ID, -1L)
                        .takeIf { it > 0L }
                    helper.postCustomReminderNotification(
                        category = category,
                        title = title,
                        note = note,
                        notificationId = notifId,
                        reminderId = reminderId,
                        linkedHabitId = linkedHabitId
                    )
                }
                if (hasExplicitSchedule) {
                    helper.scheduleNextCustomOccurrenceFromIntent(intent, reconciled.nextTriggerEpochMs)
                }
                if (muted) reconciled.copy(shouldDeliver = false, reason = "muted") else reconciled
            }
            else -> {
                val reqCode = intent.getIntExtra(NotificationHelper.EXTRA_REMINDER_ALARM_REQ_CODE, 0)
                val hasExplicitSchedule = reqCode > 0 &&
                    intent.hasExtra(NotificationHelper.EXTRA_REMINDER_HOUR) &&
                    intent.hasExtra(NotificationHelper.EXTRA_REMINDER_MINUTE)
                if (hasExplicitSchedule) {
                    val ledgerKey = helper.builtinLedgerKey(type, reqCode)
                    val reconciled = ReminderOccurrenceReconciler.reconcileDelivery(
                        scheduledHour = intent.getIntExtra(NotificationHelper.EXTRA_REMINDER_HOUR, 12),
                        scheduledMinute = intent.getIntExtra(NotificationHelper.EXTRA_REMINDER_MINUTE, 0),
                        allowedIsoDays = CustomTimedReminder.ALL_DAYS,
                        receivedAtEpochMs = nowEpochMs,
                        lastDeliveredDateKey = helper.getLastDeliveredDateKey(ledgerKey),
                        timeZone = timeZone
                    )
                    if (!muted && reconciled.shouldDeliver) {
                        reconciled.intendedDateKey?.let { helper.markOccurrenceDelivered(ledgerKey, it) }
                        helper.postReminderNotification(type)
                    }
                    helper.scheduleNextBuiltinOccurrenceFromIntent(intent, reconciled.nextTriggerEpochMs)
                    if (muted) reconciled.copy(shouldDeliver = false, reason = "muted") else reconciled
                } else {
                    if (!muted) helper.postReminderNotification(type)
                    null
                }
            }
        }
    }
}

/**
 * Re-registers all scheduled workout, hydration, meal, supplement, and food alarms
 * after a device reboot, app update, or time/timezone change.
 */
open class CoreMetricBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED &&
            action != Intent.ACTION_TIME_CHANGED &&
            action != Intent.ACTION_TIMEZONE_CHANGED
        ) {
            return
        }
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        val errorHandler = CoroutineExceptionHandler { _, throwable ->
            Log.w("CoreMetricBootReceiver", "Failed to reschedule reminders on $action", throwable)
        }
        CoroutineScope(SupervisorJob() + Dispatchers.IO + errorHandler).launch {
            try {
                withTimeout(8_000L) {
                    val prefs = UserPreferencesRepository(appContext).preferencesFlow.first()
                    NotificationHelper(appContext).syncScheduledReminders(prefs)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
