package app.rynpace.github.data

import app.rynpace.github.data.local.knownSource
import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import app.rynpace.github.data.local.BiometricLogEntity
import app.rynpace.github.data.local.CardioSessionEntity
import app.rynpace.github.data.local.FoodLogEntity
import app.rynpace.github.data.local.isCalorieOnly
import app.rynpace.github.data.local.WorkoutSessionWithSets
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

enum class CsvExportScope(val label: String, val filePrefix: String) {
    WORKOUTS("Workouts & Cardio", "rynpace_workouts"),
    NUTRITION("Food, Macros & Micros", "rynpace_nutrition"),
    BIOMETRICS("Biometrics & Tape", "rynpace_biometrics"),
    COMBINED("Complete Report", "rynpace_full_report")
}

object CsvExportHelper {

    fun buildCsvContent(
        scope: CsvExportScope,
        workouts: List<WorkoutSessionWithSets>,
        foodLogs: List<FoodLogEntity>,
        biometrics: List<BiometricLogEntity> = emptyList(),
        cardioSessions: List<CardioSessionEntity> = emptyList()
    ): String {
        return when (scope) {
            CsvExportScope.WORKOUTS -> buildString {
                append(buildWorkoutsCsv(workouts))
                if (cardioSessions.isNotEmpty()) {
                    appendLine()
                    appendLine("# --- CARDIO & HIIT SESSIONS (METRIC KM) ---")
                    append(buildCardioCsv(cardioSessions))
                }
            }
            CsvExportScope.NUTRITION -> buildNutritionCsv(foodLogs)
            CsvExportScope.BIOMETRICS -> buildBiometricsCsv(biometrics)
            CsvExportScope.COMBINED -> buildString {
                appendLine("# --- WORKOUT LOGS (METRIC KG) ---")
                append(buildWorkoutsCsv(workouts))
                if (cardioSessions.isNotEmpty()) {
                    appendLine()
                    appendLine("# --- CARDIO & HIIT SESSIONS (METRIC KM) ---")
                    append(buildCardioCsv(cardioSessions))
                }
                appendLine()
                appendLine("# --- NUTRITION & MICRONUTRIENTS (METRIC G/MG/MCG) ---")
                append(buildNutritionCsv(foodLogs))
                appendLine()
                appendLine("# --- BIOMETRICS & TAPE MEASUREMENTS (METRIC KG/CM/BPM/HRS) ---")
                append(buildBiometricsCsv(biometrics))
            }
        }
    }

    private fun buildWorkoutsCsv(workouts: List<WorkoutSessionWithSets>): String {
        val sb = StringBuilder()
        val isoFormatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        sb.appendLine("Date,WorkoutTitle,DurationMin,EstCaloriesBurned,NewPRs,Exercise,MuscleGroup,SetNumber,WeightKg,Reps,Estimated1RMKg,Completed,SessionNotes,SessionId,StartedAtIso,SetType,RPE,Origin,DurationMethod")
        workouts.forEach { item ->
            val session = item.session
            val startedIso = if (session.startedAtEpochMs > 0L) {
                isoFormatter.format(Date(session.startedAtEpochMs))
            } else {
                ""
            }
            if (item.sets.isEmpty()) {
                sb.appendLine(
                    listOf(
                        structuredCell(session.dateKey),
                        textCell(session.title),
                        numericCell(session.durationMinutes.toString()),
                        numericCell(session.estimatedCaloriesBurned.toString()),
                        numericCell(session.prCount.toString()),
                        textCell(""),
                        textCell(""),
                        numericCell("0"),
                        numericCell("0.0"),
                        numericCell("0"),
                        numericCell("0.0"),
                        structuredCell("false"),
                        textCell(session.notes),
                        numericCell(session.id.toString()),
                        structuredCell(startedIso),
                        structuredCell("NORMAL"),
                        numericCell(""),
                        textCell(session.origin),
                        textCell(session.durationMethod)
                    ).joinToString(",")
                )
            } else {
                item.sets.sortedBy { it.setOrder }.forEachIndexed { idx, set ->
                    val est1Rm = if (set.setType.equals("WARMUP", ignoreCase = true) || !set.completed) {
                        0.0
                    } else {
                        CoreMetricDomain.estimateOneRepMaxKg(set.weightKg, set.reps)
                    }
                    sb.appendLine(
                        listOf(
                            structuredCell(session.dateKey),
                            textCell(session.title),
                            numericCell(session.durationMinutes.toString()),
                            numericCell(session.estimatedCaloriesBurned.toString()),
                            numericCell(session.prCount.toString()),
                            textCell(set.exerciseName),
                            textCell(set.muscleGroup),
                            numericCell((idx + 1).toString()),
                            numericCell(fmtWeight(set.weightKg)),
                            numericCell(set.reps.toString()),
                            numericCell(String.format(Locale.US, "%.1f", est1Rm)),
                            structuredCell(set.completed.toString()),
                            textCell(session.notes),
                            numericCell(session.id.toString()),
                            structuredCell(startedIso),
                            structuredCell(set.setType),
                            numericCell(set.rpe?.let { fmt1(it) }.orEmpty()),
                            textCell(session.origin),
                            textCell(session.durationMethod)
                        ).joinToString(",")
                    )
                }
            }
        }
        return sb.toString()
    }

