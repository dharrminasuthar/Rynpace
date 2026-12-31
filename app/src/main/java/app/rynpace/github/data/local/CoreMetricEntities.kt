package app.rynpace.github.data.local

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(
    tableName = "workout_sessions",
    indices = [Index("dateKey"), Index("startedAtEpochMs")]
)
data class WorkoutSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val dateKey: String,
    val startedAtEpochMs: Long,
    val durationMinutes: Int,
    val notes: String = "",
    val totalVolumeKg: Double = 0.0,
    val estimatedCaloriesBurned: Int = 0,
    val prCount: Int = 0,
    @androidx.room.ColumnInfo(defaultValue = "'UNKNOWN'") val origin: String = "UNKNOWN",
    @androidx.room.ColumnInfo(defaultValue = "'UNKNOWN'") val durationMethod: String = "UNKNOWN"
)

fun WorkoutSessionEntity.durationSourceLabel(): String {
    val source = when (origin) {
        "LOCAL" -> "Local"
        "CSV" -> "Imported CSV"
        else -> "Origin unknown"
    }
    val method = when (durationMethod) {
        "RECORDED_DURATION" -> "recorded duration"
        "USER_CORRECTED" -> "edited duration"
        "START_END_TIMESTAMPS" -> "duration from timestamps"
        "ESTIMATED_FROM_SETS" -> "duration estimated from sets"
        else -> "duration method unknown"
    }
    return "$source · $method"
}

// A legacy migration backfilled MANUAL and zero for unrecorded metadata.
fun BiometricLogEntity.knownSource(): String =
    if (sourceType == "MANUAL" && recordedAtEpochMs <= 0L) "UNKNOWN" else sourceType

fun BiometricLogEntity.sourceLabel(): String = when (knownSource()) {
    "AI_APPROVED" -> "Approved AI entry"
    "HEALTH_CONNECT" -> "Health Connect"
    "MANUAL" -> "Manual entry"
    "ONBOARDING" -> "Setup"
    else -> "Source unknown"
}

@Entity(
    tableName = "workout_sets",
    foreignKeys = [
        ForeignKey(
            entity = WorkoutSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sessionId"), Index("exerciseName")]
)
data class WorkoutSetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sessionId: Long,
    val exerciseName: String,
    val muscleGroup: String,
    val setOrder: Int,
    val weightKg: Double,
    val reps: Int,
    val completed: Boolean = true,
    val setType: String = "NORMAL", // NORMAL, WARMUP, DROP, FAILURE
    val rpe: Double? = null,
    val supersetGroup: String? = null // e.g., "A", "B"
)

data class WorkoutSessionWithSets(
    @Embedded val session: WorkoutSessionEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "sessionId"
    )
    val sets: List<WorkoutSetEntity>
)

@Entity(tableName = "workout_routines")
data class WorkoutRoutineEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val splitTag: String = "Custom",
    // Encoded as JSON array [{"name":...,"muscleGroup":...,"targetSets":...}] (with legacy pipe fallback)
    val exercisesSpec: String,
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "custom_exercises")
data class CustomExerciseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val muscleGroup: String,
    val equipment: String = "Bodyweight",
    val notes: String = "",
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "cardio_sessions",
    indices = [Index("dateKey")]
)
data class CardioSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val dateKey: String,
    val activityType: String, // Running, Cycling, Rowing, Swimming, HIIT, Walking
    val durationMinutes: Int,
    val distanceKm: Double = 0.0,
    val caloriesBurned: Int = 0,
    val avgHeartRateBpm: Int? = null,
    val notes: String = "",
    val startedAtEpochMs: Long = System.currentTimeMillis(),
    // Null for manual and historical entries. Each lap stores cumulative seconds and km.
    val elapsedSeconds: Int? = null,
    val splitTimeline: String? = null
)

@Entity(tableName = "daily_steps")
data class DailyStepEntity(
    @PrimaryKey val dateKey: String,
    val steps: Int = 0,
    val goalSteps: Int = 10000,
    val updatedAtEpochMs: Long = System.currentTimeMillis()
)

object FoodServingType {
    const val MEASURED_GRAMS = "MEASURED_GRAMS"
    const val CALORIE_ONLY = "CALORIE_ONLY"
}

