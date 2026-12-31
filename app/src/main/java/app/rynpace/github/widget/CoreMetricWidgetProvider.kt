package app.rynpace.github.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.text.TextPaint
import android.util.Log
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.edit
import app.rynpace.github.MainActivity
import app.rynpace.github.R
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.UnifiedFitnessIntelligence
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.local.HydrationLogEntity
import app.rynpace.github.data.preferences.UnitFormatters
import app.rynpace.github.data.preferences.UserPreferencesRepository
import app.rynpace.github.data.preferences.WaterUnit
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

enum class WidgetLayoutMode {
    COMPACT,
    STANDARD,
    EXPANDED
}

data class WidgetTelemetrySnapshot(
    val caloriesConsumed: Int,
    val calorieTarget: Int?,
    val waterMl: Int,
    val waterUnit: WaterUnit,
    val steps: Int,
    val readinessScore: Int?,
    val hideCalories: Boolean = false,
    val locked: Boolean = false,
    val proteinConsumedG: Int = 0,
    val proteinTargetG: Int? = null,
    val todayRoutineName: String? = null,
    val hasTrainedToday: Boolean = false,
)

/**
 * Glanceable Android Home Screen Widget showing today's Calories, Water, Steps,
 * and a 1-tap +Water quick-add button backed directly by local Room + DataStore.
 */
