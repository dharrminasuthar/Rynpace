package app.rynpace.github.ui.settings

import androidx.annotation.StringRes
import app.rynpace.github.R
import app.rynpace.github.data.CsvExportScope
import app.rynpace.github.data.CsvWeightUnitAssumption
import app.rynpace.github.data.preferences.DietaryAlertFlag
import app.rynpace.github.data.preferences.ThemeMode
import app.rynpace.github.data.preferences.HealthConnectSourcePriority

@StringRes
internal fun CsvExportScope.labelRes(): Int = when (this) {
    CsvExportScope.WORKOUTS -> R.string.settings_csv_scope_workouts
    CsvExportScope.NUTRITION -> R.string.settings_csv_scope_nutrition
    CsvExportScope.BIOMETRICS -> R.string.settings_csv_scope_biometrics
    CsvExportScope.COMBINED -> R.string.settings_csv_scope_combined
}

@StringRes
internal fun CsvWeightUnitAssumption.labelRes(): Int = when (this) {
    CsvWeightUnitAssumption.AUTO -> R.string.settings_csv_weight_auto
    CsvWeightUnitAssumption.KG -> R.string.settings_csv_weight_kg
    CsvWeightUnitAssumption.LB -> R.string.settings_csv_weight_lb
}

@StringRes
internal fun DietaryAlertFlag.labelRes(): Int = when (this) {
    DietaryAlertFlag.GLUTEN -> R.string.settings_diet_gluten
    DietaryAlertFlag.DAIRY -> R.string.settings_diet_dairy
    DietaryAlertFlag.NUTS -> R.string.settings_diet_nuts
    DietaryAlertFlag.SOY -> R.string.settings_diet_soy
    DietaryAlertFlag.EGGS -> R.string.settings_diet_eggs
    DietaryAlertFlag.VEGAN -> R.string.settings_diet_vegan
    DietaryAlertFlag.LOW_SODIUM -> R.string.settings_diet_low_sodium
    DietaryAlertFlag.LOW_SUGAR -> R.string.settings_diet_low_sugar
}

@StringRes
internal fun ThemeMode.labelRes(): Int = when (this) {
    ThemeMode.LIGHT -> R.string.settings_theme_mode_light
    ThemeMode.DARK -> R.string.settings_theme_mode_dark
    ThemeMode.SYSTEM -> R.string.settings_theme_mode_system
}

@StringRes
internal fun HealthConnectSourcePriority.labelRes(): Int = when (this) {
    HealthConnectSourcePriority.AUTO -> R.string.settings_sync_source_auto
    HealthConnectSourcePriority.GARMIN -> R.string.settings_sync_source_garmin
    HealthConnectSourcePriority.SAMSUNG -> R.string.settings_sync_source_samsung
    HealthConnectSourcePriority.FITBIT -> R.string.settings_sync_source_fitbit
    HealthConnectSourcePriority.OURA -> R.string.settings_sync_source_oura
    HealthConnectSourcePriority.GOOGLE_FIT -> R.string.settings_sync_source_google_fit
    HealthConnectSourcePriority.COREMETRIC -> R.string.settings_sync_source_coremetric
}
