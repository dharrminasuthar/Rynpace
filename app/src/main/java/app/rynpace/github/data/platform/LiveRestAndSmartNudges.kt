package app.rynpace.github.data.platform

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.rynpace.github.MainActivity
import app.rynpace.github.R
import app.rynpace.github.data.preferences.ReminderPrivacy
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlin.math.roundToInt

enum class RestTimerNotificationCommand {
    ADD_30S,
    SKIP,
}

/**
 * In-process command bus connecting lock-screen notification action buttons (+30s / Skip)
 * to the active [app.rynpace.github.ui.workout.WorkoutViewModel].
 */
object RestTimerNotificationBus {
    private val _commands = MutableSharedFlow<RestTimerNotificationCommand>(extraBufferCapacity = 8)
    val commands: SharedFlow<RestTimerNotificationCommand> = _commands.asSharedFlow()

    fun emit(command: RestTimerNotificationCommand) {
        _commands.tryEmit(command)
    }
}

/**
 * Non-exported receiver for lock-screen rest timer notification actions (+30s / Skip).
 */
class RestTimerActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_REST_ADD_30S -> RestTimerNotificationBus.emit(RestTimerNotificationCommand.ADD_30S)
            ACTION_REST_SKIP -> {
                LiveRestTimerNotifier.cancel(context)
                RestTimerNotificationBus.emit(RestTimerNotificationCommand.SKIP)
            }
        }
    }

    companion object {
        const val ACTION_REST_ADD_30S = "app.rynpace.github.action.REST_TIMER_ADD_30S"
        const val ACTION_REST_SKIP = "app.rynpace.github.action.REST_TIMER_SKIP"
    }
}

/**
 * Displays a silent, ongoing lock-screen countdown notification with +30s and Skip buttons
 * so athletes can track recovery while switching apps or with the phone screen locked.
 */