@Entity(
    tableName = "food_logs",
    indices = [Index("dateKey")]
)
data class FoodLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val dateKey: String,
    val mealSlot: String, // BREAKFAST, LUNCH, DINNER, SNACKS
    val name: String,
    val brand: String = "",
    val barcode: String? = null,
    val servingGrams: Double,
    val calories: Double,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    // Extended nutrients & micronutrient profile
    val fiberG: Double = 0.0,
    val sugarG: Double = 0.0,
    val satFatG: Double = 0.0,
    val sodiumMg: Double = 0.0,
    val vitaminAMcg: Double = 0.0,
    val vitaminCMg: Double = 0.0,
    val vitaminDMcg: Double = 0.0,
    val vitaminB12Mcg: Double = 0.0,
    val calciumMg: Double = 0.0,
    val ironMg: Double = 0.0,
    val potassiumMg: Double = 0.0,
    val magnesiumMg: Double = 0.0,
    val zincMg: Double = 0.0,
    // Food quality score (0-100) if scanned/searched
    val healthScore: Int? = null,
    val imageUrl: String? = null,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val servingType: String = FoodServingType.MEASURED_GRAMS,
    val labelSource: String? = null,
    val missingFields: String? = null
)

val FoodLogEntity.isCalorieOnly: Boolean
    get() = servingType.equals(FoodServingType.CALORIE_ONLY, ignoreCase = true)


@Entity(tableName = "favorite_foods")
data class FavoriteFoodEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val brand: String = "",
    val servingGrams: Double = 100.0,
    val calories: Double,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val fiberG: Double = 0.0,
    val sugarG: Double = 0.0,
    val satFatG: Double = 0.0,
    val sodiumMg: Double = 0.0,
    val vitaminAMcg: Double = 0.0,
    val vitaminCMg: Double = 0.0,
    val vitaminDMcg: Double = 0.0,
    val vitaminB12Mcg: Double = 0.0,
    val calciumMg: Double = 0.0,
    val ironMg: Double = 0.0,
    val potassiumMg: Double = 0.0,
    val magnesiumMg: Double = 0.0,
    val zincMg: Double = 0.0,
    val healthScore: Int? = null,
    val imageUrl: String? = null,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val labelSource: String? = null,
    val missingFields: String? = null,
    val barcode: String? = null
)

/** Private, versioned recipe plans, personal product labels and product preferences. */
@Entity(tableName = "fuel_records")
data class FuelRecordEntity(@PrimaryKey val recordKey: String, val payload: String)

@Entity(
    tableName = "scanned_products_history",
    indices = [Index(value = ["barcode"], unique = true)]
)
data class ScannedProductHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val barcode: String,
    val name: String,
    val brand: String,
    val healthScore: Int? = null,
    val healthRating: String,
    val nutriScoreGrade: String? = null,
    val novaGroup: Int? = null,
    val additivesCount: Int = 0,
    val kcalPer100g: Double? = null,
    val proteinPer100g: Double? = null,
    val carbsPer100g: Double? = null,
    val fatPer100g: Double? = null,
    val imageUrl: String? = null,
    val scannedAtEpochMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "saved_recipes")
data class SavedRecipeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val ingredientsSummary: String = "",
    val servings: Int = 1,
    val servingGrams: Double = 250.0,
    val caloriesPerServing: Double,
    val proteinPerServingG: Double,
    val carbsPerServingG: Double,
    val fatPerServingG: Double,
    val fiberPerServingG: Double = 0.0,
    val sugarPerServingG: Double = 0.0,
    val sodiumPerServingMg: Double = 0.0,
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "grocery_items",
    indices = [Index("checked"), Index("aisle")]
)
data class GroceryItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val quantityLabel: String = "",
    val aisle: String = "Other", // Produce, Protein & Dairy, Grains & Pantry, Other
    val checked: Boolean = false,
    val sourceLabel: String = "Manual",
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "biometric_logs",
    indices = [Index("dateKey"), Index("externalRecordId")]
)
data class BiometricLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val dateKey: String,
    val weightKg: Double? = null,
    val bodyFatPct: Double? = null,
    val waistCm: Double? = null,
    val chestCm: Double? = null,
    val armsCm: Double? = null,
    val thighsCm: Double? = null,
    val shouldersCm: Double? = null,
    val restingHrBpm: Int? = null,
    val sleepHours: Double? = null,
    val notes: String = "",
    val recordedAtEpochMs: Long = System.currentTimeMillis(),
    val sourceType: String = "MANUAL", // MANUAL, ONBOARDING, HEALTH_CONNECT
    val externalRecordId: String? = null
)