    private fun buildCardioCsv(cardioSessions: List<CardioSessionEntity>): String {
        val sb = StringBuilder()
        sb.appendLine("Date,Activity,DurationMin,DistanceKm,CaloriesBurned,AvgHeartRateBpm,Notes")
        cardioSessions.forEach { item ->
            sb.appendLine(
                listOf(
                    structuredCell(item.dateKey),
                    textCell(item.activityType),
                    numericCell(item.durationMinutes.toString()),
                    numericCell(fmt1(item.distanceKm)),
                    numericCell(item.caloriesBurned.toString()),
                    numericCell(item.avgHeartRateBpm?.toString().orEmpty()),
                    textCell(item.notes)
                ).joinToString(",")
            )
        }
        return sb.toString()
    }

    internal fun buildNutritionCsvForTest(foodLogs: List<FoodLogEntity>): String =
        buildNutritionCsv(foodLogs)

    private fun buildNutritionCsv(foodLogs: List<FoodLogEntity>): String {
        val sb = StringBuilder()
        sb.appendLine(
            "Date,MealSlot,FoodName,Brand,Barcode,HealthScore,ServingType,ServingGrams,CaloriesKcal,ProteinG,CarbsG,FatG," +
                "FiberG,SugarG,SatFatG,SodiumMg,VitAMcg,VitCMg,VitDMcg,VitB12Mcg,CalciumMg,IronMg,PotassiumMg,MagnesiumMg,ZincMg,MissingFields"
        )
        foodLogs.forEach { entry ->
            val missing = entry.missingFields.orEmpty().split(',').filter { it.isNotBlank() }.toSet()
            sb.appendLine(
                listOf(
                    structuredCell(entry.dateKey),
                    structuredCell(entry.mealSlot),
                    textCell(entry.name),
                    textCell(entry.brand),
                    structuredCell(entry.barcode.orEmpty()),
                    numericCell(entry.healthScore?.toString().orEmpty()),
                    structuredCell(entry.servingType),
                    numericCell(if (entry.isCalorieOnly) "" else fmt1(entry.servingGrams)),
                    numericCell(
                        if ("calories" in missing) ""
                        else if (entry.calories % 1.0 == 0.0) String.format(Locale.US, "%.0f", entry.calories)
                        else fmt1(entry.calories)
                    ),
                    numericCell(if ("protein" in missing) "" else fmt1(entry.proteinG)),
                    numericCell(if ("carbs" in missing) "" else fmt1(entry.carbsG)),
                    numericCell(if ("fat" in missing) "" else fmt1(entry.fatG)),
                    numericCell(if ("fiber" in missing) "" else fmt1(entry.fiberG)),
                    numericCell(if ("sugar" in missing) "" else fmt1(entry.sugarG)),
                    numericCell(if ("satFat" in missing) "" else fmt1(entry.satFatG)),
                    numericCell(if ("sodium" in missing) "" else fmt1(entry.sodiumMg)),
                    numericCell(if ("vitaminA" in missing) "" else fmt1(entry.vitaminAMcg)),
                    numericCell(if ("vitaminC" in missing) "" else fmt1(entry.vitaminCMg)),
                    numericCell(if ("vitaminD" in missing) "" else fmt1(entry.vitaminDMcg)),
                    numericCell(if ("vitaminB12" in missing) "" else fmt1(entry.vitaminB12Mcg)),
                    numericCell(if ("calcium" in missing) "" else fmt1(entry.calciumMg)),
                    numericCell(if ("iron" in missing) "" else fmt1(entry.ironMg)),
                    numericCell(if ("potassium" in missing) "" else fmt1(entry.potassiumMg)),
                    numericCell(if ("magnesium" in missing) "" else fmt1(entry.magnesiumMg)),
                    numericCell(if ("zinc" in missing) "" else fmt1(entry.zincMg)),
                    textCell(missing.joinToString(";"))
                ).joinToString(",")
            )
        }
        return sb.toString()
    }

