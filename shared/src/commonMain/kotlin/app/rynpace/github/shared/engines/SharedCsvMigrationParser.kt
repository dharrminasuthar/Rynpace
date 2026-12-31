package app.rynpace.github.shared.engines

import kotlin.math.roundToInt

data class ImportedWorkoutRow(
    val dateLabel: String,
    val exerciseName: String,
    val weightKg: Double,
    val reps: Int,
    val rpe: Double = 8.0,
)

data class ImportedFoodRow(
    val dateLabel: String,
    val name: String,
    val mealSlot: String,
    val calories: Int,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val fiberG: Double = 0.0,
)

data class SharedCsvImportResult(
    val detectedFormat: String,
    val workouts: List<ImportedWorkoutRow> = emptyList(),
    val foods: List<ImportedFoodRow> = emptyList(),
    val skippedRows: Int = 0,
    val errorMessage: String = "",
)

data class ParsedNutritionLabel(
    val productName: String = "",
    val servingLabel: String = "1 serving",
    val calories: Int? = null,
    val proteinG: Double? = null,
    val carbsG: Double? = null,
    val fatG: Double? = null,
    val fiberG: Double? = null,
    val sugarG: Double? = null,
    val sodiumMg: Double? = null,
) {
    val hasMacros: Boolean
        get() = calories != null || proteinG != null || carbsG != null || fatG != null
}

/**
 * Pure-Kotlin CSV importer (Strong, Hevy, FitNotes, MyFitnessPal, Cronometer, Rynpace)
 * and Nutrition Facts label text parser shared across Android and iOS.
 */
object SharedCsvMigrationParser {
    private const val LB_TO_KG = 0.45359237

    fun parseCsv(rawCsv: String, assumePoundsWhenAmbiguous: Boolean = false): SharedCsvImportResult {
        val lines = rawCsv.lineSequence().map { it.trimEnd('\r') }.filter { it.isNotBlank() }.toList()
        if (lines.size < 2) {
            return SharedCsvImportResult(
                detectedFormat = "Unknown",
                errorMessage = "CSV needs a header row plus at least one data row.",
            )
        }
        val delimiter = detectDelimiter(lines.first())
        val headers = splitCsvLine(lines.first(), delimiter).map { it.trim().lowercase() }

        return when {
            isFitNotesHeaders(headers) -> parseFitNotes(lines, delimiter, headers)
            isCronometerHeaders(headers) -> parseCronometer(lines, delimiter, headers)
            isWorkoutHeaders(headers) -> parseStrongOrHevy(lines, delimiter, headers, assumePoundsWhenAmbiguous)
            isFoodHeaders(headers) -> parseFoodCsv(lines, delimiter, headers)
            else -> SharedCsvImportResult(
                detectedFormat = "Unrecognized",
                errorMessage = "Unsupported CSV headers. Supported: Strong, Hevy, FitNotes, MyFitnessPal, Cronometer.",
            )
        }
    }

