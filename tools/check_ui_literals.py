"""Check the migrated Compose files for newly introduced inline text."""
from pathlib import Path
import re
import sys

root = Path(__file__).resolve().parents[1] / "app/src/main/java/app/rynpace/github/ui"
paths = ["ConfirmRemoval.kt", "settings/PrivacyCenter.kt", "settings/SettingsRows.kt"]
allowed = {"", "DELETE", "package", "reset_open", "reset_phrase", "reset_cancel",
           "reset_submit", "removal_confirm", "removal_cancel", "privacy_$section",
           "privacy_app_info", "privacy_disconnect_$index"}
problems = []
for path in paths:
    for line_number, line in enumerate((root / path).read_text(encoding="utf-8").splitlines(), 1):
        if line.lstrip().startswith(("//", "*", "/**")):
            continue
        for match in re.finditer(r'"((?:[^"\\]|\\.)*)"', line):
            if match.group(1) not in allowed:
                problems.append(f"{path}:{line_number} check {match.group(0)}")
        if '"""' in line:
            problems.append(f"{path}:{line_number} check multiline string")
# Feature files may still contain dynamic messages. Keep standalone Text labels
# from slipping back into Kotlin after the resource migration.
feature_files = [
    "settings/SettingsScreen.kt", "settings/SettingsImportRestoreDialogs.kt",
    "workout/WorkoutScreen.kt", "workout/WorkoutSetEditor.kt",
    "workout/WorkoutSummary.kt", "workout/WorkoutHistoryCards.kt",
    "workout/ExercisePickerContent.kt", "wellness/WellnessScreen.kt",
    "wellness/WellnessDialogs.kt", "wellness/WeeklyReview.kt",
    "nutrition/NutritionScreen.kt", "nutrition/DiaryMealCard.kt",
    "nutrition/FoodEntryDialogs.kt", "nutrition/NutritionSummary.kt"
]
# Only display-only numeric interpolation remains as a direct Text literal.
numeric_only = {'"${review.consistencyScore}"', '"$score"', '"${kotlin.math.abs(remaining)}"'}
label = re.compile(r'(?<![\w.])Text\(\s*(?:text\s*=\s*)?("(?:[^"\\\n]|\\.)*"|")')
for path in feature_files:
    source = (root / path).read_text(encoding="utf-8")
    for match in re.finditer(r'(?:contentDescription\s*=|showSnackbar\()\s*"', source):
        line_number = source.count("\n", 0, match.start()) + 1
        problems.append(f"{path}:{line_number} move feedback or description to resources")
    for match in label.finditer(source):
        value = match.group(1)
        if value not in numeric_only:
            line_number = source.count("\n", 0, match.start()) + 1
            problems.append(f"{path}:{line_number} move label to resources: {value}")

