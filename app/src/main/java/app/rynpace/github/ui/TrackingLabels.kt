package app.rynpace.github.ui

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import app.rynpace.github.R
import app.rynpace.github.data.MealSlot

@StringRes
internal fun MealSlot.labelRes(): Int = when (this) {
    MealSlot.BREAKFAST -> R.string.meal_slot_breakfast
    MealSlot.LUNCH -> R.string.meal_slot_lunch
    MealSlot.DINNER -> R.string.meal_slot_dinner
    MealSlot.SNACKS -> R.string.meal_slot_snacks
}

// Match only built-in keys. Imported or user-defined categories must round-trip unchanged.
internal fun Resources.categoryLabel(value: String): String = when (value) {
    "Abs & Core" -> getString(R.string.category_abs_core)
    "Activity" -> getString(R.string.category_activity)
    "All" -> getString(R.string.category_all)
    "Arms" -> getString(R.string.category_arms)
    "Back" -> getString(R.string.category_back)
    "Barbell" -> getString(R.string.category_barbell)
    "Barbell & Flat Bench" -> getString(R.string.category_barbell_flat_bench)
    "Barbell & Rack" -> getString(R.string.category_barbell_rack)
    "Barbell / Dumbbells" -> getString(R.string.category_barbell_dumbbells)
    "Barbell / Dumbbells / Bodyweight" -> getString(R.string.category_barbell_dumbbells_bodyweight)
    "Barbell / Dumbbells / Cable" -> getString(R.string.category_barbell_dumbbells_cable)
    "Barbell / EZ-Bar" -> getString(R.string.category_barbell_ez_bar)
    "Bench & Weights" -> getString(R.string.category_bench_weights)
    "Bench / Bodyweight" -> getString(R.string.category_bench_bodyweight)
    "Biceps" -> getString(R.string.category_biceps)
    "Bodyweight" -> getString(R.string.category_bodyweight)
    "Bodyweight / Gym" -> getString(R.string.category_bodyweight_gym)
    "Bodyweight / Mat" -> getString(R.string.category_bodyweight_mat)
    "Bodyweight / Plate" -> getString(R.string.category_bodyweight_plate)
    "Cable" -> getString(R.string.category_cable)
    "Cable / Gym Equipment" -> getString(R.string.category_cable_gym_equipment)
    "Cable Machine" -> getString(R.string.category_cable_machine)
    "Cable Rope" -> getString(R.string.category_cable_rope)
    "Cables / Dumbbells" -> getString(R.string.category_cables_dumbbells)
    "Calves" -> getString(R.string.category_calves)
    "Chest" -> getString(R.string.category_chest)
    "Core" -> getString(R.string.category_core)
    "Custom" -> getString(R.string.category_custom)
    "Custom / Unspecified" -> getString(R.string.category_custom_unspecified)
    "Daily" -> getString(R.string.category_daily)
    "Dual Cable Machine" -> getString(R.string.category_dual_cable_machine)
    "Dumbbell" -> getString(R.string.category_dumbbell)
    "Dumbbell / Cable" -> getString(R.string.category_dumbbell_cable)
    "Dumbbells" -> getString(R.string.category_dumbbells)
    "Dumbbells & Bench" -> getString(R.string.category_dumbbells_bench)
    "Dumbbells & Incline Bench" -> getString(R.string.category_dumbbells_incline_bench)
    "Dumbbells / Bodyweight" -> getString(R.string.category_dumbbells_bodyweight)
    "Dumbbells / Cable" -> getString(R.string.category_dumbbells_cable)
    "Full Body" -> getString(R.string.category_full_body)
    "Glutes" -> getString(R.string.category_glutes)
    "Gym Equipment" -> getString(R.string.category_gym_equipment)
    "Hamstrings" -> getString(R.string.category_hamstrings)
    "Kettlebell" -> getString(R.string.category_kettlebell)
    "Lats" -> getString(R.string.category_lats)
    "Leg Press Machine" -> getString(R.string.category_leg_press_machine)
    "Legs" -> getString(R.string.category_legs)
    "Lower Back" -> getString(R.string.category_lower_back)
    "Machine" -> getString(R.string.category_machine)
    "Nutrition" -> getString(R.string.category_nutrition)
    "Pull-Up Bar" -> getString(R.string.category_pull_up_bar)
    "Quads" -> getString(R.string.category_quads)
    "Recovery" -> getString(R.string.category_recovery)
    "Shoulders" -> getString(R.string.category_shoulders)
    "Supplement" -> getString(R.string.category_supplement)
    "Triceps" -> getString(R.string.category_triceps)
    "Upper Back" -> getString(R.string.category_upper_back)
    else -> value
}

@Composable
internal fun categoryLabel(value: String): String =
    androidx.compose.ui.platform.LocalResources.current.categoryLabel(value)