    /**
     * Parses pasted or OCR-captured Nutrition Facts text (FDA, EU, or casual label notes).
     */
    fun parseNutritionLabelText(rawText: String): ParsedNutritionLabel {
        val normalized = rawText.replace('\r', '\n')
        val serving = Regex("""(?im)serving\s*size\s*:?\s*([^\n]{2,42})""")
            .find(normalized)?.groupValues?.getOrNull(1)?.trim()
            ?.takeIf { it.isNotBlank() } ?: "1 serving"

        val kcal = extractNumber(
            normalized,
            listOf(
                """(?i)(?:calories|energy)\s*:?\s*(\d{1,4}(?:[.,]\d+)?)\s*(?:kcal)?""",
                """(?i)(\d{1,4})\s*kcal\b""",
            ),
        )?.roundToInt()

        val protein = extractNumber(
            normalized,
            listOf("""(?i)proteins?\s*:?\s*(\d{1,3}(?:[.,]\d+)?)\s*g?"""),
        )
        val carbs = extractNumber(
            normalized,
            listOf("""(?i)(?:total\s+)?carbohydrates?|carbs?\s*:?\s*(\d{1,3}(?:[.,]\d+)?)\s*g?"""),
            fallbackPattern = """(?i)(?:total\s+carbohydrates?|carbohydrates?|carbs?)\s*:?\s*(\d{1,3}(?:[.,]\d+)?)\s*g?""",
        )
        val fat = extractNumber(
            normalized,
            listOf("""(?i)(?:total\s+fat|(?<!saturated\s)(?<!trans\s)fat)\s*:?\s*(\d{1,3}(?:[.,]\d+)?)\s*g?"""),
        )
        val fiber = extractNumber(
            normalized,
            listOf("""(?i)(?:dietary\s+)?(?:fiber|fibre)\s*:?\s*(\d{1,3}(?:[.,]\d+)?)\s*g?"""),
        )
        val sugar = extractNumber(
            normalized,
            listOf("""(?i)(?:total\s+)?sugars?\s*:?\s*(\d{1,3}(?:[.,]\d+)?)\s*g?"""),
        )
        val sodium = extractNumber(
            normalized,
            listOf("""(?i)sodium\s*:?\s*(\d{1,5}(?:[.,]\d+)?)\s*m?g?"""),
        )

        val firstLine = normalized.lineSequence().map { it.trim() }.firstOrNull { line ->
            line.length in 3..48 &&
                !line.lowercase().startsWith("nutrition") &&
                !line.lowercase().startsWith("serving") &&
                !line.lowercase().startsWith("calories") &&
                !line.lowercase().startsWith("amount") &&
                !line.any { it.isDigit() }
        }.orEmpty()

        return ParsedNutritionLabel(
            productName = firstLine,
            servingLabel = serving,
            calories = kcal?.coerceIn(0, 5000),
            proteinG = protein?.coerceIn(0.0, 300.0),
            carbsG = carbs?.coerceIn(0.0, 600.0),
            fatG = fat?.coerceIn(0.0, 300.0),
            fiberG = fiber?.coerceIn(0.0, 150.0),
            sugarG = sugar?.coerceIn(0.0, 300.0),
            sodiumMg = sodium?.coerceIn(0.0, 15000.0),
        )
    }

    private fun extractNumber(
        text: String,
        patterns: List<String>,
        fallbackPattern: String? = null,
    ): Double? {
        val list = if (fallbackPattern != null) listOf(fallbackPattern) else patterns
        for (rawRegex in list) {
            val match = Regex(rawRegex).find(text) ?: continue
            val value = match.groupValues.drop(1).firstOrNull { it.isNotBlank() }
                ?.replace(',', '.')
                ?.toDoubleOrNull()
            if (value != null && value.isFinite()) return value
        }
        return null
    }

    private fun isFitNotesHeaders(headers: List<String>): Boolean {
        val hasExercise = headers.any { it == "exercise" }
        val hasCategory = headers.any { it == "category" }
        val hasFitNotesWeight = headers.any { it.startsWith("weight (kg") || it.startsWith("weight (lb") }
        return hasExercise && (hasCategory || hasFitNotesWeight)
    }

    private fun isCronometerHeaders(headers: List<String>): Boolean {
        val hasDayOrDate = headers.any { it == "day" || it == "date" }
        val hasEnergyKcal = headers.any { it.contains("energy (kcal)") }
        val hasProteinG = headers.any { it.contains("protein (g)") }
        return hasDayOrDate && hasEnergyKcal && hasProteinG
    }

    private fun isWorkoutHeaders(headers: List<String>): Boolean {
        val hasExercise = headers.any { it.contains("exercise") }
        val hasRepsOrWeight = headers.any { it.contains("rep") } || headers.any { it.contains("weight") }
        return hasExercise && hasRepsOrWeight
    }

    private fun isFoodHeaders(headers: List<String>): Boolean {
        return headers.any { it.contains("calor") || it.contains("kcal") || it.contains("energy") } &&
            headers.any { it.contains("protein") || it.contains("food") || it.contains("meal") }
    }