# Exact values reviewed after moving indirect labels into resources. These are
# saved names, filter keys, unit formatting, short notations and test metadata.
# Keep exceptions per file so additions are reviewed in the relevant feature.
reviewed = {
    # Identifiers used for actions, system intents and CSV samples with importer headers.
    "settings/SettingsScreen.kt": {
        "schedule", "test", "preview/${item.id}", "preview/${it.id}", "WORKOUTS", "NUTRITION",
        "package", "text/csv", "androidx.health.ACTION_HEALTH_CONNECT_SETTINGS",
        "market://details?id=com.google.android.apps.healthdata",
        "https://play.google.com/store/apps/details?id=com.google.android.apps.healthdata",
        r"Date,Workout Name,Exercise Name,Weight,Reps\n2026-04-01,Push Day,Barbell Bench Press,80,8",
        r"Date,Meal,Food,Calories,Protein,Carbs,Fat\n2026-04-01,Lunch,Chicken Rice Bowl,620,48,65,14",
    },
    # CSV mapping keys and stable backup section identifiers.
    "settings/SettingsImportRestoreDialogs.kt": {
        "Date", "Exercise", "Weight", "Reps", "Duration", "Food Name", "Calories", "Meal",
        "workouts", "foodLogs", "biometrics", "habits", "cardio", "routines", "familyGroups",
        "progressPhotos", "wellness",
    },
    "settings/SettingsLabels.kt": set(),
    # Provider keys, badge IDs, habit matching and per-record sync identifiers.
    "wellness/WellnessViewModel.kt": {
        "Steps", "Weight", "Resting HR", "Heart Rate", "Sleep",
        "first_workout", "fuel_streak", "ten_k_steps", "hydration_hero", "habit_sweep", "pr_crusher",
        "mobility", "stretch", "coremetric_weight_${entry.id}_${entry.recordedAtEpochMs}", "UNCHECKED_CAST",
    },
    "workout/WorkoutScreen.kt": {
        "All", "Custom", "Strength Session", "Strength & Hypertrophy", "Mobility & Core Flow",
        "${cardio.activityType} · ${cardio.dateKey}",
    },
    "workout/WorkoutSetEditor.kt": {
        "A", "B", "C", "W", "D", "F", "kg", "DROP", "FAILURE", "NORMAL", "WARMUP", "${idx + 1}",
        "0–1 RIR", "1 RIR", "1–2 RIR", "2 RIR", "2–3 RIR", "3 RIR", "3–4 RIR", "4 RIR", "Max", "RIR",
    },
    "workout/WorkoutSummary.kt": {"${summary.sessionWithSets.sets.size}"},
    "workout/WorkoutHistoryCards.kt": {
        " [SS $it]", " • ${UnitFormatters.formatDistance(item.distanceKm, prefs.distanceUnit)}",
        " • @${if (it % 1.0 == 0.0) it.toInt() else it}", "DROP", "FAILURE", "Full Body", "WARMUP",
        "[D] ", "[F] ", "[W] ",
    },
    "workout/ExercisePickerContent.kt": {
        "All", "Barbell", "Bodyweight", "Cable", "Chest", "Dumbbell", "Full Body", "Kettlebell", "Machine",
        "inspect_exercise_${template.name.lowercase().replace(Regex(",
    },
    "wellness/WellnessDialogs.kt": {"Activity", "Daily", "Nutrition", "Recovery"},
    "wellness/WellnessScreen.kt": {"${it.toInt()}k", "%,d", "%.1fk", "Supplement"},
    "wellness/WeeklyInsight.kt": set(),
    "wellness/WeeklyReview.kt": {
        "$sign${UnitFormatters.formatWeight(d, prefs.weightUnit)}", "${review.avgCalories7d}",
        "${review.consistencyScore}", "${review.workoutsThisWeek}",
    },
    "nutrition/DiaryMealCard.kt": {"$score", "C", "F", "Meal Prep Batch", "P", "Saved Recipe"},
    "nutrition/NutritionScreen.kt": {"Quick Add Calories", "Quick Entry"},
    "nutrition/FoodEntryDialogs.kt": {"%.1f"},
    "nutrition/NutritionSummary.kt": {
        "$effectiveCalorieTarget", "${kotlin.math.abs(remaining)}", "${state.consumedCalories}",
        "${state.consumedCarbsG.toInt()}g", "${state.consumedFatG.toInt()}g",
        "${state.consumedProteinG.toInt()}g", "+${state.exerciseCaloriesBurned}",
    },
}
machine_key = re.compile(r'(?:\.testTag\(|\bkey\s*=\s*(?:\{\s*)?|testTag(?:Override)?\s*=\s*)$')
for path, exceptions in reviewed.items():
    for number, line in enumerate((root / path).read_text(encoding="utf-8").splitlines(), 1):
        if line.lstrip().startswith(("//", "*", "/**")):
            continue
        if '"""' in line:
            problems.append(f"{path}:{number} review multiline string")
        for match in re.finditer(r'"((?:[^"\\]|\\.)*)"', line):
            value = match[1]
            if machine_key.search(line[:match.start()]) or not any(c.isalpha() for c in value):
                continue
            if value not in exceptions:
                problems.append(f"{path}:{number} review indirect label {value}")

# Search aliases remain machine-readable. Display text must be a resource reference.
for line_number, line in enumerate((root / "settings/SettingsSearchIndex.kt").read_text().splitlines(), 1):
    if re.match(r"\s*(?:title|subtitle|label|description)\s*=\s*(?!\s*R\.string\.)", line):
        problems.append(f"SettingsSearchIndex.kt:{line_number} use a named search label resource")

# Category keys are serialized data. Only the display value is translatable.
category = re.compile(r'^\s*"[^"]+" -> getString\(R\.string\.\w+\)$')
for line_number, line in enumerate((root / "TrackingLabels.kt").read_text().splitlines(), 1):
    if '"' in line and not category.match(line):
        problems.append(f"TrackingLabels.kt:{line_number} check category label")

if problems:
    sys.exit("\n".join(problems))
print(f"Checked {len(paths)} complete files and {len(feature_files)} files for Text templates, descriptions and direct feedback")
print(f"Reviewed indirect literals in {len(reviewed)} files")