open class CoreMetricWidgetProvider : AppWidgetProvider() {

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.w(TAG, "Widget async operation failed", throwable)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        if (appWidgetIds.isEmpty()) return
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler).launch {
            try {
                withTimeout(BROADCAST_TIMEOUT_MS) {
                    updateWidgets(appContext, appWidgetManager, appWidgetIds)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler).launch {
            try {
                withTimeout(BROADCAST_TIMEOUT_MS) {
                    updateWidgets(
                        context = appContext,
                        appWidgetManager = appWidgetManager,
                        appWidgetIds = intArrayOf(appWidgetId),
                        optionsOverride = mapOf(appWidgetId to newOptions)
                    )
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_ADD_WATER) {
            val appContext = context.applicationContext
            val expectedToken = getOrCreateWidgetToken(appContext)
            val providedToken = intent.getStringExtra(EXTRA_WIDGET_TOKEN).orEmpty()
            val isAuthorized = providedToken.isNotEmpty() && MessageDigest.isEqual(
                expectedToken.toByteArray(Charsets.UTF_8),
                providedToken.toByteArray(Charsets.UTF_8)
            )
            if (!isAuthorized) return

            val pendingResult = goAsync()
            CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler).launch {
                try {
                    withTimeout(BROADCAST_TIMEOUT_MS) {
                        val prefs = UserPreferencesRepository(appContext).preferencesFlow.first()
                        if (prefs.privacyLockEnabled) return@withTimeout
                        val addMl = if (prefs.waterUnit == WaterUnit.OZ) 237 else 250
                        val db = CoreMetricDatabase.getInstance(appContext)
                        db.nutritionDao().insertHydration(
                            HydrationLogEntity(
                                dateKey = CoreMetricDomain.todayDateKey(),
                                amountMl = addMl,
                                timeLabel = CoreMetricDomain.currentTimeLabel()
                            )
                        )
                        val manager = AppWidgetManager.getInstance(appContext)
                        val ids = manager.getAppWidgetIds(
                            ComponentName(appContext, app.rynpace.github.widget.CoreMetricWidgetProvider::class.java)
                        )
                        if (ids.isNotEmpty()) {
                            updateWidgets(appContext, manager, ids)
                        }
                    }
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    private suspend fun updateWidgets(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
        optionsOverride: Map<Int, Bundle> = emptyMap()
    ) {
        val todayKey = CoreMetricDomain.todayDateKey()
        val db = CoreMetricDatabase.getInstance(context)
        val prefs = UserPreferencesRepository(context).preferencesFlow.first()

        val foodLogsToday = db.nutritionDao().getFoodLogsByDateOnce(todayKey)
        val calories = foodLogsToday.sumOf { it.calories }.roundToInt()
        val proteinConsumedG = foodLogsToday.sumOf { it.proteinG }.roundToInt()
        val profile = db.nutritionDao().getProfileOnce()
        val hasTrainedToday = db.workoutDao().hasWorkoutOnDate(todayKey) ||
            db.workoutDao().hasCardioOnDate(todayKey)
        val todayRoutineName = runCatching {
            val todayKeyShort = java.time.LocalDate.now().dayOfWeek.name.take(3)
                .lowercase().replaceFirstChar { it.uppercase() }
            val scheduled = runCatching {
                org.json.JSONObject(prefs.weeklySplitScheduleJson).optString(todayKeyShort).trim()
            }.getOrNull()?.takeIf { it.isNotBlank() && !it.equals("Rest", ignoreCase = true) }
            scheduled ?: db.workoutDao().getAllRoutinesOnce().firstOrNull()?.name
        }.getOrNull()
        val trainingDayBoost = if (prefs.trainingDayBoostEnabled && hasTrainedToday) prefs.trainingDayExtraKcal else 0
        val lutealBuffer = if (prefs.cycleTrackingEnabled) {
            UnifiedFitnessIntelligence.computeCycleGuidance(
                cycleLogs = db.wellnessDao().getAllCycleLogsOnce(),
                cycleLengthDays = prefs.cycleLengthDays,
                todayKey = todayKey
            )?.phase?.lutealKcalBuffer ?: 0
        } else 0
        val calorieTarget: Int? = profile?.let { it.calorieTarget + trainingDayBoost + lutealBuffer }
        val waterMl = db.nutritionDao().getHydrationByDateOnce(todayKey).sumOf { it.amountMl }
        val steps = db.wellnessDao().getStepsForDateOnce(todayKey)?.steps ?: 0
        val readiness = db.wellnessDao().observeReadinessForDate(todayKey).first()

        val snapshot = WidgetTelemetrySnapshot(
            caloriesConsumed = calories,
            calorieTarget = calorieTarget,
            waterMl = waterMl,
            waterUnit = prefs.waterUnit,
            steps = steps,
            hideCalories = prefs.privacy.hideCalories || prefs.privacyLockEnabled,
            locked = prefs.privacyLockEnabled,
            readinessScore = readiness?.readinessScore,
            proteinConsumedG = proteinConsumedG,
            proteinTargetG = profile?.proteinTargetG,
            todayRoutineName = todayRoutineName,
            hasTrainedToday = hasTrainedToday,
        )

        val openAppIntent = Intent(context, app.rynpace.github.MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openAppPendingIntent = PendingIntent.getActivity(
            context,
            100,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val addWaterIntent = Intent(context, app.rynpace.github.widget.CoreMetricWidgetProvider::class.java).apply {
            action = ACTION_ADD_WATER
            putExtra(EXTRA_WIDGET_TOKEN, getOrCreateWidgetToken(context))
        }
        val addWaterPendingIntent = if (prefs.privacyLockEnabled) PendingIntent.getActivity(
            context, 104, Intent(openAppIntent).putExtra(EXTRA_WIDGET_LAUNCH_ACTION, LAUNCH_ACTION_WATER),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        ) else PendingIntent.getBroadcast(
            context,
            101,
            addWaterIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val aiMealIntent = Intent(context, app.rynpace.github.MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_WIDGET_LAUNCH_ACTION, LAUNCH_ACTION_AI_MEAL)
        }
        val aiMealPendingIntent = PendingIntent.getActivity(
            context,
            102,
            aiMealIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val trainIntent = Intent(context, app.rynpace.github.MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_WIDGET_LAUNCH_ACTION, LAUNCH_ACTION_TRAIN)
        }
        val trainPendingIntent = PendingIntent.getActivity(
            context,
            103,
            trainIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        appWidgetIds.forEach { appWidgetId ->
            val options = optionsOverride[appWidgetId]
                ?: runCatching { appWidgetManager.getAppWidgetOptions(appWidgetId) }.getOrNull()
            val minWidthDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0) ?: 0
            val minHeightDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0) ?: 0
            val views = buildRemoteViews(
                context = context,
                snapshot = snapshot,
                minWidthDp = minWidthDp,
                minHeightDp = minHeightDp,
                openAppPendingIntent = openAppPendingIntent,
                addWaterPendingIntent = addWaterPendingIntent,
                aiMealPendingIntent = aiMealPendingIntent,
                trainPendingIntent = trainPendingIntent
            )
            synchronized(resetGuard) {
                if (!resetPending) appWidgetManager.updateAppWidget(appWidgetId, views)
            }
        }
    }

    companion object {
        private const val TAG = "CoreMetricWidget"
        private const val BROADCAST_TIMEOUT_MS = 8_000L
        const val ACTION_ADD_WATER = "com.example.widget.ACTION_ADD_WATER"
        const val EXTRA_WIDGET_LAUNCH_ACTION = "com.example.widget.EXTRA_LAUNCH_ACTION"
        const val EXTRA_WIDGET_REQUEST_ID = "com.example.widget.EXTRA_REQUEST_ID"
        const val LAUNCH_ACTION_AI_MEAL = "ai_meal"
        const val LAUNCH_ACTION_WATER = "review_water"
        const val LAUNCH_ACTION_TRAIN = "train"
        internal const val EXTRA_WIDGET_TOKEN = "com.example.widget.EXTRA_WIDGET_TOKEN"
        private const val PREFS_WIDGET_SECURITY = "coremetric_widget_security"
        private const val KEY_WIDGET_TOKEN = "widget_action_token"

        internal fun resolveLayoutMode(minWidthDp: Int, minHeightDp: Int): WidgetLayoutMode {
            if (minWidthDp in 1..219) return WidgetLayoutMode.COMPACT
            if (minHeightDp >= 160 && (minWidthDp == 0 || minWidthDp >= 220)) {
                return WidgetLayoutMode.EXPANDED
            }
            return WidgetLayoutMode.STANDARD
        }

        internal fun formatCaloriesForMode(
            calories: Int,
            target: Int?,
            mode: WidgetLayoutMode
        ): String {
            val formattedCal = String.format(Locale.US, "%,d", calories)
            if (target == null) return "$formattedCal kcal"
            return if (mode == WidgetLayoutMode.COMPACT && (calories >= 1000 || target >= 1000)) {
                "$formattedCal / $target"
            } else {
                "$formattedCal / ${String.format(Locale.US, "%,d", target)}"
            }
        }

        internal fun formatStepsForMode(steps: Int, mode: WidgetLayoutMode): String {
            return if (mode == WidgetLayoutMode.COMPACT && steps >= 10_000) {
                String.format(Locale.US, "%.1fk", steps / 1000.0)
            } else {
                String.format(Locale.US, "%,d", steps)
            }
        }

        internal fun buildRemoteViews(
            context: Context,
            snapshot: WidgetTelemetrySnapshot,
            minWidthDp: Int,
            minHeightDp: Int,
            openAppPendingIntent: PendingIntent? = null,
            addWaterPendingIntent: PendingIntent? = null,
            aiMealPendingIntent: PendingIntent? = null,
            trainPendingIntent: PendingIntent? = null
        ): RemoteViews {
            val mode = resolveLayoutMode(minWidthDp, minHeightDp)
            // Launcher bounds are in dp. Keep the 48dp actions intact and drop optional
            // detail before fitting text to the remaining space (including large fonts).
            val width = minWidthDp.takeIf { it > 0 } ?: 250
            val height = minHeightDp.takeIf { it > 0 } ?: 110
            val metrics = context.resources.displayMetrics
            val density = metrics.density
            val largeText = context.resources.configuration.fontScale > 1.15f
            val showStepsCol = width >= (if (largeText) 300 else 220)
            val showHeader = height >= (if (largeText) 145 else 120)
            val showReadinessBadge = showHeader && width >= (if (largeText) 270 else 220)
            val showExpandedSummary = mode == WidgetLayoutMode.EXPANDED && height >= 170 && width >= 280
            val columnWidth = (width - 12) / (if (showStepsCol) 3 else 2) - 3
            val buttonWidth = (width - 20) / 3 - 4
            val paint = TextPaint().apply { typeface = Typeface.DEFAULT_BOLD }
            fun fits(text: String, dp: Int, widthDp: Int): Boolean {
                paint.textSize = dp * density
                return paint.measureText(text) <= widthDp * density
            }

            val calorieDetail = formatCaloriesForMode(
                calories = snapshot.caloriesConsumed,
                target = snapshot.calorieTarget,
                mode = mode
            )
            val hidden = context.getString(R.string.profile_hidden)
            val caloriesLabel = if (snapshot.hideCalories) hidden else if (fits(calorieDetail, if (largeText) 17 else 14, columnWidth)) {
                calorieDetail
            } else {
                String.format(Locale.US, "%,d", snapshot.caloriesConsumed)
            }
            val waterLabel = UnitFormatters.formatWater(snapshot.waterMl, snapshot.waterUnit)
            val stepsLabel = formatStepsForMode(snapshot.steps, mode)
            val readinessLabel = snapshot.readinessScore?.let { "Ready $it/100" } ?: "Ready --"

            val quickAddText = when {
                mode == WidgetLayoutMode.COMPACT -> context.getString(R.string.widget_action_add_water_compact)
                snapshot.waterUnit == WaterUnit.OZ -> "+8 oz"
                else -> context.getString(R.string.widget_action_add_water_label)
            }
            val quickAddCd = if (snapshot.waterUnit == WaterUnit.OZ) {
                "Add 8 fluid ounces of water"
            } else {
                context.getString(R.string.widget_action_add_water_cd)
            }
            val mealLabel = if (mode == WidgetLayoutMode.COMPACT || buttonWidth < 65) "Meal" else context.getString(R.string.widget_action_log_meal_label)
            val trainLabel = context.getString(R.string.widget_action_train_label)

            val caloriesCd = if (snapshot.hideCalories) "Calories hidden" else if (snapshot.calorieTarget != null) {
                "Calories: ${snapshot.caloriesConsumed} of ${snapshot.calorieTarget} kilocalories"
            } else {
                "Calories: ${snapshot.caloriesConsumed} kilocalories"
            }
            val waterCd = "Water: $waterLabel"
            val stepsCd = "Steps: ${String.format(Locale.US, "%,d", snapshot.steps)} steps"
            val readinessCd = snapshot.readinessScore?.let { "Readiness score $it out of 100" }
                ?: "Readiness score not logged today"

            val expandedNote = buildString {
                if (!snapshot.hideCalories && snapshot.calorieTarget != null) {
                    val remaining = snapshot.calorieTarget - snapshot.caloriesConsumed
                    if (remaining >= 0) {
                        append("${String.format(Locale.US, "%,d", remaining)} kcal left")
                    } else {
                        append("${String.format(Locale.US, "%,d", -remaining)} kcal over target")
                    }
                    append(" • ")
                }
                if (!snapshot.hideCalories && snapshot.proteinTargetG != null && snapshot.proteinTargetG > 0) {
                    append("P ${snapshot.proteinConsumedG}/${snapshot.proteinTargetG}g")
                    append(" • ")
                }
                if (snapshot.hasTrainedToday) {
                    append("Trained today")
                } else if (!snapshot.todayRoutineName.isNullOrBlank()) {
                    append("Next: ${snapshot.todayRoutineName}")
                } else {
                    append("${String.format(Locale.US, "%,d", snapshot.steps)} steps logged")
                }
            }

            return RemoteViews(context.packageName, R.layout.widget_coremetric_summary).apply {
                // Reapply sizes and visibility on every resize, including when the host reuses views.
                fun label(id: Int, text: String, widthDp: Int, sp: Int = 12) {
                    val requested = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp.toFloat(), metrics)
                    val limit = if (sp == 14) 18 else 16
                    val size = (limit downTo 12).firstOrNull { fits(text, it, widthDp) } ?: 12
                    setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_PX, minOf(requested, size * density))
                    setTextViewText(id, text)
                }
                label(R.id.widget_title, context.getString(R.string.widget_title), width - if (showReadinessBadge) 158 else 34)
                label(R.id.widget_readiness_badge, if (snapshot.locked) hidden else readinessLabel, 118)
                label(R.id.widget_calories_label, context.getString(R.string.widget_label_calories), columnWidth)
                label(R.id.widget_water_label, context.getString(R.string.widget_label_water), columnWidth)
                label(R.id.widget_steps_label, context.getString(R.string.widget_label_steps), columnWidth)
                label(R.id.widget_calories_value, caloriesLabel, columnWidth, 14)
                label(R.id.widget_water_value, if (snapshot.locked) hidden else waterLabel, columnWidth, 14)
                label(R.id.widget_steps_value, if (snapshot.locked) hidden else stepsLabel, columnWidth, 14)
                label(R.id.widget_add_water_btn, quickAddText, buttonWidth)
                label(R.id.widget_ai_meal_btn, mealLabel, buttonWidth)
                label(R.id.widget_train_btn, trainLabel, buttonWidth)
                label(R.id.widget_expanded_summary, if (snapshot.locked) hidden else expandedNote, width - 16)
                setViewVisibility(R.id.widget_header_row, if (showHeader) View.VISIBLE else View.GONE)
                setViewVisibility(R.id.widget_steps_col, if (showStepsCol) View.VISIBLE else View.GONE)
                setViewVisibility(R.id.widget_readiness_badge, if (showReadinessBadge) View.VISIBLE else View.GONE)
                setViewVisibility(R.id.widget_expanded_summary, if (showExpandedSummary) View.VISIBLE else View.GONE)

                // Explicit TalkBack semantics for root, metrics, and actions
                setContentDescription(R.id.widget_root, context.getString(R.string.widget_open_app_cd))
                setContentDescription(R.id.widget_readiness_badge, if (snapshot.locked) hidden else readinessCd)
                setContentDescription(R.id.widget_calories_col, caloriesCd)
                setContentDescription(R.id.widget_water_col, if (snapshot.locked) hidden else waterCd)
                setContentDescription(R.id.widget_steps_col, if (snapshot.locked) hidden else stepsCd)
                setContentDescription(R.id.widget_add_water_btn, quickAddCd)
                setContentDescription(R.id.widget_ai_meal_btn, context.getString(R.string.widget_action_log_meal_cd))
                setContentDescription(R.id.widget_train_btn, context.getString(R.string.widget_action_train_cd))

                if (openAppPendingIntent != null) {
                    setOnClickPendingIntent(R.id.widget_root, openAppPendingIntent)
                }
                if (snapshot.locked) setContentDescription(R.id.widget_add_water_btn, "Unlock to log water")
                if (addWaterPendingIntent != null) {
                    setOnClickPendingIntent(R.id.widget_add_water_btn, addWaterPendingIntent)
                }
                if (aiMealPendingIntent != null) {
                    setOnClickPendingIntent(R.id.widget_ai_meal_btn, aiMealPendingIntent)
                }
                if (trainPendingIntent != null) {
                    setOnClickPendingIntent(R.id.widget_train_btn, trainPendingIntent)
                }
            }
        }

        internal fun getOrCreateWidgetToken(context: Context): String {
            val prefs = context.applicationContext.getSharedPreferences(
                PREFS_WIDGET_SECURITY,
                Context.MODE_PRIVATE
            )
            val existing = prefs.getString(KEY_WIDGET_TOKEN, null)
            if (!existing.isNullOrBlank()) return existing
            val bytes = ByteArray(24).also { SecureRandom().nextBytes(it) }
            val generated = bytes.joinToString("") { "%02x".format(it) }
            prefs.edit { putString(KEY_WIDGET_TOKEN, generated) }
            return generated
        }

        private val resetGuard = Any()
        private var resetPending = false

        fun clearForLocalReset(context: Context) = synchronized(resetGuard) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, app.rynpace.github.widget.CoreMetricWidgetProvider::class.java))
            if (ids.isNotEmpty()) {
                val empty = RemoteViews(context.packageName, android.R.layout.simple_list_item_1)
                empty.setTextViewText(android.R.id.text1, "Rynpace")
                manager.updateAppWidget(ids, empty)
            }
            resetPending = true
        }

        fun resumeWidgetUpdates(context: Context) {
            synchronized(resetGuard) { resetPending = false }
            requestWidgetUpdate(context)
        }

        fun requestWidgetUpdate(context: Context) {
            runCatching {
                val appContext = context.applicationContext
                val manager = AppWidgetManager.getInstance(appContext)
                val ids = manager.getAppWidgetIds(
                    ComponentName(appContext, app.rynpace.github.widget.CoreMetricWidgetProvider::class.java)
                )
                if (ids.isNotEmpty()) {
                    val intent = Intent(appContext, app.rynpace.github.widget.CoreMetricWidgetProvider::class.java).apply {
                        action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                    }
                    appContext.sendBroadcast(intent)
                }
            }
        }
    }
}
