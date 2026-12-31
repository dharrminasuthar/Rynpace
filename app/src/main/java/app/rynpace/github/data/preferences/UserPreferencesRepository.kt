package app.rynpace.github.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.rynpace.github.data.CoreMetricDomain
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import kotlin.math.roundToInt

private val Context.userPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "coremetric_user_prefs",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

enum class FocusModePreset(val key: String, val label: String, val subtitle: String) {
    GYM_FREAK(
        key = "gym_freak",
        label = "Gym Freak",
        subtitle = "Progression rules, plate math, fatigue maps, RIR/RPE & adaptive macros"
    ),
    BALANCED_FITNESS(
        key = "balanced_fitness",
        label = "Balanced Fitness",
        subtitle = "Workouts, meal plans, activity rings, weekly check-in & daily streaks"
    ),
    HEALTHY_LIFESTYLE(
        key = "healthy_lifestyle",
        label = "Healthy Lifestyle",
        subtitle = "Calm nutrition rings, water, supplements, micronutrients, steps & sleep"
    )
}

enum class DietaryAlertFlag(val key: String, val label: String) {
    GLUTEN("GLUTEN", "Gluten-Free"),
    DAIRY("DAIRY", "Dairy-Free"),
    NUTS("NUTS", "Nut-Free"),
    SOY("SOY", "Soy-Free"),
    EGGS("EGGS", "Egg-Free"),
    VEGAN("VEGAN", "Vegan"),
    LOW_SODIUM("LOW_SODIUM", "Low Sodium"),
    LOW_SUGAR("LOW_SUGAR", "Low Sugar")
}

enum class HealthConnectSourcePriority(val label: String, val packageHint: String) {
    AUTO("Auto Deduplicate", ""),
    GARMIN("Garmin Connect", "com.garmin.android.apps.connectmobile"),
    SAMSUNG("Samsung Health", "com.sec.android.app.shealth"),
    FITBIT("Fitbit", "com.fitbit.FitbitMobile"),
    OURA("Oura Ring", "com.ouraring.oura"),
    GOOGLE_FIT("Google Fit", "com.google.android.apps.fitness"),
    COREMETRIC("Rynpace Only", "app.rynpace.fitness")
}

data class UserPreferences(
    val hasCompletedOnboarding: Boolean = false,
    val hasConfiguredProfile: Boolean = false,
    val weightUnit: WeightUnit = WeightUnit.KG,
    val lengthUnit: LengthUnit = LengthUnit.CM,
    val distanceUnit: DistanceUnit = DistanceUnit.KM,
    val waterUnit: WaterUnit = WaterUnit.ML,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val dynamicColorEnabled: Boolean = false,
    val avatarGender: AvatarGender = AvatarGender.MALE,
    val defaultRestSeconds: Int = 90,
    val defaultBarWeightKg: Double = 20.0,
    val notificationsEnabled: Boolean = true,
    val restAlertEnabled: Boolean = true,
    val restVibrationEnabled: Boolean = true,
    val voiceCuesEnabled: Boolean = true,
    val coachingPromptsEnabled: Boolean = true,
    val workoutReminderEnabled: Boolean = false,
    val workoutReminderHour: Int = 18,
    val hydrationReminderEnabled: Boolean = false,
    val mealReminderEnabled: Boolean = false,
    val customRemindersJson: String = "",
    // Smart Nutrition & Dietary Profile
    val dietaryAlerts: Set<String> = emptySet(),
    val trainingDayBoostEnabled: Boolean = false,
    val trainingDayExtraKcal: Int = 250,
    val trainingDayExtraCarbsG: Int = 50,
    // Workout Split Scheduler & Draft Auto-Save
    val weeklySplitScheduleJson: String = "",
    val displayName: String = "",
    val lastHealthRead: Long = 0,
    val lastHealthWrite: Long = 0,
    val hasPersonalDetails: Boolean = false,
    val privacy: ReminderPrivacy = ReminderPrivacy(),
    val trainingKitJson: String = "",
    val restCheckpoint: String = "",
    val activeWorkoutDraftJson: String = "",
    val intervalTimerCheckpointJson: String = "",
    val outdoorCardioCheckpointJson: String = "",
    // Onboarding Goal & Biometric Profile (Persisted locally in DataStore)
    val primaryGoal: String = "BUILD_MUSCLE",
    val biometricSex: String = "MALE",
    val biometricAgeYears: Int = 28,
    val biometricHeightCm: Double = 175.0,
    val biometricWeightKg: Double = 74.0,
    val biometricActivityLevel: String = "MODERATE",
    // Progress Goal & Privacy Lock
    val hideWeightGoal: Boolean = false,
    val waistMilestoneCm: Double? = null,
    val goalWeightKg: Double? = null,
    val privacyLockEnabled: Boolean = false,
    val privacyPinHash: String = "",
    // Guilt-Free Recovery Pause, Cycle-Synced Physiology, & Wearable Deduplication
    val streakPauseReason: String = "", // "", "Rest & Deload", "Illness", "Injury Recovery", "Travel"
    val streakPauseStartDateKey: String = "",
    val streakPauseUntilDateKey: String = "",
    val streakPauseHistoryJson: String = "",
    val simpleSetEntry: Boolean = true,
    val showFamilyTab: Boolean = false,
    val cycleTrackingEnabled: Boolean = false,
    val cycleLengthDays: Int = 28,
    val healthConnectSourcePriority: HealthConnectSourcePriority = HealthConnectSourcePriority.AUTO,
    val dailyStepGoal: Int = 10000,
    val pendingAgentWritesJson: String = "",
    val todayCardOrderCsv: String = "",
    val todayCardHiddenCsv: String = "",
    val quickPins: String = "water,workout",
    val lastWaterMl: Int = 0,
    val focusPreset: FocusModePreset = FocusModePreset.BALANCED_FITNESS,
    val quietWorkoutMode: Boolean = true,
    val hasSeenDevicePermissionsPrompt: Boolean = false
) {
    val isFemaleBiometric: Boolean
        get() = biometricSex.equals("FEMALE", ignoreCase = true)

    val customReminders: List<CustomTimedReminder>
        get() = CustomReminderCodec.decode(customRemindersJson)

    val streakPauseWindows: List<StreakPauseWindow>
        get() {
            val decoded = StreakPauseCodec.decode(streakPauseHistoryJson)
            if (streakPauseStartDateKey.isNotBlank() && streakPauseUntilDateKey.isNotBlank()) {
                val active = StreakPauseWindow(
                    startDateKey = streakPauseStartDateKey,
                    endDateKey = streakPauseUntilDateKey,
                    reason = streakPauseReason
                )
                return StreakPauseCodec.recordPause(decoded, active.startDateKey, active.endDateKey, active.reason)
            }
            return decoded
        }
}

data class StreakPauseWindow(
    val startDateKey: String,
    val endDateKey: String,
    val reason: String = ""
) {
    fun normalized(): StreakPauseWindow? {
        val start = startDateKey.trim()
        val end = endDateKey.trim()
        if (start.length != 10 || end.length != 10 || start > end) return null
        return copy(startDateKey = start, endDateKey = end, reason = reason.trim())
    }

    fun containsDate(dateKey: String): Boolean {
        val norm = normalized() ?: return false
        return dateKey >= norm.startDateKey && dateKey <= norm.endDateKey
    }
}

object StreakPauseCodec {
    private const val MAX_HISTORY_WINDOWS = 36

    fun decode(json: String): List<StreakPauseWindow> {
        if (json.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val w = StreakPauseWindow(
                        startDateKey = obj.optString("startDateKey", ""),
                        endDateKey = obj.optString("endDateKey", ""),
                        reason = obj.optString("reason", "")
                    ).normalized()
                    if (w != null) add(w)
                }
            }.sortedBy { it.startDateKey }
        }.getOrDefault(emptyList())
    }

    fun encode(windows: List<StreakPauseWindow>): String {
        val normalized = windows.mapNotNull { it.normalized() }
            .sortedBy { it.startDateKey }
            .takeLast(MAX_HISTORY_WINDOWS)
        val arr = JSONArray()
        normalized.forEach { w ->
            arr.put(
                JSONObject().apply {
                    put("startDateKey", w.startDateKey)
                    put("endDateKey", w.endDateKey)
                    put("reason", w.reason)
                }
            )
        }
        return arr.toString()
    }

    fun recordPause(
        existing: List<StreakPauseWindow>,
        startDateKey: String,
        endDateKey: String,
        reason: String
    ): List<StreakPauseWindow> {
        val incoming = StreakPauseWindow(startDateKey, endDateKey, reason).normalized()
            ?: return existing.mapNotNull { it.normalized() }
        val deduped = existing.mapNotNull { it.normalized() }.filterNot {
            it.startDateKey == incoming.startDateKey && it.endDateKey == incoming.endDateKey
        }
        return (deduped + incoming)
            .sortedBy { it.startDateKey }
            .takeLast(MAX_HISTORY_WINDOWS)
    }

    /**
     * When ending an active pause early on [todayDateKey], retain any already-elapsed paused days
     * (`startDateKey .. yesterday`) so earned streaks remain bridged, while dropping future unused days.
     */
    fun endPauseEarly(
        existing: List<StreakPauseWindow>,
        todayDateKey: String
    ): List<StreakPauseWindow> {
        val yesterday = CoreMetricDomain.shiftDateKey(todayDateKey, -1)
        return existing.mapNotNull { raw ->
            val w = raw.normalized() ?: return@mapNotNull null
            when {
                w.endDateKey < todayDateKey -> w
                w.startDateKey < todayDateKey -> w.copy(endDateKey = yesterday).normalized()
                else -> null
            }
        }.sortedBy { it.startDateKey }.takeLast(MAX_HISTORY_WINDOWS)
    }
}

