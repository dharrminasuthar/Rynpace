package app.rynpace.github.ui.settings

import android.content.res.Resources
import androidx.annotation.StringRes
import app.rynpace.github.R

/**
 * Audit 17: Categorized & searchable Settings index with localized labels and rich synonyms.
 * Navigating to a match jumps to the target section without automatically activating
 * toggles or destructive actions.
 */
enum class SettingsCategory(
    val id: String,
    @StringRes val label: Int,
    @StringRes val description: Int
) {
    UNITS_APPEARANCE(
        id = "units_appearance",
        label = R.string.settings_search_units_appearance_label,
        description = R.string.settings_search_units_appearance_description
    ),
    GOALS_TRAINING(
        id = "goals_training",
        label = R.string.settings_search_goals_training_label,
        description = R.string.settings_search_goals_training_description
    ),
    REMINDERS_NOTIFICATIONS(
        id = "reminders_notifications",
        label = R.string.settings_search_reminders_notifications_label,
        description = R.string.settings_search_reminders_notifications_description
    ),
    BACKUP_DATA(
        id = "backup_data",
        label = R.string.settings_search_backup_data_label,
        description = R.string.settings_search_backup_data_description
    ),
    PRIVACY_ACCESS(
        id = "privacy_access",
        label = R.string.settings_search_privacy_access_label,
        description = R.string.settings_search_privacy_access_description
    ),
    AI_INTEGRATIONS(
        id = "ai_integrations",
        label = R.string.settings_search_ai_integrations_label,
        description = R.string.settings_search_ai_integrations_description
    )
}

data class SettingsSearchEntry(
    val id: String,
    val sectionKey: String,
    @StringRes val title: Int,
    @StringRes val subtitle: Int,
    val category: SettingsCategory,
    val keywords: List<String>,
    val requiresConfirmation: Boolean = false
)

object SettingsSectionKeys {
    const val NAVIGATION = "customize_navigation"
    const val FOCUS_MODULES = "focus_modules"
    const val FAMILY_GROUPS = "family_groups"
    const val UNITS_MEASUREMENTS = "units_measurements"
    const val APPEARANCE_THEME = "appearance_theme"
    const val DAILY_TARGETS = "daily_targets"
    const val SMART_NUTRITION = "smart_nutrition"
    const val WORKOUT_DEFAULTS = "workout_defaults"
    const val NOTIFICATIONS_REMINDERS = "notifications_reminders"
    const val BACKUP_RESTORE = "backup_restore"
    const val STORAGE_3D = "storage_3d"
    const val HEALTH_CONNECT = "health_connect"
    const val PRIVACY_LOCK = "privacy_lock"
    const val PERMISSIONS = "permissions"
    const val AI_MODELS_BRIDGE = "ai_models_bridge"
    const val ABOUT_RYNPACE = "about_rynpace"

    val orderedKeys: List<String> = listOf(
        NAVIGATION,
        FOCUS_MODULES,
        UNITS_MEASUREMENTS,
        DAILY_TARGETS,
        SMART_NUTRITION,
        WORKOUT_DEFAULTS,
        NOTIFICATIONS_REMINDERS,
        STORAGE_3D,
        BACKUP_RESTORE,
        HEALTH_CONNECT,
        APPEARANCE_THEME,
        PRIVACY_LOCK,
        PERMISSIONS,
        AI_MODELS_BRIDGE,
        ABOUT_RYNPACE
    )
}