    private fun buildBiometricsCsv(biometrics: List<BiometricLogEntity>): String {
        val sb = StringBuilder()
        sb.appendLine("Date,WeightKg,BodyFatPct,WaistCm,ChestCm,ArmsCm,ThighsCm,ShouldersCm,RestingHrBpm,SleepHours,Notes,Source,RecordedAtEpochMs")
        biometrics.forEach { item ->
            sb.appendLine(
                listOf(
                    structuredCell(item.dateKey),
                    numericCell(item.weightKg?.let { fmt1(it) }.orEmpty()),
                    numericCell(item.bodyFatPct?.let { fmt1(it) }.orEmpty()),
                    numericCell(item.waistCm?.let { fmt1(it) }.orEmpty()),
                    numericCell(item.chestCm?.let { fmt1(it) }.orEmpty()),
                    numericCell(item.armsCm?.let { fmt1(it) }.orEmpty()),
                    numericCell(item.thighsCm?.let { fmt1(it) }.orEmpty()),
                    numericCell(item.shouldersCm?.let { fmt1(it) }.orEmpty()),
                    numericCell(item.restingHrBpm?.toString().orEmpty()),
                    numericCell(item.sleepHours?.let { fmt1(it) }.orEmpty()),
                    textCell(item.notes),
                    textCell(item.knownSource()),
                    numericCell(item.recordedAtEpochMs.takeIf { it > 0L }?.toString().orEmpty())
                ).joinToString(",")
            )
        }
        return sb.toString()
    }

    private const val STALE_EXPORT_MAX_AGE_MS = 24L * 60L * 60L * 1000L

    fun cleanStaleExports(context: Context, maxAgeMs: Long = STALE_EXPORT_MAX_AGE_MS) {
        val exportDir = File(context.cacheDir, "exports")
        if (!exportDir.exists() || !exportDir.isDirectory) return
        val cutoff = System.currentTimeMillis() - maxAgeMs.coerceAtLeast(0L)
        exportDir.listFiles()?.forEach { file ->
            if (file.isFile && (maxAgeMs == 0L || file.lastModified() <= cutoff)) {
                runCatching { file.delete() }
            }
        }
    }

    fun writeCsvToShareUri(context: Context, fileName: String, csvContent: String): Uri {
        cleanStaleExports(context)
        val safeFileName = ExportSafetyPolicy.normalizeExportFilename(
            rawBaseName = fileName.removeSuffix(".csv").removeSuffix(".CSV"),
            defaultBaseName = "rynpace_export",
            extension = "csv"
        )
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(exportDir, safeFileName)
        file.writeText(csvContent, Charsets.UTF_8)
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    private fun fmt1(v: Double): String = String.format(Locale.US, "%.1f", v)

    private fun fmtWeight(v: Double): String {
        val scaled10 = v * 10.0
        return if (kotlin.math.abs(scaled10 - kotlin.math.round(scaled10)) < 1e-6) {
            String.format(Locale.US, "%.1f", v)
        } else {
            String.format(Locale.US, "%.2f", v)
        }
    }

    private fun textCell(value: String): String =
        ExportSafetyPolicy.serializeSpreadsheetTextCell(value)

    private fun numericCell(value: String): String =
        ExportSafetyPolicy.serializeSpreadsheetNumericCell(value)

    private fun structuredCell(value: String): String =
        ExportSafetyPolicy.serializeSpreadsheetStructuredCell(value)
}