object PinHashHelper {
    private const val PBKDF2_PREFIX = "pbkdf2_v2"
    private const val PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val PIN_KDF_ITERATIONS = 210_000
    private const val PIN_SALT_BYTES = 16
    private const val PIN_KEY_BITS = 256
    private const val MIN_VERIFY_ITERATIONS = 10_000
    private const val MAX_VERIFY_ITERATIONS = 600_000

    fun isValidPlaintextPin(pin: String): Boolean =
        pin.length == 4 && pin.all { it.isDigit() }

    /**
     * Legacy deterministic SHA-256 hash retained for compatibility with pre-v12 hashes and tests.
     * New PIN writes should use [hashPinStrong].
     */
    fun hashPin(pin: String): String {
        val bytes = MessageDigest.getInstance("SHA-256")
            .digest("coremetric_pin_v1:$pin".toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    /**
     * Generates a per-PIN salted PBKDF2-HMAC-SHA256 verifier string (#259) to resist offline
     * brute-forcing of 4-digit PINs if DataStore is extracted.
     */
    fun hashPinStrong(pin: String, iterations: Int = PIN_KDF_ITERATIONS): String {
        require(isValidPlaintextPin(pin)) { "Privacy PIN must be exactly 4 numeric digits." }
        val boundedIterations = iterations.coerceIn(MIN_VERIFY_ITERATIONS, MAX_VERIFY_ITERATIONS)
        val salt = ByteArray(PIN_SALT_BYTES).also { SecureRandom().nextBytes(it) }
        val derived = derivePbkdf2(pin, salt, boundedIterations)
        val saltHex = salt.joinToString("") { "%02x".format(it) }
        val hashHex = derived.joinToString("") { "%02x".format(it) }
        return "$PBKDF2_PREFIX:$boundedIterations:$saltHex:$hashHex"
    }

    fun verifyPin(enteredPin: String, storedHash: String): Boolean {
        if (!isValidPlaintextPin(enteredPin) || storedHash.isBlank()) return false
        if (storedHash.startsWith("$PBKDF2_PREFIX:")) {
            val parts = storedHash.split(':')
            if (parts.size != 4) return false
            val iterations = parts[1].toIntOrNull() ?: return false
            if (iterations !in MIN_VERIFY_ITERATIONS..MAX_VERIFY_ITERATIONS) return false
            val salt = hexToBytesOrNull(parts[2]) ?: return false
            val expected = hexToBytesOrNull(parts[3]) ?: return false
            if (salt.size !in PIN_SALT_BYTES..64 || expected.size != PIN_KEY_BITS / 8) return false
            val derived = runCatching { derivePbkdf2(enteredPin, salt, iterations) }.getOrNull() ?: return false
            return MessageDigest.isEqual(derived, expected)
        }
        val computed = hashPin(enteredPin).toByteArray(Charsets.UTF_8)
        val expected = storedHash.toByteArray(Charsets.UTF_8)
        return MessageDigest.isEqual(computed, expected)
    }

    private fun derivePbkdf2(pin: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, iterations, PIN_KEY_BITS)
        return try {
            SecretKeyFactory.getInstance(PBKDF2_ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun hexToBytesOrNull(hex: String): ByteArray? {
        if (hex.isEmpty() || hex.length % 2 != 0) return null
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            val hi = Character.digit(hex[i * 2], 16)
            val lo = Character.digit(hex[i * 2 + 1], 16)
            if (hi < 0 || lo < 0) return null
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }
}

object UnitFormatters {
    private const val KG_TO_LB = 2.20462262
    private const val CM_TO_IN = 0.39370079
    private const val KM_TO_MI = 0.62137119
    private const val ML_TO_OZ = 0.03381402

    fun kgToDisplay(kg: Double, unit: WeightUnit): Double =
        if (unit == WeightUnit.KG) kg else kg * KG_TO_LB

    fun displayToKg(value: Double, unit: WeightUnit): Double =
        if (unit == WeightUnit.KG) value else value / KG_TO_LB

    /**
     * Formats an ALREADY-CONVERTED weight value in [unit] without converting a second time (#20, #26).
     */
    fun formatDisplayWeight(
        displayValue: Double,
        unit: WeightUnit,
        decimals: Int = 1,
        keepTrailingZero: Boolean = true
    ): String {
        val formatted = if (decimals <= 0) {
            displayValue.roundToInt().toString()
        } else if (!keepTrailingZero && (displayValue * 10.0).roundToInt() % 10 == 0 && decimals == 1) {
            displayValue.roundToInt().toString()
        } else {
            String.format(java.util.Locale.US, "%.${decimals}f", displayValue)
        }
        return "$formatted ${unit.label}"
    }

    /**
     * Formats an ALREADY-CONVERTED volume value in [unit] without converting a second time (#20).
     */
    fun formatDisplayVolume(displayValue: Double, unit: WeightUnit): String {
        return if (displayValue >= 1000.0) {
            String.format(java.util.Locale.US, "%.1fk %s", displayValue / 1000.0, unit.label)
        } else {
            "${displayValue.roundToInt()} ${unit.label}"
        }
    }

    fun formatWeight(kg: Double, unit: WeightUnit, decimals: Int = 1): String {
        val v = kgToDisplay(kg, unit)
        val formatted = if (decimals == 0 || v % 1.0 == 0.0) {
            v.roundToInt().toString()
        } else {
            String.format(java.util.Locale.US, "%.${decimals}f", v)
        }
        return "$formatted ${unit.label}"
    }

    fun formatWeightFixed(kg: Double, unit: WeightUnit, decimals: Int = 1): String {
        val v = kgToDisplay(kg, unit)
        return formatDisplayWeight(v, unit, decimals = decimals, keepTrailingZero = true)
    }

    fun formatWeightShort(kg: Double, unit: WeightUnit): String {
        val v = kgToDisplay(kg, unit)
        val rounded = (v * 10.0).roundToInt() / 10.0
        return if (rounded % 1.0 == 0.0) "${rounded.toInt()}" else String.format(java.util.Locale.US, "%.1f", rounded)
    }

    fun formatVolume(volumeKg: Double, unit: WeightUnit): String =
        formatDisplayVolume(kgToDisplay(volumeKg, unit), unit)

    fun cmToDisplay(cm: Double, unit: LengthUnit): Double =
        if (unit == LengthUnit.CM) cm else cm * CM_TO_IN

    fun displayToCm(value: Double, unit: LengthUnit): Double =
        if (unit == LengthUnit.CM) value else value / CM_TO_IN

    fun formatLength(cm: Double, unit: LengthUnit): String {
        val v = cmToDisplay(cm, unit)
        return String.format(java.util.Locale.US, "%.1f %s", v, unit.label)
    }

    fun kmToDisplay(km: Double, unit: DistanceUnit): Double =
        if (unit == DistanceUnit.KM) km else km * KM_TO_MI

    fun displayToKm(value: Double, unit: DistanceUnit): Double =
        if (unit == DistanceUnit.KM) value else value / KM_TO_MI

    fun formatDistance(km: Double, unit: DistanceUnit): String {
        val v = kmToDisplay(km, unit)
        return String.format(java.util.Locale.US, "%.2f %s", v, unit.label)
    }

    fun mlToDisplay(ml: Int, unit: WaterUnit): Double =
        if (unit == WaterUnit.ML) ml.toDouble() else ml * ML_TO_OZ

    fun displayToMl(value: Double, unit: WaterUnit): Int =
        if (unit == WaterUnit.ML) value.roundToInt() else (value / ML_TO_OZ).roundToInt()

    fun formatWater(ml: Int, unit: WaterUnit): String {
        return if (unit == WaterUnit.ML) {
            "$ml mL"
        } else {
            val oz = (ml * ML_TO_OZ * 10.0).roundToInt() / 10.0
            if (oz % 1.0 == 0.0) "${oz.toInt()} fl oz" else String.format(java.util.Locale.US, "%.1f fl oz", oz)
        }
    }

    fun waterQuickStepsMl(unit: WaterUnit): List<Pair<Int, String>> {
        return if (unit == WaterUnit.ML) {
            listOf(250 to "+250 mL", 500 to "+500 mL", 750 to "+750 mL")
        } else {
            listOf(237 to "+8 oz", 473 to "+16 oz", 710 to "+24 oz")
        }
    }
}

/**
 * Shared unit formatting contract for Progress charts, headings, accessible summaries,
 * KPI cards, PR rows, and biometric detail lists (#20, #26).
 * Converts from canonical kg/cm exactly once and defines rounding in one place.
 */
data class ProgressUnitFormatter(
    val weightUnit: WeightUnit,
    val lengthUnit: LengthUnit = LengthUnit.CM
) {
    val weightUnitLabel: String get() = weightUnit.label
    val lengthUnitLabel: String get() = lengthUnit.label

    fun convertWeightFromKg(kg: Double): Double = UnitFormatters.kgToDisplay(kg, weightUnit)

    fun formatWeightFromKg(kg: Double, decimals: Int = 1): String =
        UnitFormatters.formatWeightFixed(kg, weightUnit, decimals = decimals)

    fun formatAlreadyConvertedWeight(displayValue: Double, decimals: Int = 1): String =
        UnitFormatters.formatDisplayWeight(displayValue, weightUnit, decimals = decimals, keepTrailingZero = true)

    fun formatVolumeFromKg(volumeKg: Double): String =
        UnitFormatters.formatVolume(volumeKg, weightUnit)

    fun formatAlreadyConvertedVolume(displayVolume: Double): String =
        UnitFormatters.formatDisplayVolume(displayVolume, weightUnit)

    fun formatLengthFromCm(cm: Double): String =
        UnitFormatters.formatLength(cm, lengthUnit)

    fun strengthChartHeading(): String = "Strength Progression (Est. 1RM $weightUnitLabel)"
    fun weightTrendHeading(): String = "Weight Trend ($weightUnitLabel)"
    fun volumeChartHeading(): String = "Recent Training Volume ($weightUnitLabel)"

    fun formatPeakCaption(displayValue: Double): String =
        "Peak ${formatAlreadyConvertedWeight(displayValue)}"

    fun formatLatestCaption(displayValue: Double): String =
        "Latest ${formatAlreadyConvertedWeight(displayValue)}"

    fun formatAccessibleSeriesSummary(
        seriesTitle: String,
        displayValues: List<Double>,
        formatter: (Double) -> String = { formatAlreadyConvertedWeight(it) }
    ): String {
        if (displayValues.isEmpty()) return "$seriesTitle: no data recorded."
        val peak = formatter(displayValues.max())
        val latest = formatter(displayValues.last())
        return "$seriesTitle, ${displayValues.size} points, Peak $peak, Latest $latest."
    }
}

class UserPreferencesRepository(
    context: Context,
    private val store: DataStore<Preferences> = context.userPreferencesDataStore
) {


    private object Keys {
        val HAS_COMPLETED_ONBOARDING = booleanPreferencesKey("has_completed_onboarding")
        val HAS_CONFIGURED_PROFILE = booleanPreferencesKey("has_configured_profile")
        val WEIGHT_UNIT = stringPreferencesKey("weight_unit")
        val LENGTH_UNIT = stringPreferencesKey("length_unit")
        val DISTANCE_UNIT = stringPreferencesKey("distance_unit")
        val WATER_UNIT = stringPreferencesKey("water_unit")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR_ENABLED = booleanPreferencesKey("dynamic_color_enabled")
        val AVATAR_GENDER = stringPreferencesKey("avatar_gender")
        val DEFAULT_REST_SECONDS = intPreferencesKey("default_rest_seconds")
        val DEFAULT_BAR_WEIGHT_KG = doublePreferencesKey("default_bar_weight_kg")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val REST_ALERT_ENABLED = booleanPreferencesKey("rest_alert_enabled")
        val REST_VIBRATION_ENABLED = booleanPreferencesKey("rest_vibration_enabled")
        val VOICE_CUES_ENABLED = booleanPreferencesKey("voice_cues_enabled")
        val COACHING_PROMPTS_ENABLED = booleanPreferencesKey("coaching_prompts_enabled")
        val WORKOUT_REMINDER_ENABLED = booleanPreferencesKey("workout_reminder_enabled")
        val WORKOUT_REMINDER_HOUR = intPreferencesKey("workout_reminder_hour")
        val HYDRATION_REMINDER_ENABLED = booleanPreferencesKey("hydration_reminder_enabled")
        val MEAL_REMINDER_ENABLED = booleanPreferencesKey("meal_reminder_enabled")
        val CUSTOM_REMINDERS_JSON = stringPreferencesKey("custom_timed_reminders_json")
        val DIETARY_ALERTS = stringPreferencesKey("dietary_alerts_csv")
        val TRAINING_DAY_BOOST_ENABLED = booleanPreferencesKey("training_day_boost_enabled")
        val TRAINING_DAY_EXTRA_KCAL = intPreferencesKey("training_day_extra_kcal")
        val TRAINING_DAY_EXTRA_CARBS = intPreferencesKey("training_day_extra_carbs")
        val TRAINING_KIT = stringPreferencesKey("training_kit")
        val REST_CHECKPOINT = stringPreferencesKey("rest_checkpoint")
        val WEEKLY_SPLIT_SCHEDULE = stringPreferencesKey("weekly_split_schedule_json")
        val ACTIVE_WORKOUT_DRAFT = stringPreferencesKey("active_workout_draft_json")
        val INTERVAL_TIMER_CHECKPOINT = stringPreferencesKey("interval_timer_checkpoint_json")
        val OUTDOOR_CARDIO_CHECKPOINT = stringPreferencesKey("outdoor_cardio_checkpoint_json")
        val PRIMARY_GOAL = stringPreferencesKey("primary_goal")
        val BIOMETRIC_SEX = stringPreferencesKey("biometric_sex")
        val BIOMETRIC_AGE_YEARS = intPreferencesKey("biometric_age_years")
        val BIOMETRIC_HEIGHT_CM = doublePreferencesKey("biometric_height_cm")
        val BIOMETRIC_WEIGHT_KG = doublePreferencesKey("biometric_weight_kg")
        val BIOMETRIC_ACTIVITY_LEVEL = stringPreferencesKey("biometric_activity_level")
        val HIDE_WEIGHT_GOAL = booleanPreferencesKey("hide_weight_goal")
        val WAIST_MILESTONE = doublePreferencesKey("waist_milestone_cm")
        val GOAL_WEIGHT_KG = doublePreferencesKey("goal_weight_kg")
        val PRIVACY_LOCK_ENABLED = booleanPreferencesKey("privacy_lock_enabled")
        val PRIVACY_PIN_HASH = stringPreferencesKey("privacy_pin_hash")
        val STREAK_PAUSE_REASON = stringPreferencesKey("streak_pause_reason")
        val STREAK_PAUSE_START = stringPreferencesKey("streak_pause_start_date_key")
        val STREAK_PAUSE_UNTIL = stringPreferencesKey("streak_pause_until_date_key")
        val STREAK_PAUSE_HISTORY_JSON = stringPreferencesKey("streak_pause_history_json")
        val SIMPLE_SETS = booleanPreferencesKey("simple_set_entry")
        val SHOW_FAMILY_TAB = booleanPreferencesKey("show_family_tab")
        val CYCLE_TRACKING_ENABLED = booleanPreferencesKey("cycle_tracking_enabled")
        val CYCLE_LENGTH_DAYS = intPreferencesKey("cycle_length_days")
        val HC_SOURCE_PRIORITY = stringPreferencesKey("hc_source_priority")
        val NAME = stringPreferencesKey("local_display_name")
        val LAST_READ = androidx.datastore.preferences.core.longPreferencesKey("hc_read")
        val LAST_WRITE = androidx.datastore.preferences.core.longPreferencesKey("hc_write")
        val DETAILS = booleanPreferencesKey("personal_details_edited")
        val PRIVACY = stringPreferencesKey("reminder_privacy")
        val DAILY_STEP_GOAL = intPreferencesKey("daily_step_goal")
        val PENDING_AGENT_WRITES_JSON = stringPreferencesKey("pending_agent_writes_json")
        val TODAY_CARD_ORDER_CSV = stringPreferencesKey("today_card_order_csv")
        val LAST_WATER = intPreferencesKey("last_water_ml")
        val QUICK_PINS = stringPreferencesKey("quick_pins")
        val TODAY_CARD_HIDDEN_CSV = stringPreferencesKey("today_card_hidden_csv")
        val FOCUS_PRESET = stringPreferencesKey("focus_mode_preset")
        val QUIET_WORKOUT_MODE = booleanPreferencesKey("quiet_workout_mode")
        val HAS_SEEN_DEVICE_PERMISSIONS_PROMPT = booleanPreferencesKey("has_seen_device_permissions_prompt")
    }

    val preferencesFlow: Flow<UserPreferences> = store.data
        .catch { err ->
            if (err is IOException) emit(emptyPreferences()) else throw err
        }
        .map { prefs ->
        val rawAlerts = prefs[Keys.DIETARY_ALERTS].orEmpty()
        val parsedAlerts = rawAlerts.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        UserPreferences(
            hasCompletedOnboarding = prefs[Keys.HAS_COMPLETED_ONBOARDING] ?: false,
            hasConfiguredProfile = prefs[Keys.HAS_CONFIGURED_PROFILE] ?: false,
            weightUnit = parseEnum(prefs[Keys.WEIGHT_UNIT], WeightUnit.KG),
            lengthUnit = parseEnum(prefs[Keys.LENGTH_UNIT], LengthUnit.CM),
            distanceUnit = parseEnum(prefs[Keys.DISTANCE_UNIT], DistanceUnit.KM),
            waterUnit = parseEnum(prefs[Keys.WATER_UNIT], WaterUnit.ML),
            lastWaterMl = prefs[Keys.LAST_WATER] ?: 0,
            themeMode = parseEnum(prefs[Keys.THEME_MODE], ThemeMode.DARK),
            dynamicColorEnabled = prefs[Keys.DYNAMIC_COLOR_ENABLED] ?: false,
            avatarGender = parseEnum(prefs[Keys.AVATAR_GENDER], AvatarGender.MALE),
            defaultRestSeconds = prefs[Keys.DEFAULT_REST_SECONDS] ?: 90,
            defaultBarWeightKg = prefs[Keys.DEFAULT_BAR_WEIGHT_KG] ?: 20.0,
            notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: true,
            restAlertEnabled = prefs[Keys.REST_ALERT_ENABLED] ?: true,
            restVibrationEnabled = prefs[Keys.REST_VIBRATION_ENABLED] ?: true,
            voiceCuesEnabled = prefs[Keys.VOICE_CUES_ENABLED] ?: true,
            coachingPromptsEnabled = prefs[Keys.COACHING_PROMPTS_ENABLED] ?: true,
            workoutReminderEnabled = prefs[Keys.WORKOUT_REMINDER_ENABLED] ?: false,
            workoutReminderHour = prefs[Keys.WORKOUT_REMINDER_HOUR] ?: 18,
            hydrationReminderEnabled = prefs[Keys.HYDRATION_REMINDER_ENABLED] ?: false,
            mealReminderEnabled = prefs[Keys.MEAL_REMINDER_ENABLED] ?: false,
            customRemindersJson = prefs[Keys.CUSTOM_REMINDERS_JSON].orEmpty(),
            dietaryAlerts = parsedAlerts,
            trainingDayBoostEnabled = prefs[Keys.TRAINING_DAY_BOOST_ENABLED] ?: false,
            trainingDayExtraKcal = prefs[Keys.TRAINING_DAY_EXTRA_KCAL] ?: 250,
            trainingDayExtraCarbsG = prefs[Keys.TRAINING_DAY_EXTRA_CARBS] ?: 50,
            trainingKitJson = prefs[Keys.TRAINING_KIT].orEmpty(),
            restCheckpoint = prefs[Keys.REST_CHECKPOINT].orEmpty(),
            weeklySplitScheduleJson = prefs[Keys.WEEKLY_SPLIT_SCHEDULE].orEmpty(),
            activeWorkoutDraftJson = prefs[Keys.ACTIVE_WORKOUT_DRAFT].orEmpty(),
            intervalTimerCheckpointJson = prefs[Keys.INTERVAL_TIMER_CHECKPOINT].orEmpty(),
            outdoorCardioCheckpointJson = prefs[Keys.OUTDOOR_CARDIO_CHECKPOINT].orEmpty(),
            primaryGoal = prefs[Keys.PRIMARY_GOAL] ?: "BUILD_MUSCLE",
            biometricSex = prefs[Keys.BIOMETRIC_SEX] ?: "MALE",
            biometricAgeYears = (prefs[Keys.BIOMETRIC_AGE_YEARS] ?: 28).coerceIn(14, 100),
            biometricHeightCm = (prefs[Keys.BIOMETRIC_HEIGHT_CM] ?: 175.0).coerceIn(120.0, 240.0),
            biometricWeightKg = (prefs[Keys.BIOMETRIC_WEIGHT_KG] ?: 74.0).coerceIn(30.0, 250.0),
            biometricActivityLevel = prefs[Keys.BIOMETRIC_ACTIVITY_LEVEL] ?: "MODERATE",
            hideWeightGoal = prefs[Keys.HIDE_WEIGHT_GOAL] ?: false,
            waistMilestoneCm = prefs[Keys.WAIST_MILESTONE],
            goalWeightKg = prefs[Keys.GOAL_WEIGHT_KG]?.takeIf { it > 20.0 },
            privacyLockEnabled = prefs[Keys.PRIVACY_LOCK_ENABLED] ?: false,
            privacyPinHash = prefs[Keys.PRIVACY_PIN_HASH].orEmpty(),
            streakPauseReason = prefs[Keys.STREAK_PAUSE_REASON].orEmpty(),
            streakPauseStartDateKey = prefs[Keys.STREAK_PAUSE_START].orEmpty(),
            streakPauseUntilDateKey = prefs[Keys.STREAK_PAUSE_UNTIL].orEmpty(),
            streakPauseHistoryJson = prefs[Keys.STREAK_PAUSE_HISTORY_JSON].orEmpty(),
            simpleSetEntry = prefs[Keys.SIMPLE_SETS] ?: true,
            showFamilyTab = prefs[Keys.SHOW_FAMILY_TAB] ?: false,
            cycleTrackingEnabled = prefs[Keys.CYCLE_TRACKING_ENABLED] ?: false,
            cycleLengthDays = (prefs[Keys.CYCLE_LENGTH_DAYS] ?: 28).coerceIn(21, 40),
            healthConnectSourcePriority = parseEnum(
                prefs[Keys.HC_SOURCE_PRIORITY],
                HealthConnectSourcePriority.AUTO
            ),
            lastHealthRead = prefs[Keys.LAST_READ] ?: 0,
            lastHealthWrite = prefs[Keys.LAST_WRITE] ?: 0,
            displayName = prefs[Keys.NAME].orEmpty(),
            hasPersonalDetails = prefs[Keys.DETAILS] ?: false,
            privacy = ReminderPrivacy.read(prefs[Keys.PRIVACY]),
            dailyStepGoal = (prefs[Keys.DAILY_STEP_GOAL] ?: 10000).coerceIn(1000, 50000),
            pendingAgentWritesJson = prefs[Keys.PENDING_AGENT_WRITES_JSON].orEmpty(),
            todayCardOrderCsv = prefs[Keys.TODAY_CARD_ORDER_CSV].orEmpty(),
            quickPins = prefs[Keys.QUICK_PINS] ?: "water,workout",
            todayCardHiddenCsv = prefs[Keys.TODAY_CARD_HIDDEN_CSV].orEmpty(),
            focusPreset = parseEnum(prefs[Keys.FOCUS_PRESET], FocusModePreset.BALANCED_FITNESS),
            quietWorkoutMode = prefs[Keys.QUIET_WORKOUT_MODE] ?: true,
            hasSeenDevicePermissionsPrompt = prefs[Keys.HAS_SEEN_DEVICE_PERMISSIONS_PROMPT] ?: false
        )
    }

    suspend fun markDevicePermissionsPromptSeen() {
        store.edit { prefs ->
            prefs[Keys.HAS_SEEN_DEVICE_PERMISSIONS_PROMPT] = true
        }
    }

    suspend fun completeOnboarding(
        useImperial: Boolean,
        avatarGender: AvatarGender = AvatarGender.MALE,
        themeMode: ThemeMode = ThemeMode.DARK,
        dynamicColorEnabled: Boolean = false,
        goalWeightKg: Double? = null,
        primaryGoal: String = "BUILD_MUSCLE",
        biometricSex: String = "MALE",
        biometricAgeYears: Int = 28,
        biometricHeightCm: Double = 175.0,
        biometricWeightKg: Double = 74.0,
        biometricActivityLevel: String = "MODERATE",
        permissionsPromptSeen: Boolean = true
    ) {
        store.edit { prefs ->
            if (prefs[Keys.HAS_COMPLETED_ONBOARDING] != true && !prefs.contains(Keys.SHOW_FAMILY_TAB)) {
                prefs[Keys.SHOW_FAMILY_TAB] = false
            }
            prefs[Keys.HAS_COMPLETED_ONBOARDING] = true
            prefs[Keys.HAS_CONFIGURED_PROFILE] = true
            if (permissionsPromptSeen) {
                prefs[Keys.HAS_SEEN_DEVICE_PERMISSIONS_PROMPT] = true
            }
            prefs[Keys.AVATAR_GENDER] = avatarGender.name
            prefs[Keys.THEME_MODE] = themeMode.name
            prefs[Keys.DYNAMIC_COLOR_ENABLED] = dynamicColorEnabled
            prefs[Keys.PRIMARY_GOAL] = primaryGoal
            prefs[Keys.BIOMETRIC_SEX] = biometricSex
            prefs[Keys.BIOMETRIC_AGE_YEARS] = biometricAgeYears.coerceIn(14, 100)
            prefs[Keys.BIOMETRIC_HEIGHT_CM] = biometricHeightCm.coerceIn(120.0, 240.0)
            prefs[Keys.BIOMETRIC_WEIGHT_KG] = biometricWeightKg.coerceIn(30.0, 250.0)
            prefs[Keys.BIOMETRIC_ACTIVITY_LEVEL] = biometricActivityLevel
            if (goalWeightKg != null && goalWeightKg > 20.0) {
                prefs[Keys.GOAL_WEIGHT_KG] = goalWeightKg
            } else {
                prefs.remove(Keys.GOAL_WEIGHT_KG)
            }
            if (useImperial) {
                prefs[Keys.WEIGHT_UNIT] = WeightUnit.LB.name
                prefs[Keys.LENGTH_UNIT] = LengthUnit.IN.name
                prefs[Keys.DISTANCE_UNIT] = DistanceUnit.MI.name
                prefs[Keys.WATER_UNIT] = WaterUnit.OZ.name
            } else {
                prefs[Keys.WEIGHT_UNIT] = WeightUnit.KG.name
                prefs[Keys.LENGTH_UNIT] = LengthUnit.CM.name
                prefs[Keys.DISTANCE_UNIT] = DistanceUnit.KM.name
                prefs[Keys.WATER_UNIT] = WaterUnit.ML.name
            }
        }
    }

    suspend fun skipOnboarding(
        themeMode: ThemeMode = ThemeMode.DARK,
        dynamicColorEnabled: Boolean = false,
        permissionsPromptSeen: Boolean = true
    ) {
        store.edit { prefs ->
            if (prefs[Keys.HAS_COMPLETED_ONBOARDING] != true && !prefs.contains(Keys.SHOW_FAMILY_TAB)) {
                prefs[Keys.SHOW_FAMILY_TAB] = false
            }
            prefs[Keys.HAS_COMPLETED_ONBOARDING] = true
            prefs[Keys.HAS_CONFIGURED_PROFILE] = false
            if (permissionsPromptSeen) {
                prefs[Keys.HAS_SEEN_DEVICE_PERMISSIONS_PROMPT] = true
            }
            prefs[Keys.THEME_MODE] = themeMode.name
            prefs[Keys.DYNAMIC_COLOR_ENABLED] = dynamicColorEnabled
            prefs.remove(Keys.AVATAR_GENDER)
            prefs.remove(Keys.PRIMARY_GOAL)
            prefs.remove(Keys.DETAILS)
            prefs.remove(Keys.BIOMETRIC_SEX)
            prefs.remove(Keys.BIOMETRIC_AGE_YEARS)
            prefs.remove(Keys.BIOMETRIC_HEIGHT_CM)
            prefs.remove(Keys.BIOMETRIC_WEIGHT_KG)
            prefs.remove(Keys.BIOMETRIC_ACTIVITY_LEVEL)
            prefs.remove(Keys.GOAL_WEIGHT_KG)
        }
    }

    suspend fun setProfileConfigured(configured: Boolean) {
        store.edit { prefs ->
            prefs[Keys.HAS_CONFIGURED_PROFILE] = configured
        }
    }

    suspend fun setWeightUnit(unit: WeightUnit) {
        store.edit { it[Keys.WEIGHT_UNIT] = unit.name }
    }

    suspend fun setLengthUnit(unit: LengthUnit) {
        store.edit { it[Keys.LENGTH_UNIT] = unit.name }
    }

    suspend fun setDistanceUnit(unit: DistanceUnit) {
        store.edit { it[Keys.DISTANCE_UNIT] = unit.name }
    }

    suspend fun setWaterUnit(unit: WaterUnit) {
        store.edit { it[Keys.WATER_UNIT] = unit.name }
    }

    suspend fun applyUnitSystemPreset(imperial: Boolean) {
        store.edit { prefs ->
            prefs[Keys.WEIGHT_UNIT] = if (imperial) WeightUnit.LB.name else WeightUnit.KG.name
            prefs[Keys.LENGTH_UNIT] = if (imperial) LengthUnit.IN.name else LengthUnit.CM.name
            prefs[Keys.DISTANCE_UNIT] = if (imperial) DistanceUnit.MI.name else DistanceUnit.KM.name
            prefs[Keys.WATER_UNIT] = if (imperial) WaterUnit.OZ.name else WaterUnit.ML.name
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        store.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDynamicColorEnabled(enabled: Boolean) {
        store.edit { it[Keys.DYNAMIC_COLOR_ENABLED] = enabled }
    }

    suspend fun setAvatarGender(gender: AvatarGender) {
        store.edit { it[Keys.AVATAR_GENDER] = gender.name }
    }

    suspend fun setDefaultRestSeconds(seconds: Int) {
        store.edit { it[Keys.DEFAULT_REST_SECONDS] = seconds.coerceIn(30, 300) }
    }

    suspend fun setDefaultBarWeightKg(kg: Double) {
        store.edit { it[Keys.DEFAULT_BAR_WEIGHT_KG] = kg }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        store.edit { it[Keys.NOTIFICATIONS_ENABLED] = enabled }
    }

    suspend fun setRestAlertEnabled(enabled: Boolean) {
        store.edit { it[Keys.REST_ALERT_ENABLED] = enabled }
    }

    suspend fun setRestVibrationEnabled(enabled: Boolean) {
        store.edit { it[Keys.REST_VIBRATION_ENABLED] = enabled }
    }

    suspend fun setVoiceCuesEnabled(enabled: Boolean) {
        store.edit { it[Keys.VOICE_CUES_ENABLED] = enabled }
    }

    suspend fun setCoachingPromptsEnabled(enabled: Boolean) {
        store.edit { it[Keys.COACHING_PROMPTS_ENABLED] = enabled }
    }

    suspend fun setWorkoutReminder(enabled: Boolean, hour: Int) {
        store.edit {
            it[Keys.WORKOUT_REMINDER_ENABLED] = enabled
            it[Keys.WORKOUT_REMINDER_HOUR] = hour.coerceIn(5, 22)
        }
    }

    suspend fun setHydrationReminder(enabled: Boolean) {
        store.edit { it[Keys.HYDRATION_REMINDER_ENABLED] = enabled }
    }

    suspend fun setMealReminder(enabled: Boolean) {
        store.edit { it[Keys.MEAL_REMINDER_ENABLED] = enabled }
    }

    suspend fun upsertCustomReminder(reminder: CustomTimedReminder): List<CustomTimedReminder> {
        var updatedList: List<CustomTimedReminder> = emptyList()
        store.edit { prefs ->
            val decoded = CustomReminderCodec.decode(prefs[Keys.CUSTOM_REMINDERS_JSON].orEmpty())
            val existing = decoded.firstOrNull { it.id == reminder.id }
            val current = decoded.filterNot { it.id == reminder.id }
            val preservedLinkedHabitId = when {
                reminder.category != ReminderCategory.SUPPLEMENT -> null
                reminder.linkedHabitId != null -> reminder.linkedHabitId
                existing != null &&
                    existing.category == ReminderCategory.SUPPLEMENT &&
                    existing.linkedHabitId != null &&
                    reminder.title.trim().equals(existing.title.trim(), ignoreCase = true) -> existing.linkedHabitId
                else -> null
            }
            val merged = current + reminder.copy(
                title = reminder.title.trim(),
                note = reminder.note.trim(),
                hour = reminder.hour.coerceIn(0, 23),
                minute = reminder.minute.coerceIn(0, 59),
                daysOfWeek = reminder.daysOfWeek.filter { it in 1..7 }.toSet().ifEmpty { CustomTimedReminder.ALL_DAYS },
                slotId = when {
                    existing != null && existing.slotId > 0 -> existing.slotId
                    reminder.slotId > 0 -> reminder.slotId
                    else -> 0
                },
                linkedHabitId = preservedLinkedHabitId
            )
            updatedList = CustomReminderCodec.ensureUniqueSlotIds(merged)
                .sortedWith(compareBy<CustomTimedReminder> { it.hour }.thenBy { it.minute }.thenBy { it.title })
            prefs[Keys.CUSTOM_REMINDERS_JSON] = CustomReminderCodec.encode(updatedList)
        }
        return updatedList
    }

    suspend fun toggleCustomReminder(reminderId: String, enabled: Boolean): List<CustomTimedReminder> {
        var updatedList: List<CustomTimedReminder> = emptyList()
        store.edit { prefs ->
            val current = CustomReminderCodec.decode(prefs[Keys.CUSTOM_REMINDERS_JSON].orEmpty())
            updatedList = current.map { item ->
                if (item.id == reminderId) item.copy(enabled = enabled) else item
            }
            prefs[Keys.CUSTOM_REMINDERS_JSON] = CustomReminderCodec.encode(updatedList)
        }
        return updatedList
    }

    suspend fun deleteCustomReminder(reminderId: String): List<CustomTimedReminder> {
        var updatedList: List<CustomTimedReminder> = emptyList()
        store.edit { prefs ->
            val current = CustomReminderCodec.decode(prefs[Keys.CUSTOM_REMINDERS_JSON].orEmpty())
            updatedList = current.filterNot { it.id == reminderId }
            prefs[Keys.CUSTOM_REMINDERS_JSON] = CustomReminderCodec.encode(updatedList)
        }
        return updatedList
    }

    suspend fun toggleDietaryAlert(flagKey: String) {
        store.edit { prefs ->
            val current = prefs[Keys.DIETARY_ALERTS].orEmpty()
                .split(",").map { it.trim() }.filter { it.isNotEmpty() }.toMutableSet()
            if (flagKey in current) current.remove(flagKey) else current.add(flagKey)
            prefs[Keys.DIETARY_ALERTS] = current.sorted().joinToString(",")
        }
    }

    suspend fun setTrainingDayBoost(enabled: Boolean, extraKcal: Int = 250, extraCarbsG: Int = 50) {
        store.edit {
            it[Keys.TRAINING_DAY_BOOST_ENABLED] = enabled
            it[Keys.TRAINING_DAY_EXTRA_KCAL] = extraKcal.coerceIn(50, 1200)
            it[Keys.TRAINING_DAY_EXTRA_CARBS] = extraCarbsG.coerceIn(10, 250)
        }
    }

    suspend fun savePersonalDetails(
        weight: Double, height: Double, age: Int, sex: String, activity: String, goal: String
    ) {
        require(weight in 30.0..250.0 && height in 120.0..240.0 && age in 14..100)
        store.edit {
            it[Keys.DETAILS] = true
            it[Keys.BIOMETRIC_WEIGHT_KG] = weight
            it[Keys.BIOMETRIC_HEIGHT_CM] = height
            it[Keys.BIOMETRIC_AGE_YEARS] = age
            it[Keys.BIOMETRIC_SEX] = sex
            it[Keys.BIOMETRIC_ACTIVITY_LEVEL] = activity
            it[Keys.PRIMARY_GOAL] = goal
        }
    }

    // Device-local diagnostic times must never migrate with a backup.
    suspend fun markHealthSync(write: Boolean) {
        store.edit { it[if (write) Keys.LAST_WRITE else Keys.LAST_READ] = System.currentTimeMillis() }
    }

    suspend fun saveDisplayName(name: String) {
        store.edit { it[Keys.NAME] = name.trim().take(40) }
    }

    suspend fun saveReminderPrivacy(value: ReminderPrivacy) {
        store.edit { it[Keys.PRIVACY] = value.encode() }
    }

    suspend fun setTrainingKit(value: String) {
        store.edit { it[Keys.TRAINING_KIT] = value }
    }

    suspend fun setRestCheckpoint(value: String) {
        store.edit { it[Keys.REST_CHECKPOINT] = value }
    }

    // Do not overwrite a newer plan when an older preview or undo is still on screen.
    suspend fun replacePlan(expected: String, next: String): Boolean {
        var applied = false
        store.edit {
            if (it[Keys.WEEKLY_SPLIT_SCHEDULE].orEmpty() == expected) {
                it[Keys.WEEKLY_SPLIT_SCHEDULE] = next
                applied = true
            }
        }
        return applied
    }

    suspend fun setWeeklySplitScheduleJson(json: String) {
        store.edit { it[Keys.WEEKLY_SPLIT_SCHEDULE] = json }
    }

    suspend fun setActiveWorkoutDraftJson(json: String) {
        store.edit { it[Keys.ACTIVE_WORKOUT_DRAFT] = json }
    }

    suspend fun setIntervalTimerCheckpointJson(json: String) {
        store.edit { it[Keys.INTERVAL_TIMER_CHECKPOINT] = json }
    }

    suspend fun setOutdoorCardioCheckpointJson(json: String) {
        store.edit { it[Keys.OUTDOOR_CARDIO_CHECKPOINT] = json }
    }

    suspend fun setBodyPreferences(hidden: Boolean, waistCm: Double?) {
        store.edit {
            it[Keys.HIDE_WEIGHT_GOAL] = hidden
            if (waistCm != null && waistCm in 20.0..300.0) it[Keys.WAIST_MILESTONE] = waistCm
            else it.remove(Keys.WAIST_MILESTONE)
        }
    }

    suspend fun setGoalWeightKg(kg: Double?) {
        store.edit {
            if (kg == null || kg <= 20.0) {
                it.remove(Keys.GOAL_WEIGHT_KG)
            } else {
                it[Keys.GOAL_WEIGHT_KG] = kg
            }
        }
    }

    suspend fun setPrivacyLockEnabled(enabled: Boolean) {
        store.edit { prefs ->
            prefs[Keys.PRIVACY_LOCK_ENABLED] = enabled && !prefs[Keys.PRIVACY_PIN_HASH].isNullOrBlank()
        }
    }

    suspend fun setPrivacyPin(pinPlaintext: String, enableLock: Boolean = true) {
        require(PinHashHelper.isValidPlaintextPin(pinPlaintext)) {
            "Privacy PIN must be exactly 4 numeric digits."
        }
        val hashed = PinHashHelper.hashPinStrong(pinPlaintext)
        store.edit { prefs ->
            prefs[Keys.PRIVACY_PIN_HASH] = hashed
            prefs[Keys.PRIVACY_LOCK_ENABLED] = enableLock
        }
    }

    suspend fun setPrivacyLock(enabled: Boolean, pinPlaintext: String? = null) {
        if (pinPlaintext != null) {
            setPrivacyPin(pinPlaintext = pinPlaintext, enableLock = enabled)
        } else {
            setPrivacyLockEnabled(enabled)
        }
    }

    suspend fun setStreakPause(
        reason: String,
        untilDateKey: String,
        startDateKey: String = CoreMetricDomain.todayDateKey()
    ) {
        val cleanReason = reason.trim()
        val cleanStart = startDateKey.trim()
        val cleanUntil = untilDateKey.trim()
        store.edit {
            it[Keys.STREAK_PAUSE_REASON] = cleanReason
            it[Keys.STREAK_PAUSE_START] = cleanStart
            it[Keys.STREAK_PAUSE_UNTIL] = cleanUntil
            val existing = StreakPauseCodec.decode(it[Keys.STREAK_PAUSE_HISTORY_JSON].orEmpty())
            val updated = StreakPauseCodec.recordPause(existing, cleanStart, cleanUntil, cleanReason)
            it[Keys.STREAK_PAUSE_HISTORY_JSON] = StreakPauseCodec.encode(updated)
        }
    }

    suspend fun clearStreakPause(todayDateKey: String = CoreMetricDomain.todayDateKey()) {
        store.edit {
            val existing = StreakPauseCodec.decode(it[Keys.STREAK_PAUSE_HISTORY_JSON].orEmpty())
            val trimmed = StreakPauseCodec.endPauseEarly(existing, todayDateKey)
            it[Keys.STREAK_PAUSE_HISTORY_JSON] = StreakPauseCodec.encode(trimmed)
            it.remove(Keys.STREAK_PAUSE_REASON)
            it.remove(Keys.STREAK_PAUSE_START)
            it.remove(Keys.STREAK_PAUSE_UNTIL)
        }
    }

    suspend fun setSimpleSetEntry(simple: Boolean) {
        store.edit { it[Keys.SIMPLE_SETS] = simple }
    }

    suspend fun setLastWater(ml: Int) {
        require(ml in 1..5000)
        store.edit { it[Keys.LAST_WATER] = ml }
    }

    suspend fun setShowFamilyTab(show: Boolean) {
        store.edit { it[Keys.SHOW_FAMILY_TAB] = show }
    }

    suspend fun setCycleTracking(enabled: Boolean, cycleLengthDays: Int = 28) {
        store.edit {
            it[Keys.CYCLE_TRACKING_ENABLED] = enabled
            it[Keys.CYCLE_LENGTH_DAYS] = cycleLengthDays.coerceIn(21, 40)
        }
    }

    suspend fun setHealthConnectSourcePriority(priority: HealthConnectSourcePriority) {
        store.edit {
            it[Keys.HC_SOURCE_PRIORITY] = priority.name
        }
    }

    suspend fun setDailyStepGoal(goalSteps: Int) {
        store.edit {
            it[Keys.DAILY_STEP_GOAL] = goalSteps.coerceIn(1000, 50000)
        }
    }

    suspend fun setPendingAgentWritesJson(json: String) {
        store.edit {
            it[Keys.PENDING_AGENT_WRITES_JSON] = json
        }
    }

    suspend fun setQuickPins(csv: String) {
        store.edit { it[Keys.QUICK_PINS] = csv }
    }

    suspend fun useStarter(order: String, pins: String) {
        store.edit {
            it[Keys.TODAY_CARD_ORDER_CSV] = order
            it[Keys.QUICK_PINS] = pins
        }
    }

    suspend fun setTodayCardLayout(orderCsv: String, hiddenCsv: String) {
        store.edit {
            it[Keys.TODAY_CARD_ORDER_CSV] = orderCsv.trim()
            it[Keys.TODAY_CARD_HIDDEN_CSV] = hiddenCsv.trim()
        }
    }

    suspend fun resetTodayCardLayout() {
        store.edit {
            it.remove(Keys.TODAY_CARD_ORDER_CSV)
            it.remove(Keys.TODAY_CARD_HIDDEN_CSV)
        }
    }

    suspend fun exportBackupJson(): JSONObject {
        val rawPrefs = store.data.first()
        val p = preferencesFlow.first()
        val hasProfile = p.hasConfiguredProfile
        return JSONObject().apply {
            put("hasCompletedOnboarding", p.hasCompletedOnboarding)
            put("hasConfiguredProfile", hasProfile)
            put("weightUnit", p.weightUnit.name)
            put("lengthUnit", p.lengthUnit.name)
            put("distanceUnit", p.distanceUnit.name)
            put("waterUnit", p.waterUnit.name)
            put("themeMode", p.themeMode.name)
            put("dynamicColorEnabled", p.dynamicColorEnabled)
            if (rawPrefs[Keys.AVATAR_GENDER] != null) {
                put("avatarGender", p.avatarGender.name)
            }
            put("defaultRestSeconds", p.defaultRestSeconds)
            put("defaultBarWeightKg", p.defaultBarWeightKg)
            put("displayName", p.displayName)
            put("personalDetailsEdited", p.hasPersonalDetails)
            put("reminderPrivacy", p.privacy.encode())
            put("dailyStepGoal", p.dailyStepGoal)
            put("notificationsEnabled", p.notificationsEnabled)
            put("restAlertEnabled", p.restAlertEnabled)
            put("restVibrationEnabled", p.restVibrationEnabled)
            put("voiceCuesEnabled", p.voiceCuesEnabled)
            put("coachingPromptsEnabled", p.coachingPromptsEnabled)
            put("workoutReminderEnabled", p.workoutReminderEnabled)
            put("workoutReminderHour", p.workoutReminderHour)
            put("hydrationReminderEnabled", p.hydrationReminderEnabled)
            put("mealReminderEnabled", p.mealReminderEnabled)
            put("customRemindersJson", p.customRemindersJson)
            put("dietaryAlertsCsv", p.dietaryAlerts.sorted().joinToString(","))
            put("trainingDayBoostEnabled", p.trainingDayBoostEnabled)
            put("trainingDayExtraKcal", p.trainingDayExtraKcal)
            put("trainingDayExtraCarbsG", p.trainingDayExtraCarbsG)
            put("trainingKitJson", p.trainingKitJson)
            put("weeklySplitScheduleJson", p.weeklySplitScheduleJson)
            if (hasProfile || p.hasPersonalDetails) {
                rawPrefs[Keys.PRIMARY_GOAL]?.let { put("primaryGoal", it) }
                rawPrefs[Keys.BIOMETRIC_SEX]?.let { put("biometricSex", it) }
                rawPrefs[Keys.BIOMETRIC_AGE_YEARS]?.let { put("biometricAgeYears", it.coerceIn(14, 100)) }
                rawPrefs[Keys.BIOMETRIC_HEIGHT_CM]?.let { put("biometricHeightCm", it.coerceIn(120.0, 240.0)) }
                rawPrefs[Keys.BIOMETRIC_WEIGHT_KG]?.let { put("biometricWeightKg", it.coerceIn(30.0, 250.0)) }
                rawPrefs[Keys.BIOMETRIC_ACTIVITY_LEVEL]?.let { put("biometricActivityLevel", it) }
            }
            put("hideWeightGoal", p.hideWeightGoal)
            p.waistMilestoneCm?.let { put("waistMilestoneCm", it) }
            rawPrefs[Keys.GOAL_WEIGHT_KG]?.takeIf { it > 20.0 }?.let { put("goalWeightKg", it) }
            // Device-bound privacy lock & PIN material are intentionally excluded from portable backups (#168).
            put("streakPauseReason", p.streakPauseReason)
            put("streakPauseStartDateKey", p.streakPauseStartDateKey)
            put("streakPauseUntilDateKey", p.streakPauseUntilDateKey)
            put("streakPauseHistoryJson", p.streakPauseHistoryJson)
            put("simpleSetEntry", p.simpleSetEntry)
            put("showFamilyTab", p.showFamilyTab)
            put("cycleTrackingEnabled", p.cycleTrackingEnabled)
            put("cycleLengthDays", p.cycleLengthDays)
            put("healthConnectSourcePriority", p.healthConnectSourcePriority.name)
            put("todayCardOrderCsv", p.todayCardOrderCsv)
            put("quickPins", p.quickPins)
            put("todayCardHiddenCsv", p.todayCardHiddenCsv)
            put("focusPreset", p.focusPreset.name)
            put("quietWorkoutMode", p.quietWorkoutMode)
        }
    }

    suspend fun setFocusPreset(preset: FocusModePreset) {
        store.edit { prefs ->
            prefs[Keys.FOCUS_PRESET] = preset.name
            when (preset) {
                FocusModePreset.GYM_FREAK -> {
                    prefs[Keys.SIMPLE_SETS] = false
                    prefs[Keys.QUIET_WORKOUT_MODE] = false
                    prefs[Keys.TRAINING_DAY_BOOST_ENABLED] = true
                    prefs[Keys.TODAY_CARD_ORDER_CSV] = "essentials,readiness,steps,habits,insights"
                    prefs[Keys.TODAY_CARD_HIDDEN_CSV] = ""
                }
                FocusModePreset.BALANCED_FITNESS -> {
                    prefs[Keys.SIMPLE_SETS] = false
                    prefs[Keys.QUIET_WORKOUT_MODE] = true
                    prefs[Keys.TRAINING_DAY_BOOST_ENABLED] = true
                    prefs[Keys.TODAY_CARD_ORDER_CSV] = "essentials,steps,habits,readiness,insights"
                    prefs[Keys.TODAY_CARD_HIDDEN_CSV] = ""
                }
                FocusModePreset.HEALTHY_LIFESTYLE -> {
                    prefs[Keys.SIMPLE_SETS] = true
                    prefs[Keys.QUIET_WORKOUT_MODE] = true
                    prefs[Keys.TRAINING_DAY_BOOST_ENABLED] = false
                    prefs[Keys.TODAY_CARD_ORDER_CSV] = "essentials,steps,habits,readiness,insights"
                    prefs[Keys.TODAY_CARD_HIDDEN_CSV] = "insights"
                }
            }
        }
    }

    suspend fun setQuietWorkoutMode(enabled: Boolean) {
        store.edit { prefs ->
            prefs[Keys.QUIET_WORKOUT_MODE] = enabled
        }
    }

    suspend fun restoreFromBackupJson(json: JSONObject) {
        store.edit { prefs ->
            if (json.has("hasCompletedOnboarding")) prefs[Keys.HAS_COMPLETED_ONBOARDING] = json.optBoolean("hasCompletedOnboarding", true)
            if (json.has("hasConfiguredProfile")) prefs[Keys.HAS_CONFIGURED_PROFILE] = json.optBoolean("hasConfiguredProfile", false)
            if (json.has("weightUnit")) prefs[Keys.WEIGHT_UNIT] = parseEnum(json.optString("weightUnit"), WeightUnit.KG).name
            if (json.has("lengthUnit")) prefs[Keys.LENGTH_UNIT] = parseEnum(json.optString("lengthUnit"), LengthUnit.CM).name
            if (json.has("distanceUnit")) prefs[Keys.DISTANCE_UNIT] = parseEnum(json.optString("distanceUnit"), DistanceUnit.KM).name
            if (json.has("waterUnit")) prefs[Keys.WATER_UNIT] = parseEnum(json.optString("waterUnit"), WaterUnit.ML).name
            if (json.has("themeMode")) prefs[Keys.THEME_MODE] = parseEnum(json.optString("themeMode"), ThemeMode.DARK).name
            if (json.has("dynamicColorEnabled")) prefs[Keys.DYNAMIC_COLOR_ENABLED] = json.optBoolean("dynamicColorEnabled", false)
            if (json.has("avatarGender") && !json.isNull("avatarGender")) {
                prefs[Keys.AVATAR_GENDER] = parseEnum(json.optString("avatarGender"), AvatarGender.MALE).name
            } else {
                prefs.remove(Keys.AVATAR_GENDER)
            }
            if (json.has("defaultRestSeconds")) prefs[Keys.DEFAULT_REST_SECONDS] = json.optInt("defaultRestSeconds", 90).coerceIn(30, 300)
            if (json.has("defaultBarWeightKg")) prefs[Keys.DEFAULT_BAR_WEIGHT_KG] = json.optDouble("defaultBarWeightKg", 20.0)
            prefs[Keys.NAME] = json.optString("displayName").trim().take(40)
            prefs[Keys.DETAILS] = json.optBoolean("personalDetailsEdited", false)
            prefs[Keys.PRIVACY] = ReminderPrivacy.read(json.optString("reminderPrivacy")).encode()
            if (json.has("dailyStepGoal")) prefs[Keys.DAILY_STEP_GOAL] = json.optInt("dailyStepGoal", 10000).coerceIn(1000, 50000)
            if (json.has("notificationsEnabled")) prefs[Keys.NOTIFICATIONS_ENABLED] = json.optBoolean("notificationsEnabled", true)
            if (json.has("restAlertEnabled")) prefs[Keys.REST_ALERT_ENABLED] = json.optBoolean("restAlertEnabled", true)
            if (json.has("restVibrationEnabled")) prefs[Keys.REST_VIBRATION_ENABLED] = json.optBoolean("restVibrationEnabled", true)
            if (json.has("voiceCuesEnabled")) prefs[Keys.VOICE_CUES_ENABLED] = json.optBoolean("voiceCuesEnabled", true)
            if (json.has("coachingPromptsEnabled")) prefs[Keys.COACHING_PROMPTS_ENABLED] = json.optBoolean("coachingPromptsEnabled", true)
            if (json.has("workoutReminderEnabled")) prefs[Keys.WORKOUT_REMINDER_ENABLED] = json.optBoolean("workoutReminderEnabled", false)
            if (json.has("workoutReminderHour")) prefs[Keys.WORKOUT_REMINDER_HOUR] = json.optInt("workoutReminderHour", 18).coerceIn(5, 22)
            if (json.has("hydrationReminderEnabled")) prefs[Keys.HYDRATION_REMINDER_ENABLED] = json.optBoolean("hydrationReminderEnabled", false)
            if (json.has("mealReminderEnabled")) prefs[Keys.MEAL_REMINDER_ENABLED] = json.optBoolean("mealReminderEnabled", false)
            if (json.has("customRemindersJson")) prefs[Keys.CUSTOM_REMINDERS_JSON] = json.optString("customRemindersJson", "")
            if (json.has("dietaryAlertsCsv")) prefs[Keys.DIETARY_ALERTS] = json.optString("dietaryAlertsCsv", "")
            if (json.has("trainingDayBoostEnabled")) prefs[Keys.TRAINING_DAY_BOOST_ENABLED] = json.optBoolean("trainingDayBoostEnabled", false)
            if (json.has("trainingDayExtraKcal")) prefs[Keys.TRAINING_DAY_EXTRA_KCAL] = json.optInt("trainingDayExtraKcal", 250).coerceIn(50, 1200)
            if (json.has("trainingDayExtraCarbsG")) prefs[Keys.TRAINING_DAY_EXTRA_CARBS] = json.optInt("trainingDayExtraCarbsG", 50).coerceIn(10, 250)
            prefs[Keys.TRAINING_KIT] = json.optString("trainingKitJson", "")
            prefs.remove(Keys.REST_CHECKPOINT)
            if (json.has("weeklySplitScheduleJson")) prefs[Keys.WEEKLY_SPLIT_SCHEDULE] = json.optString("weeklySplitScheduleJson", "")
            val isExplicitGuestBackup = prefs[Keys.DETAILS] != true && json.has("hasConfiguredProfile") && !json.optBoolean("hasConfiguredProfile", false)
            if (!isExplicitGuestBackup && json.has("primaryGoal") && !json.isNull("primaryGoal")) {
                prefs[Keys.PRIMARY_GOAL] = json.optString("primaryGoal", "BUILD_MUSCLE")
            } else {
                prefs.remove(Keys.PRIMARY_GOAL)
            }
            if (!isExplicitGuestBackup && json.has("biometricSex") && !json.isNull("biometricSex")) {
                prefs[Keys.BIOMETRIC_SEX] = json.optString("biometricSex", "MALE")
            } else {
                prefs.remove(Keys.DETAILS)
            prefs.remove(Keys.BIOMETRIC_SEX)
            }
            if (!isExplicitGuestBackup && json.has("biometricAgeYears") && !json.isNull("biometricAgeYears")) {
                prefs[Keys.BIOMETRIC_AGE_YEARS] = json.optInt("biometricAgeYears", 28).coerceIn(14, 100)
            } else {
                prefs.remove(Keys.BIOMETRIC_AGE_YEARS)
            }
            if (!isExplicitGuestBackup && json.has("biometricHeightCm") && !json.isNull("biometricHeightCm")) {
                prefs[Keys.BIOMETRIC_HEIGHT_CM] = json.optDouble("biometricHeightCm", 175.0).coerceIn(120.0, 240.0)
            } else {
                prefs.remove(Keys.BIOMETRIC_HEIGHT_CM)
            }
            if (!isExplicitGuestBackup && json.has("biometricWeightKg") && !json.isNull("biometricWeightKg")) {
                prefs[Keys.BIOMETRIC_WEIGHT_KG] = json.optDouble("biometricWeightKg", 74.0).coerceIn(30.0, 250.0)
            } else {
                prefs.remove(Keys.BIOMETRIC_WEIGHT_KG)
            }
            if (!isExplicitGuestBackup && json.has("biometricActivityLevel") && !json.isNull("biometricActivityLevel")) {
                prefs[Keys.BIOMETRIC_ACTIVITY_LEVEL] = json.optString("biometricActivityLevel", "MODERATE")
            } else {
                prefs.remove(Keys.BIOMETRIC_ACTIVITY_LEVEL)
            }
            prefs[Keys.HIDE_WEIGHT_GOAL] = json.optBoolean("hideWeightGoal", false)
            val waist = json.optDouble("waistMilestoneCm")
            if (waist in 20.0..300.0) prefs[Keys.WAIST_MILESTONE] = waist else prefs.remove(Keys.WAIST_MILESTONE)
            if (json.has("goalWeightKg") && !json.isNull("goalWeightKg")) {
                val gw = json.optDouble("goalWeightKg", -1.0)
                if (gw > 20.0) prefs[Keys.GOAL_WEIGHT_KG] = gw else prefs.remove(Keys.GOAL_WEIGHT_KG)
            } else {
                prefs.remove(Keys.GOAL_WEIGHT_KG)
            }
            // Preserve destination device privacy lock & PIN across backup restores; ignore any legacy lock fields (#168).
            if (json.has("streakPauseReason")) prefs[Keys.STREAK_PAUSE_REASON] = json.optString("streakPauseReason", "")
            if (json.has("streakPauseStartDateKey")) prefs[Keys.STREAK_PAUSE_START] = json.optString("streakPauseStartDateKey", "")
            if (json.has("streakPauseUntilDateKey")) prefs[Keys.STREAK_PAUSE_UNTIL] = json.optString("streakPauseUntilDateKey", "")
            if (json.has("streakPauseHistoryJson")) prefs[Keys.STREAK_PAUSE_HISTORY_JSON] = json.optString("streakPauseHistoryJson", "")
            if (json.has("simpleSetEntry")) prefs[Keys.SIMPLE_SETS] = json.optBoolean("simpleSetEntry", false)
            if (json.has("showFamilyTab")) prefs[Keys.SHOW_FAMILY_TAB] = json.optBoolean("showFamilyTab", true)
            if (json.has("cycleTrackingEnabled")) prefs[Keys.CYCLE_TRACKING_ENABLED] = json.optBoolean("cycleTrackingEnabled", false)
            if (json.has("cycleLengthDays")) prefs[Keys.CYCLE_LENGTH_DAYS] = json.optInt("cycleLengthDays", 28).coerceIn(21, 40)
            if (json.has("healthConnectSourcePriority")) {
                prefs[Keys.HC_SOURCE_PRIORITY] = parseEnum(
                    json.optString("healthConnectSourcePriority"),
                    HealthConnectSourcePriority.AUTO
                ).name
            }
            if (json.has("todayCardOrderCsv")) {
                prefs[Keys.TODAY_CARD_ORDER_CSV] = json.optString("todayCardOrderCsv", "")
            }
            prefs[Keys.QUICK_PINS] = json.optString("quickPins", "water,workout")
            if (json.has("todayCardHiddenCsv")) {
                prefs[Keys.TODAY_CARD_HIDDEN_CSV] = json.optString("todayCardHiddenCsv", "")
            }
            if (json.has("focusPreset")) {
                prefs[Keys.FOCUS_PRESET] = parseEnum(json.optString("focusPreset"), FocusModePreset.BALANCED_FITNESS).name
            }
            if (json.has("quietWorkoutMode")) {
                prefs[Keys.QUIET_WORKOUT_MODE] = json.optBoolean("quietWorkoutMode", true)
            }
        }
    }

    private inline fun <reified T : Enum<T>> parseEnum(raw: String?, fallback: T): T {
        if (raw == null) return fallback
        return runCatching { enumValueOf<T>(raw) }.getOrDefault(fallback)
    }
}