    private fun parseFitNotes(
        lines: List<String>,
        delimiter: Char,
        headers: List<String>,
    ): SharedCsvImportResult {
        val dateIdx = headers.indexOfFirst { it == "date" }
        val exIdx = headers.indexOfFirst { it == "exercise" }
        val kgIdx = headers.indexOfFirst { it.contains("weight") && it.contains("kg") }
        val lbIdx = headers.indexOfFirst { it.contains("weight") && it.contains("lb") }
        val repsIdx = headers.indexOfFirst { it == "reps" }
        val workouts = mutableListOf<ImportedWorkoutRow>()
        var skipped = 0

        for (i in 1 until lines.size) {
            val cols = splitCsvLine(lines[i], delimiter)
            val exercise = cols.getOrNull(exIdx)?.trim().orEmpty()
            val reps = cols.getOrNull(repsIdx)?.trim()?.toDoubleOrNull()?.roundToInt() ?: 0
            val kg = cols.getOrNull(kgIdx)?.trim()?.toDoubleOrNull()
            val lb = cols.getOrNull(lbIdx)?.trim()?.toDoubleOrNull()
            val weightKg = when {
                kg != null && kg >= 0.0 -> kg
                lb != null && lb >= 0.0 -> lb * LB_TO_KG
                else -> 0.0
            }
            if (exercise.isBlank() || reps <= 0) {
                skipped++
                continue
            }
            workouts.add(
                ImportedWorkoutRow(
                    dateLabel = cols.getOrNull(dateIdx)?.trim()?.ifBlank { "Imported" } ?: "Imported",
                    exerciseName = exercise,
                    weightKg = ((weightKg * 10.0).roundToInt() / 10.0).coerceIn(0.0, 600.0),
                    reps = reps.coerceIn(1, 200),
                ),
            )
        }
        return SharedCsvImportResult("FitNotes CSV", workouts = workouts, skippedRows = skipped)
    }

    private fun parseStrongOrHevy(
        lines: List<String>,
        delimiter: Char,
        headers: List<String>,
        assumePounds: Boolean,
    ): SharedCsvImportResult {
        val isHevy = headers.any { it.contains("start_time") || it == "title" }
        val format = if (isHevy) "Hevy CSV" else "Strong CSV"
        val dateIdx = headers.indexOfFirst { it == "date" || it == "start_time" }
        val exIdx = headers.indexOfFirst { it.contains("exercise") }
        val weightIdx = headers.indexOfFirst { it.contains("weight") }
        val repsIdx = headers.indexOfFirst { it.contains("rep") }
        val rpeIdx = headers.indexOfFirst { it == "rpe" }
        val weightHeader = headers.getOrNull(weightIdx).orEmpty()
        val isLbs = weightHeader.contains("lb") || (!weightHeader.contains("kg") && assumePounds)

        val workouts = mutableListOf<ImportedWorkoutRow>()
        var skipped = 0
        for (i in 1 until lines.size) {
            val cols = splitCsvLine(lines[i], delimiter)
            val exercise = cols.getOrNull(exIdx)?.trim().orEmpty()
            val reps = cols.getOrNull(repsIdx)?.trim()?.toDoubleOrNull()?.roundToInt() ?: 0
            val rawWeight = cols.getOrNull(weightIdx)?.trim()?.toDoubleOrNull() ?: 0.0
            if (exercise.isBlank() || reps <= 0) {
                skipped++
                continue
            }
            val weightKg = if (isLbs) rawWeight * LB_TO_KG else rawWeight
            val rpe = cols.getOrNull(rpeIdx)?.trim()?.toDoubleOrNull()?.coerceIn(5.0, 10.0) ?: 8.0
            workouts.add(
                ImportedWorkoutRow(
                    dateLabel = cols.getOrNull(dateIdx)?.trim()?.take(10)?.ifBlank { "Imported" } ?: "Imported",
                    exerciseName = exercise,
                    weightKg = ((weightKg * 10.0).roundToInt() / 10.0).coerceIn(0.0, 600.0),
                    reps = reps.coerceIn(1, 200),
                    rpe = rpe,
                ),
            )
        }
        return SharedCsvImportResult(format, workouts = workouts, skippedRows = skipped)
    }