object SettingsSearchIndex {
    val entries: List<SettingsSearchEntry> = listOf(
        SettingsSearchEntry(
            id = SettingsSectionKeys.FAMILY_GROUPS,
            sectionKey = SettingsSectionKeys.FAMILY_GROUPS,
            title = R.string.ux_family_destination,
            subtitle = R.string.ux_family_details,
            category = SettingsCategory.BACKUP_DATA,
            keywords = listOf("family", "group", "household", "invite", "pack", "members")
        ),
        SettingsSearchEntry(
            id = "navigation", sectionKey = SettingsSectionKeys.NAVIGATION,
            title = R.string.ux_configure,
            subtitle = R.string.ux_choose_family,
            category = SettingsCategory.UNITS_APPEARANCE,
            keywords = listOf("family", "navigation", "hide", "tabs", "pin", "quick log")
        ),
        SettingsSearchEntry(
            id = "units_weight",
            sectionKey = SettingsSectionKeys.UNITS_MEASUREMENTS,
            title = R.string.settings_search_units_weight_title,
            subtitle = R.string.settings_search_units_weight_subtitle,
            category = SettingsCategory.UNITS_APPEARANCE,
            keywords = listOf(
                "pounds", "pound", "lbs", "lb", "kilograms", "kilogram", "kg", "kgs",
                "imperial", "metric", "units", "weight", "ounces", "oz", "ml", "liters",
                "miles", "mi", "km", "kilometers", "inches", "in", "cm", "centimeters",
                "measurements", "water unit", "distance unit"
            )
        ),
        SettingsSearchEntry(
            id = "appearance_theme",
            sectionKey = SettingsSectionKeys.APPEARANCE_THEME,
            title = R.string.settings_search_appearance_theme_title,
            subtitle = R.string.settings_search_appearance_theme_subtitle,
            category = SettingsCategory.UNITS_APPEARANCE,
            keywords = listOf(
                "dark mode", "light mode", "theme", "appearance", "colors", "wallpaper",
                "material you", "dynamic color", "display"
            )
        ),
        SettingsSearchEntry(
            id = "daily_targets_tdee",
            sectionKey = SettingsSectionKeys.DAILY_TARGETS,
            title = R.string.settings_search_daily_targets_tdee_title,
            subtitle = R.string.settings_search_daily_targets_tdee_subtitle,
            category = SettingsCategory.GOALS_TRAINING,
            keywords = listOf(
                "profile", "personal details", "height", "age", "calories", "kcal", "macros", "protein", "carbs", "fat", "tdee", "bmr",
                "calculator", "step goal", "steps", "water goal", "hydration goal", "targets", "goals"
            )
        ),
        SettingsSearchEntry(
            id = "smart_nutrition_allergens",
            sectionKey = SettingsSectionKeys.SMART_NUTRITION,
            title = R.string.settings_search_smart_nutrition_allergens_title,
            subtitle = R.string.settings_search_smart_nutrition_allergens_subtitle,
            category = SettingsCategory.GOALS_TRAINING,
            keywords = listOf(
                "allergen", "allergens", "dietary", "gluten", "dairy", "peanut", "nut",
                "vegan", "vegetarian", "soy", "carb boost", "training day", "barcode flags"
            )
        ),
        SettingsSearchEntry(
            id = "workout_defaults",
            sectionKey = SettingsSectionKeys.WORKOUT_DEFAULTS,
            title = R.string.settings_search_workout_defaults_title,
            subtitle = R.string.settings_search_workout_defaults_subtitle,
            category = SettingsCategory.GOALS_TRAINING,
            keywords = listOf(
                "equipment", "time available", "rest timer", "barbell", "plate calculator", "vibration", "haptic",
                "voice countdown", "coaching", "cycle", "menstrual", "physiology", "workout"
            )
        ),
        SettingsSearchEntry(
            id = "reminders_notifications",
            sectionKey = SettingsSectionKeys.NOTIFICATIONS_REMINDERS,
            title = R.string.settings_search_reminders_notifications_title,
            subtitle = R.string.settings_search_reminders_notifications_subtitle,
            category = SettingsCategory.REMINDERS_NOTIFICATIONS,
            keywords = listOf(
                "reminders", "reminder", "notifications", "notification", "alerts", "alert",
                "schedule", "scheduled", "supplement", "creatine", "quiet hours", "weigh-in", "neutral", "hydration reminder",
                "meal reminder", "workout reminder", "timer alert", "test notification", "alarm"
            )
        ),
        SettingsSearchEntry(
            id = "backup_restore",
            sectionKey = SettingsSectionKeys.BACKUP_RESTORE,
            title = R.string.settings_search_backup_restore_title,
            subtitle = R.string.settings_search_backup_restore_subtitle,
            category = SettingsCategory.BACKUP_DATA,
            keywords = listOf(
                "backup", "backups", "restore", "export", "encrypt", "encrypted", "password",
                "json", "transfer", "wifi", "wi-fi", "lan sync", "iphone", "save data", "recover"
            ),
            requiresConfirmation = true
        ),
        SettingsSearchEntry(
            id = "csv_migration",
            sectionKey = SettingsSectionKeys.BACKUP_RESTORE,
            title = R.string.settings_search_csv_migration_title,
            subtitle = R.string.settings_search_csv_migration_subtitle,
            category = SettingsCategory.BACKUP_DATA,
            keywords = listOf(
                "csv", "import", "migrate", "migration", "hevy", "strong", "fitnotes",
                "myfitnesspal", "cronometer", "spreadsheet", "columns", "mapping"
            ),
            requiresConfirmation = true
        ),
        SettingsSearchEntry(
            id = "health_connect",
            sectionKey = SettingsSectionKeys.HEALTH_CONNECT,
            title = R.string.settings_search_health_connect_title,
            subtitle = R.string.settings_search_health_connect_subtitle,
            category = SettingsCategory.BACKUP_DATA,
            keywords = listOf(
                "health connect", "fitbit", "watch", "wearable", "garmin", "samsung", "oura", "google fit",
                "watch", "sync", "sleep sync", "steps sync"
            )
        ),
        SettingsSearchEntry(
            id = "privacy_lock",
            sectionKey = SettingsSectionKeys.PRIVACY_LOCK,
            title = R.string.settings_search_privacy_lock_title,
            subtitle = R.string.settings_search_privacy_lock_subtitle,
            category = SettingsCategory.PRIVACY_ACCESS,
            keywords = listOf(
                "pin", "lock", "biometric", "fingerprint", "passcode", "privacy", "security",
                "protect", "erase", "wipe", "reset", "delete data"
            )
        ),
        SettingsSearchEntry(
            id = "permissions_status",
            sectionKey = SettingsSectionKeys.PERMISSIONS,
            title = R.string.settings_search_permissions_status_title,
            subtitle = R.string.settings_search_permissions_status_subtitle,
            category = SettingsCategory.PRIVACY_ACCESS,
            keywords = listOf(
                "permissions", "permission", "camera", "activity recognition", "step sensor",
                "access", "android settings", "revoke"
            )
        ),
        SettingsSearchEntry(
            id = "ai_models_bridge",
            sectionKey = SettingsSectionKeys.AI_MODELS_BRIDGE,
            title = R.string.settings_ai_title_friendly,
            subtitle = R.string.settings_ai_subtitle_friendly,
            category = SettingsCategory.AI_INTEGRATIONS,
            keywords = listOf(
                "ai", "gemini", "chatgpt", "openai", "claude", "anthropic", "ollama",
                "mcp", "rest", "bridge", "api", "key", "byok", "agent", "llm"
            )
        ),
        SettingsSearchEntry(
            id = "storage_3d",
            sectionKey = SettingsSectionKeys.STORAGE_3D,
            title = R.string.settings_3d_storage_title,
            subtitle = R.string.settings_3d_storage_subtitle,
            category = SettingsCategory.BACKUP_DATA,
            keywords = listOf(
                "3d", "exercise", "cache", "storage", "offline", "clips", "download", "pack", "clear", "talktofit"
            )
        ),
        SettingsSearchEntry(
            id = "about_rynpace",
            sectionKey = SettingsSectionKeys.ABOUT_RYNPACE,
            title = R.string.settings_about_title,
            subtitle = R.string.settings_about_subtitle,
            category = SettingsCategory.PRIVACY_ACCESS,
            keywords = listOf(
                "about", "version", "build", "license", "agpl", "mit", "open source", "credits", "rynpace"
            )
        ),
        SettingsSearchEntry(
            id = "focus_modules",
            sectionKey = SettingsSectionKeys.FOCUS_MODULES,
            title = R.string.settings_focus_modules_title,
            subtitle = R.string.settings_focus_modules_subtitle,
            category = SettingsCategory.GOALS_TRAINING,
            keywords = listOf(
                "focus", "mode", "preset", "modules", "gym freak", "healthy lifestyle", "balanced", "quiet workout"
            )
        )
    )