@Entity(
    tableName = "progress_photos",
    indices = [Index("dateKey")]
)
data class ProgressPhotoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val dateKey: String,
    val filePath: String,
    val pose: String = "Front", // Front, Side, Back
    val weightKg: Double? = null,
    val note: String = "",
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "food_log_nutrients",
    foreignKeys = [
        ForeignKey(
            entity = FoodLogEntity::class,
            parentColumns = ["id"],
            childColumns = ["foodLogId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class FoodLogNutrientsEntity(
    @PrimaryKey val foodLogId: Long,
    // 14 additional micronutrients beyond the 13 core columns on FoodLogEntity
    val vitaminEMg: Double = 0.0,
    val vitaminKMcg: Double = 0.0,
    val vitaminB1Mg: Double = 0.0,
    val vitaminB2Mg: Double = 0.0,
    val vitaminB3Mg: Double = 0.0,
    val vitaminB5Mg: Double = 0.0,
    val vitaminB6Mg: Double = 0.0,
    val vitaminB9Mcg: Double = 0.0,
    val cholineMg: Double = 0.0,
    val seleniumMcg: Double = 0.0,
    val phosphorusMg: Double = 0.0,
    val copperMg: Double = 0.0,
    val manganeseMg: Double = 0.0,
    val omega3G: Double = 0.0,
    val addedSugarG: Double = 0.0,
    // 9 Essential Amino Acids + 2 Conditionally Essential (mg)
    val histidineMg: Double = 0.0,
    val isoleucineMg: Double = 0.0,
    val leucineMg: Double = 0.0,
    val lysineMg: Double = 0.0,
    val methionineMg: Double = 0.0,
    val cysteineMg: Double = 0.0,
    val phenylalanineMg: Double = 0.0,
    val tyrosineMg: Double = 0.0,
    val threonineMg: Double = 0.0,
    val tryptophanMg: Double = 0.0,
    val valineMg: Double = 0.0,
    val microSource: String = "UNKNOWN",
    val aminoConfidence: String = "UNKNOWN",
    val aminoSourceLabel: String = ""
)

@Entity(tableName = "cached_food_products")
data class CachedFoodProductEntity(
    @PrimaryKey val barcode: String,
    val payloadJson: String,
    val cachedAtEpochMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "daily_habits")
data class HabitEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val category: String = "Recovery", // Supplement, Activity, Recovery, Nutrition
    val targetLabel: String = "Daily",
    val sortOrder: Int = 0,
    val nutrientPayloadJson: String? = null
)

@Entity(
    tableName = "habit_completions",
    foreignKeys = [
        ForeignKey(
            entity = HabitEntity::class,
            parentColumns = ["id"],
            childColumns = ["habitId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["habitId", "dateKey"], unique = true), Index("dateKey")]
)
data class HabitCompletionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val habitId: Long,
    val dateKey: String,
    val completedAtEpochMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "readiness_logs")
data class ReadinessLogEntity(
    @PrimaryKey val dateKey: String,
    val sleepQuality: Int, // 1..5
    val energyLevel: Int,  // 1..5
    val sorenessLevel: Int, // 1..5 (1 = fresh, 5 = very sore)
    val stressLevel: Int,   // 1..5 (1 = calm, 5 = high stress)
    val readinessScore: Int, // 0..100
    val notes: String = "",
    val updatedAtEpochMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "fasting_sessions",
    indices = [Index("endedAtEpochMs"), Index("startedAtEpochMs")]
)
data class FastingSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val protocolLabel: String, // 16:8, 18:6, 14:10, 20:4
    val targetHours: Int,
    val startedAtEpochMs: Long,
    val endedAtEpochMs: Long? = null
)

@Entity(
    tableName = "hydration_logs",
    indices = [Index("dateKey")]
)
data class HydrationLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val dateKey: String,
    val amountMl: Int,
    val timeLabel: String,
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "nutrition_profile")
data class NutritionProfileEntity(
    @PrimaryKey val id: Int = 1,
    val heightCm: Double = 175.0,
    val weightKg: Double = 74.0,
    val ageYears: Int = 29,
    val sex: String = "MALE", // MALE, FEMALE
    val activityLevel: String = "MODERATE", // SEDENTARY, LIGHT, MODERATE, ACTIVE, ATHLETE
    val goalType: String = "MAINTAIN", // CUT, MAINTAIN, BULK
    val calorieTarget: Int = 2400,
    val proteinTargetG: Int = 165,
    val carbsTargetG: Int = 260,
    val fatTargetG: Int = 75,
    val waterTargetMl: Int = 2800
)

@Entity(
    tableName = "family_groups",
    indices = [Index(value = ["inviteCode"], unique = true)]
)
data class FamilyGroupEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val inviteCode: String,
    val createdBy: String,
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "family_members",
    foreignKeys = [
        ForeignKey(
            entity = FamilyGroupEntity::class,
            parentColumns = ["id"],
            childColumns = ["groupId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("groupId")]
)
data class FamilyMemberEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val groupId: Long,
    val displayName: String,
    val role: String = "Member",
    val isActiveProfile: Boolean = false
)

@Entity(
    tableName = "shared_meal_plans",
    foreignKeys = [
        ForeignKey(
            entity = FamilyGroupEntity::class,
            parentColumns = ["id"],
            childColumns = ["groupId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("groupId")]
)
data class SharedMealPlanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val groupId: Long,
    val dayOfWeek: String, // Mon..Sun
    val mealSlot: String, // BREAKFAST, LUNCH, DINNER, SNACKS
    val title: String,
    val description: String = "",
    val calories: Int = 0,
    val proteinG: Int = 0,
    val carbsG: Int = 0,
    val fatG: Int = 0,
    val updatedByName: String,
    val updatedAtEpochMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "shared_workout_goals",
    foreignKeys = [
        ForeignKey(
            entity = FamilyGroupEntity::class,
            parentColumns = ["id"],
            childColumns = ["groupId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("groupId")]
)
data class SharedWorkoutGoalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val groupId: Long,
    val title: String,
    val category: String, // STRENGTH, CONSISTENCY, CARDIO
    val targetValue: Double,
    val currentValue: Double = 0.0,
    val unit: String = "kg",
    val assignedToName: String = "Everyone",
    val completed: Boolean = false,
    val updatedByName: String,
    val updatedAtEpochMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "injury_pain_logs",
    indices = [Index("dateKey"), Index("active")]
)
data class InjuryPainLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val dateKey: String,
    val bodyRegion: String, // Knee, Lower Back, Shoulder, Wrist/Elbow, Hip, Ankle, Neck
    val side: String = "Both", // Left, Right, Both
    val painScale: Int = 4, // 1..10
    val painType: String = "Dull Ache", // Sharp, Dull Ache, Tightness, Soreness
    val active: Boolean = true,
    val notes: String = "",
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "cycle_logs",
    indices = [Index("dateKey")]
)
data class CycleLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val dateKey: String,
    val isPeriodStart: Boolean = false,
    val phaseOverride: String = "", // "", MENSTRUAL, FOLLICULAR, OVULATORY, LUTEAL
    val symptomsCsv: String = "", // Cramps,Fatigue,Bloating,Headache,High Energy
    val energyMood: Int = 0, // Zero is unrecorded. Old 3s are ambiguous without provenance.
    val notes: String = "",
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    @androidx.room.ColumnInfo(defaultValue = "0")
    val energyMoodRecorded: Boolean = energyMood in 1..5 && energyMood != 3
)

@Entity(
    tableName = "mobility_rom_logs",
    indices = [Index("dateKey"), Index("jointMetric")]
)
data class MobilityRomLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val dateKey: String,
    val jointMetric: String, // Ankle Dorsiflexion, Hip Internal Rotation, Overhead Reach, Hamstring Sit-Reach, Thoracic Rotation
    val scoreValue: Double,
    val unit: String = "deg", // deg, cm, score
    val side: String = "Both",
    val notes: String = "",
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

/** Group-owned checklist. Never assume that a legacy personal item belongs to a family. */
@Entity(
    tableName = "family_shopping",
    foreignKeys = [ForeignKey(entity = FamilyGroupEntity::class, parentColumns = ["id"],
        childColumns = ["groupId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("groupId")]
)
data class FamilyShoppingItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val groupId: Long,
    val name: String,
    val quantityLabel: String,
    val aisle: String,
    val checked: Boolean = false
)

// Numeric columns remain compatible with older backups. A missing value is distinct from
// a measured zero, including after scaling, copying, and editing an incomplete meal.
val FoodLogEntity.hasEnergy: Boolean
    get() = "calories" !in missingFields.orEmpty().split(',')

val FoodLogEntity.incompleteNutrition: Boolean
    get() = missingFields.orEmpty().split(',').any { it in setOf("calories", "protein", "carbs", "fat") }

fun List<FoodLogEntity>.completeEnergy(): Double? =
    takeIf { it.isNotEmpty() && it.all(FoodLogEntity::hasEnergy) }?.sumOf { it.calories }

internal object MacroField {
    const val CALORIES = "calories"
    const val PROTEIN = "protein"
    const val CARBS = "carbs"
    const val FAT = "fat"
}

internal fun editedFields(existing: String?, kcal: String, protein: String, carbs: String, fat: String): String {
    val missing = existing.orEmpty().split(',').filter { it.isNotBlank() }.toMutableSet()
    for ((field, raw) in mapOf(MacroField.CALORIES to kcal, MacroField.PROTEIN to protein, MacroField.CARBS to carbs, MacroField.FAT to fat)) {
        if (raw.isBlank()) missing.add(field) else missing.remove(field)
    }
    return missing.sorted().joinToString(",")
}