    private fun parseCronometer(
        lines: List<String>,
        delimiter: Char,
        headers: List<String>,
    ): SharedCsvImportResult {
        val dateIdx = headers.indexOfFirst { it == "day" || it == "date" }
        val foodIdx = headers.indexOfFirst { it.contains("food name") || it == "food" }
        val groupIdx = headers.indexOfFirst { it == "group" || it == "meal" }
        val kcalIdx = headers.indexOfFirst { it.contains("energy (kcal)") }
        val protIdx = headers.indexOfFirst { it.contains("protein (g)") }
        val carbIdx = headers.indexOfFirst { it.contains("carbs (g)") || it.contains("net carbs") }
        val fatIdx = headers.indexOfFirst { it.contains("fat (g)") }
        val fiberIdx = headers.indexOfFirst { it.contains("fiber (g)") }

        val foods = mutableListOf<ImportedFoodRow>()
        var skipped = 0
        for (i in 1 until lines.size) {
            val cols = splitCsvLine(lines[i], delimiter)
            val kcal = cols.getOrNull(kcalIdx)?.trim()?.toDoubleOrNull()?.roundToInt()
            if (kcal == null || kcal <= 0) {
                skipped++
                continue
            }
            val date = cols.getOrNull(dateIdx)?.trim()?.ifBlank { "Imported" } ?: "Imported"
            val name = cols.getOrNull(foodIdx)?.trim()?.ifBlank { "Cronometer Daily Log ($date)" }
                ?: "Cronometer Daily Log ($date)"
            val slot = normalizeMealSlot(cols.getOrNull(groupIdx)?.trim().orEmpty())
            foods.add(
                ImportedFoodRow(
                    dateLabel = date,
                    name = name,
                    mealSlot = slot,
                    calories = kcal.coerceIn(0, 12000),
                    proteinG = cols.getOrNull(protIdx)?.trim()?.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0,
                    carbsG = cols.getOrNull(carbIdx)?.trim()?.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0,
                    fatG = cols.getOrNull(fatIdx)?.trim()?.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0,
                    fiberG = cols.getOrNull(fiberIdx)?.trim()?.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0,
                ),
            )
        }
        return SharedCsvImportResult("Cronometer CSV", foods = foods, skippedRows = skipped)
    }

    private fun parseFoodCsv(
        lines: List<String>,
        delimiter: Char,
        headers: List<String>,
    ): SharedCsvImportResult {
        val dateIdx = headers.indexOfFirst { it == "date" || it == "day" }
        val foodIdx = headers.indexOfFirst { it.contains("food") || it == "name" || it == "item" }
        val mealIdx = headers.indexOfFirst { it.contains("meal") || it == "slot" }
        val kcalIdx = headers.indexOfFirst { it.contains("calor") || it.contains("kcal") || it.contains("energy") }
        val protIdx = headers.indexOfFirst { it.contains("protein") }
        val carbIdx = headers.indexOfFirst { it.contains("carb") }
        val fatIdx = headers.indexOfFirst { it == "fat" || it.startsWith("fat ") || it.contains("total fat") }
        val fiberIdx = headers.indexOfFirst { it.contains("fiber") || it.contains("fibre") }

        val foods = mutableListOf<ImportedFoodRow>()
        var skipped = 0
        for (i in 1 until lines.size) {
            val cols = splitCsvLine(lines[i], delimiter)
            val kcal = cols.getOrNull(kcalIdx)?.trim()?.toDoubleOrNull()?.roundToInt()
            if (kcal == null || kcal <= 0) {
                skipped++
                continue
            }
            val date = cols.getOrNull(dateIdx)?.trim()?.ifBlank { "Imported" } ?: "Imported"
            val name = cols.getOrNull(foodIdx)?.trim()?.ifBlank { "Imported Meal ($date)" } ?: "Imported Meal ($date)"
            val slot = normalizeMealSlot(cols.getOrNull(mealIdx)?.trim().orEmpty())
            foods.add(
                ImportedFoodRow(
                    dateLabel = date,
                    name = name,
                    mealSlot = slot,
                    calories = kcal.coerceIn(0, 12000),
                    proteinG = cols.getOrNull(protIdx)?.trim()?.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0,
                    carbsG = cols.getOrNull(carbIdx)?.trim()?.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0,
                    fatG = cols.getOrNull(fatIdx)?.trim()?.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0,
                    fiberG = cols.getOrNull(fiberIdx)?.trim()?.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0,
                ),
            )
        }
        return SharedCsvImportResult("MyFitnessPal / Nutrition CSV", foods = foods, skippedRows = skipped)
    }

    private fun normalizeMealSlot(raw: String): String {
        val lower = raw.lowercase()
        return when {
            lower.contains("break") -> "Breakfast"
            lower.contains("lunch") -> "Lunch"
            lower.contains("din") || lower.contains("supper") -> "Dinner"
            else -> "Snack"
        }
    }

    private fun detectDelimiter(headerLine: String): Char {
        val commas = headerLine.count { it == ',' }
        val semicolons = headerLine.count { it == ';' }
        val tabs = headerLine.count { it == '\t' }
        return when {
            tabs > commas && tabs >= semicolons -> '\t'
            semicolons > commas -> ';'
            else -> ','
        }
    }

    private fun splitCsvLine(line: String, delimiter: Char): List<String> {
        val out = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        current.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                ch == delimiter && !inQuotes -> {
                    out.add(current.toString())
                    current.clear()
                }
                else -> current.append(ch)
            }
            i++
        }
        out.add(current.toString())
        return out
    }
}