    @StringRes
    fun titleResForSection(sectionKey: String): Int =
        entries.firstOrNull { it.sectionKey == sectionKey }?.title ?: R.string.settings_profile_title

    fun entriesForCategory(category: SettingsCategory): List<SettingsSearchEntry> =
        entries.filter { it.category == category }

    fun search(resources: Resources, query: String): List<SettingsSearchEntry> {
        val normalized = query.trim().lowercase()
        if (normalized.isEmpty()) return emptyList()
        val tokens = normalized.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (tokens.isEmpty()) return emptyList()

        return entries.mapNotNull { entry ->
            val titleLower = resources.getString(entry.title).lowercase()
            val subtitleLower = resources.getString(entry.subtitle).lowercase()
            val categoryLower = resources.getString(entry.category.label).lowercase()
            val keywordsLower = entry.keywords.map { it.lowercase() }

            var score = 0
            val allTokensMatch = tokens.all { token ->
                var tokenMatched = false
                if (keywordsLower.any { it == token }) {
                    score += 100
                    tokenMatched = true
                } else if (titleLower.contains(token)) {
                    score += 80
                    tokenMatched = true
                } else if (keywordsLower.any { it.startsWith(token) || it.contains(token) }) {
                    score += 65
                    tokenMatched = true
                } else if (categoryLower.contains(token)) {
                    score += 40
                    tokenMatched = true
                } else if (subtitleLower.contains(token)) {
                    score += 30
                    tokenMatched = true
                }
                tokenMatched
            }
            if (allTokensMatch) entry to score else null
        }
            .sortedByDescending { it.second }
            .map { it.first }
    }
}