object LiveRestTimerNotifier {
    const val CHANNEL_REST_LIVE = "rynpace_rest_timer_live"
    const val NOTIF_ID_REST_LIVE = 5199

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL_REST_LIVE) == null) {
                val channel = NotificationChannel(
                    CHANNEL_REST_LIVE,
                    "Live Rest Timer",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "Ongoing silent lock-screen countdown with +30s and Skip controls."
                    setShowBadge(false)
                    setSound(null, null)
                    enableVibration(false)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    fun showOrUpdate(
        context: Context,
        secondsLeft: Int,
        exerciseName: String?,
        isPaused: Boolean,
    ) {
        if (secondsLeft <= 0) {
            cancel(context)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val appContext = context.applicationContext
        ensureChannel(appContext)

        val openIntent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(NotificationHelper.EXTRA_TAP_DESTINATION, ReminderTapDestination.WORKOUT.key)
            putExtra(NotificationHelper.EXTRA_TAP_REMINDER_ID, "rest_timer_live")
        }
        val openPending = PendingIntent.getActivity(
            appContext,
            5190,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val add30Intent = Intent(appContext, RestTimerActionReceiver::class.java).apply {
            action = RestTimerActionReceiver.ACTION_REST_ADD_30S
        }
        val add30Pending = PendingIntent.getBroadcast(
            appContext,
            5191,
            add30Intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val skipIntent = Intent(appContext, RestTimerActionReceiver::class.java).apply {
            action = RestTimerActionReceiver.ACTION_REST_SKIP
        }
        val skipPending = PendingIntent.getBroadcast(
            appContext,
            5192,
            skipIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val title = if (isPaused) {
            "Rest paused (${formatMmSs(secondsLeft)})"
        } else if (!exerciseName.isNullOrBlank()) {
            "Rest · $exerciseName"
        } else {
            "Rest Timer"
        }
        val body = if (isPaused) {
            "Tap to resume recovery timer"
        } else {
            "Next set in ${formatMmSs(secondsLeft)}"
        }

        val builder = NotificationCompat.Builder(appContext, CHANNEL_REST_LIVE)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(openPending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(0, "+30s", add30Pending)
            .addAction(0, "Skip", skipPending)

        if (!isPaused) {
            val endEpochMs = System.currentTimeMillis() + secondsLeft * 1_000L
            builder
                .setWhen(endEpochMs)
                .setShowWhen(true)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
        } else {
            builder.setShowWhen(false)
        }

        runCatching {
            NotificationManagerCompat.from(appContext).notify(NOTIF_ID_REST_LIVE, builder.build())
        }
    }

    fun cancel(context: Context) {
        runCatching {
            NotificationManagerCompat.from(context.applicationContext).cancel(NOTIF_ID_REST_LIVE)
        }
    }

    internal fun formatMmSs(seconds: Int): String {
        val clamped = seconds.coerceAtLeast(0)
        val mins = clamped / 60
        val secs = clamped % 60
        return "%d:%02d".format(mins, secs)
    }
}

enum class SmartNudgeType {
    PROTEIN_GAP,
    HYDRATION_PACE,
    SCHEDULED_WORKOUT,
}

data class SmartNudgeInput(
    val currentHour24: Int,
    val privacy: ReminderPrivacy,
    val caloriesConsumed: Int,
    val proteinConsumedG: Int,
    val proteinTargetG: Int,
    val waterMl: Int,
    val waterTargetMl: Int,
    val hasTrainedToday: Boolean,
    val scheduledRoutineName: String? = null,
)

data class SmartNudgeProposal(
    val type: SmartNudgeType,
    val title: String,
    val body: String,
    val destination: ReminderTapDestination,
)

/**
 * Quiet-hours-aware smart nudge evaluator. Never emits a nudge during muted hours,
 * and respects neutral-copy privacy mode.
 */
object SmartNudgeEngine {
    fun evaluate(input: SmartNudgeInput): SmartNudgeProposal? {
        if (input.privacy.mutedAt(input.currentHour24)) return null

        // 1. Evening protein-gap nudge (17:00..21:00) if user is actively logging meals
        if (input.currentHour24 in 17..21 && input.caloriesConsumed >= 300 && input.proteinTargetG >= 60) {
            val gap = input.proteinTargetG - input.proteinConsumedG
            val ratio = input.proteinConsumedG.toDouble() / input.proteinTargetG.toDouble()
            if (gap >= 25 && ratio < 0.70) {
                val neutral = input.privacy.neutral
                return SmartNudgeProposal(
                    type = SmartNudgeType.PROTEIN_GAP,
                    title = if (neutral) "Evening check-in" else "Protein gap: ${gap}g left",
                    body = if (neutral) {
                        "Open Rynpace to review today's diary."
                    } else {
                        "You're at ${input.proteinConsumedG}g / ${input.proteinTargetG}g protein — a shake or Greek yogurt closes the gap."
                    },
                    destination = ReminderTapDestination.MEAL,
                )
            }
        }

        // 2. Afternoon scheduled workout nudge (16:00..20:00)
        if (input.currentHour24 in 16..20 && !input.hasTrainedToday && !input.scheduledRoutineName.isNullOrBlank()) {
            val neutral = input.privacy.neutral
            return SmartNudgeProposal(
                type = SmartNudgeType.SCHEDULED_WORKOUT,
                title = if (neutral) "Daily reminder" else "Ready for ${input.scheduledRoutineName}?",
                body = if (neutral) {
                    "Open Rynpace to view your plan."
                } else {
                    "Today's ${input.scheduledRoutineName} session is queued — even 20 minutes keeps your streak alive."
                },
                destination = ReminderTapDestination.WORKOUT,
            )
        }

        // 3. Mid-day hydration pace nudge (11:00..19:00)
        if (input.currentHour24 in 11..19 && input.waterTargetMl >= 1000) {
            val ratio = input.waterMl.toDouble() / input.waterTargetMl.toDouble()
            if (ratio < 0.50) {
                val pct = (ratio * 100.0).roundToInt()
                val neutral = input.privacy.neutral
                return SmartNudgeProposal(
                    type = SmartNudgeType.HYDRATION_PACE,
                    title = if (neutral) "Hydration check" else "Hydration at $pct%",
                    body = if (neutral) {
                        "Tap to log a quick check-in."
                    } else {
                        "You're at ${input.waterMl} / ${input.waterTargetMl} mL — grab a glass (+250 mL) to stay on pace."
                    },
                    destination = ReminderTapDestination.HYDRATION,
                )
            }
        }

        return null
    }
}
