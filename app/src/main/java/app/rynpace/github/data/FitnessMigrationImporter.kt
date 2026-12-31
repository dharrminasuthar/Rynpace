package app.rynpace.github.data

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import androidx.room.withTransaction
import app.rynpace.github.data.local.FoodLogEntity
import app.rynpace.github.data.local.FoodServingType
import app.rynpace.github.data.local.WorkoutSessionEntity
import app.rynpace.github.data.local.WorkoutSetEntity
import kotlinx.coroutines.CancellationException
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

enum class CsvDateOrder {
    AUTO_REJECT_AMBIGUOUS,
    MONTH_FIRST,
    DAY_FIRST
}

data class CsvRejectedRow(
    val rowNumber: Int,
    val rawDate: String,
    val reason: String
)

sealed interface ParsedCsvDateResult {
    data class Valid(
        val dateKey: String,
        val startedAtEpochMs: Long? = null,
        val hasTimeOfDay: Boolean = false
    ) : ParsedCsvDateResult

    data class Invalid(
        val reason: String,
        val isAmbiguous: Boolean = false
    ) : ParsedCsvDateResult
}

enum class CsvDuplicateHandling {
    SKIP_DUPLICATES,
    IMPORT_ALL
}

data class CsvDuplicatePreview(
    val sourceFormat: String,
    val totalCandidateItems: Int,
    val newItems: Int,
    val duplicateItems: Int,
    val duplicateExamples: List<String> = emptyList(),
    val uncertainMatchCount: Int = 0,
    val uncertainMatchExamples: List<String> = emptyList()
)

data class CsvMigrationSummary(
    val sourceFormat: String,
    val sessionsOrDaysImported: Int,
    val rowsImported: Int,
    val duplicatesSkipped: Int = 0,
    val duplicateRowsSkipped: Int = 0,
    val duplicatePreviewItems: List<String> = emptyList(),
    val uncertainMatchCount: Int = 0,
    val uncertainMatchExamples: List<String> = emptyList(),
    val rejectedRows: List<CsvRejectedRow> = emptyList(),
    val warnings: List<String> = emptyList(),
    val skippedSections: List<String> = emptyList()
)

enum class CsvWeightUnitAssumption(val label: String) {
    AUTO("Auto from header"),
    KG("Kilograms (kg)"),
    LB("Pounds (lb)")
}

data class CsvColumnMappingOverride(
    val dateColumn: String? = null,
    val exerciseColumn: String? = null,
    val weightColumn: String? = null,
    val repsColumn: String? = null,
    val durationColumn: String? = null,
    val durationOverrideMinutes: Int? = null,
    val caloriesColumn: String? = null,
    val foodNameColumn: String? = null,
    val mealColumn: String? = null
)

data class PreparedWorkoutSessionImport(
    val session: WorkoutSessionEntity,
    val sets: List<WorkoutSetEntity>,
    val isDuplicate: Boolean,
    val durationProvenance: WorkoutDurationProvenance = WorkoutDurationProvenance.RECORDED_DURATION,
    val durationDisclosure: String? = null
)

data class CsvTypedPreview(
    val isWorkouts: Boolean,
    val sourceFormat: String,
    val availableHeaders: List<String>,
    val mappedColumns: Map<String, String?>,
    val assumedWeightUnit: String,
    val detectedDateFormat: String,
    val totalDataRows: Int,
    val acceptedRowCount: Int,
    val duplicateRowCount: Int,
    val rejectedRowCount: Int,
    val newSessionsOrDays: Int,
    val duplicateSessionsOrItems: Int,
    val duplicateExamples: List<String> = emptyList(),
    val uncertainMatchCount: Int = 0,
    val uncertainMatchExamples: List<String> = emptyList(),
    val rejectedRows: List<CsvRejectedRow> = emptyList(),
    val warnings: List<String> = emptyList(),
    val skippedSections: List<String> = emptyList(),
    val durationSummaryNote: String? = null,
    val dateOrderUsed: CsvDateOrder = CsvDateOrder.AUTO_REJECT_AMBIGUOUS,
    val weightUnitUsed: CsvWeightUnitAssumption = CsvWeightUnitAssumption.AUTO,
    val mappingUsed: CsvColumnMappingOverride = CsvColumnMappingOverride(),
    internal val preparedWorkouts: List<PreparedWorkoutSessionImport> = emptyList(),
    internal val preparedNewFoods: List<FoodLogEntity> = emptyList(),
    internal val preparedDuplicateFoods: List<FoodLogEntity> = emptyList()
) {
    val totalCandidateItems: Int get() = newSessionsOrDays + duplicateSessionsOrItems
    val canCommitSkippingDuplicates: Boolean get() = if (isWorkouts) {
        preparedWorkouts.any { !it.isDuplicate }
    } else {
        preparedNewFoods.isNotEmpty()
    }
    val canCommitAll: Boolean get() = if (isWorkouts) {
        preparedWorkouts.isNotEmpty()
    } else {
        preparedNewFoods.isNotEmpty() || preparedDuplicateFoods.isNotEmpty()
    }
}

enum class NativeCsvSectionType(val label: String) {
    WORKOUTS("Workouts"),
    CARDIO("Cardio & HIIT Sessions"),
    NUTRITION("Nutrition"),
    BIOMETRICS("Biometrics & Tape"),
    UNKNOWN("Unknown Section")
}

/**
 * Frictionless CSV migration importer for athletes switching from fragmented apps
 * or round-tripping CoreMetric native exports:
 * - CoreMetric native Workout, Nutrition & Combined CSV exports (lossless serving/micronutrient/session round trips)
 * - Strong / Hevy workout CSV exports
 * - MyFitnessPal / Lose It! / Generic food log CSV exports
 */
object FitnessMigrationImporter {

    private val NATIVE_SECTION_BANNER_REGEX = Regex("""^#\s*---+\s*(.+?)\s*---+$""")
    private val LEGACY_SECTION_BANNER_REGEX = Regex("""^===+\s*(.+?)\s*===+$""")

    private val ISO_DATE_TIME_REGEX = Regex(
        """^(\d{4})-(\d{2})-(\d{2})(?:[T ](\d{1,2}):(\d{2})(?::(\d{2}))?(?:\.\d+)?(?:\s*([AaPp][Mm]))?(Z|[+-]\d{2}:?\d{2})?)?$"""
    )
    private val SLASH_DATE_TIME_REGEX = Regex(
        """^(\d{1,2})/(\d{1,2})/(\d{4})(?:,?\s+(\d{1,2}):(\d{2})(?::(\d{2}))?(?:\s*([AaPp][Mm]))?)?$"""
    )
    private val DAY_MONTH_YEAR_REGEX = Regex(
        """^(\d{1,2})\s+([A-Za-z]{3,9})\s+(\d{4})(?:,?\s+(\d{1,2}):(\d{2})(?::(\d{2}))?(?:\s*([AaPp][Mm]))?)?$"""
    )
    private val MONTH_DAY_YEAR_REGEX = Regex(
        """^([A-Za-z]{3,9})\s+(\d{1,2}),?\s+(\d{4})(?:,?\s+(\d{1,2}):(\d{2})(?::(\d{2}))?(?:\s*([AaPp][Mm]))?)?$"""
    )

    private val MONTH_NAMES = mapOf(
        "jan" to 1, "january" to 1,
        "feb" to 2, "february" to 2,
        "mar" to 3, "march" to 3,
        "apr" to 4, "april" to 4,
        "may" to 5,
        "jun" to 6, "june" to 6,
        "jul" to 7, "july" to 7,
        "aug" to 8, "august" to 8,
        "sep" to 9, "sept" to 9, "september" to 9,
        "oct" to 10, "october" to 10,
        "nov" to 11, "november" to 11,
        "dec" to 12, "december" to 12
    )

    internal data class ParsedCsvSection(
        val bannerTitle: String?,
        val type: NativeCsvSectionType,
        val records: List<CsvParsedRecord>
    ) {
        val displayLabel: String
            get() = if (type != NativeCsvSectionType.UNKNOWN) type.label else (bannerTitle ?: type.label)
    }

    private sealed interface NumericParseResult {
        data class Valid(val value: Double) : NumericParseResult
        data class Invalid(val reason: String) : NumericParseResult
    }

    private fun parseFiniteDouble(
        raw: String?,
        fieldName: String,
        min: Double,
        max: Double,
        allowBlank: Boolean = true,
        defaultIfBlank: Double = 0.0,
        strictlyGreaterThanMin: Boolean = false
    ): NumericParseResult {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) {
            return if (allowBlank) {
                NumericParseResult.Valid(defaultIfBlank)
            } else {
                NumericParseResult.Invalid("Missing $fieldName value")
            }
        }
        val parsed = trimmed.replace(",", ".").toDoubleOrNull()
        if (parsed == null || !parsed.isFinite()) {
            return NumericParseResult.Invalid("Non-finite or invalid $fieldName value \"$trimmed\"")
        }
        val belowMin = if (strictlyGreaterThanMin) parsed <= min else parsed < min
        if (belowMin || parsed > max) {
            return NumericParseResult.Invalid("Out-of-range $fieldName value \"$trimmed\"")
        }
        return NumericParseResult.Valid(parsed)
    }

    private fun classifySectionBanner(bannerTitle: String): NativeCsvSectionType {
        val lower = bannerTitle.lowercase(Locale.US)
        return when {
            lower.contains("workout") -> NativeCsvSectionType.WORKOUTS
            lower.contains("cardio") || lower.contains("hiit") -> NativeCsvSectionType.CARDIO
            lower.contains("nutrition") || lower.contains("food") -> NativeCsvSectionType.NUTRITION
            lower.contains("biometric") || lower.contains("tape") -> NativeCsvSectionType.BIOMETRICS
            else -> NativeCsvSectionType.UNKNOWN
        }
    }

    private fun inferSectionTypeFromHeaderFields(headerFields: List<String>): NativeCsvSectionType {
        val headers = headerFields.map { it.lowercase(Locale.US).trim() }
        return when {
            headers.any { it.contains("exercise") } && headers.any { it.contains("reps") } -> NativeCsvSectionType.WORKOUTS
            headers.any { it == "calorieskcal" || it.contains("calor") || it.contains("kcal") } &&
                headers.none { it == "estcaloriesburned" || it == "caloriesburned" } -> NativeCsvSectionType.NUTRITION
            headers.any { it == "activity" } && headers.any { it == "durationmin" || it == "distancekm" } -> NativeCsvSectionType.CARDIO
            headers.any { it == "waistcm" || it == "bodyfatpct" || it == "restinghrbpm" } -> NativeCsvSectionType.BIOMETRICS
            else -> NativeCsvSectionType.UNKNOWN
        }
    }

    private fun matchSectionBanner(raw: String): MatchResult? =
        NATIVE_SECTION_BANNER_REGEX.matchEntire(raw) ?: LEGACY_SECTION_BANNER_REGEX.matchEntire(raw)

    private fun isLogicalSectionBanner(record: CsvParsedRecord): MatchResult? {
        if (record.singleFieldWasQuoted || record.fields.isEmpty()) return null
        if (record.fields.size == 1) {
            return matchSectionBanner(record.fields[0].trim())
        }
        if (record.fields.any { it.contains('\n') || it.contains('\r') }) return null
        val joined = record.fields.joinToString(",").trim()
        return matchSectionBanner(joined)
    }

    internal suspend fun parseNativeCsvSections(csvText: String): Pair<Boolean, List<ParsedCsvSection>> {
        val caller = currentCoroutineContext()
        val allRecords = CsvRecordReader.readRecords(csvText, checkActive = { caller.ensureActive() })
        val sections = mutableListOf<ParsedCsvSection>()
        var hasSectionBanners = false
        var currentBanner: String? = null
        var currentType: NativeCsvSectionType? = null
        var currentRecords = mutableListOf<CsvParsedRecord>()

        fun flushCurrent() {
            if (currentBanner != null || currentRecords.isNotEmpty()) {
                val resolvedType = currentType
                    ?: currentRecords.firstOrNull()?.let { inferSectionTypeFromHeaderFields(it.fields) }
                    ?: NativeCsvSectionType.UNKNOWN
                sections.add(ParsedCsvSection(currentBanner, resolvedType, currentRecords.toList()))
            }
            currentRecords = mutableListOf()
        }

        allRecords.forEach { record ->
            val bannerMatch = isLogicalSectionBanner(record)
            if (bannerMatch != null) {
                hasSectionBanners = true
                flushCurrent()
                val title = bannerMatch.groupValues[1].trim()
                currentBanner = title
                currentType = classifySectionBanner(title)
            } else {
                currentRecords.add(record)
            }
        }
        flushCurrent()
        return hasSectionBanners to sections
    }

    private fun resolveSessionDuration(
        rowsDurationHints: List<Int?>,
        rowsInvalidReasons: List<String?>,
        rowsEndTimes: List<String?>,
        firstDateKey: String,
        firstStartedAtMs: Long?,
        firstHasTimeOfDay: Boolean,
        setCount: Int,
        dateOrder: CsvDateOrder,
        overrideMinutes: Int?
    ): Triple<Int, WorkoutDurationProvenance, String?> {
        val validOverride = overrideMinutes?.takeIf {
            it in CsvDurationParser.MIN_DURATION_MINUTES..CsvDurationParser.MAX_DURATION_MINUTES
        }
        if (validOverride != null) {
            return Triple(validOverride, WorkoutDurationProvenance.USER_CORRECTED, null)
        }
        val recorded = rowsDurationHints.firstOrNull { it != null }
        if (recorded != null) {
            return Triple(recorded, WorkoutDurationProvenance.RECORDED_DURATION, null)
        }
        if (firstHasTimeOfDay && firstStartedAtMs != null) {
            for (rawEnd in rowsEndTimes) {
                if (rawEnd.isNullOrBlank()) continue
                val derived = CsvDurationParser.deriveDurationFromStartEnd(
                    startDateKey = firstDateKey,
                    startEpochMs = firstStartedAtMs,
                    rawEnd = rawEnd,
                    dateOrder = dateOrder,
                    dateParser = ::parseStrictCsvDate
                )
                if (derived is CsvDurationParseResult.Valid) {
                    return Triple(derived.minutes, WorkoutDurationProvenance.START_END_TIMESTAMPS, null)
                }
            }
        }
        val estimated = (setCount * 3).coerceIn(15, 120)
        val firstInvalid = rowsInvalidReasons.firstOrNull { !it.isNullOrBlank() }
        val disclosure = if (firstInvalid != null) {
            "Duration & calorie burn estimated from set count ($estimated min; invalid CSV duration: $firstInvalid)."
        } else {
            "Duration & calorie burn estimated from set count ($estimated min; no duration column or end timestamp in CSV)."
        }
        return Triple(estimated, WorkoutDurationProvenance.ESTIMATED_FROM_SETS, disclosure)
    }

    private fun buildDurationSummaryNote(provenances: List<WorkoutDurationProvenance>): String? {
        if (provenances.isEmpty()) return null
        val recorded = provenances.count { it == WorkoutDurationProvenance.RECORDED_DURATION }
        val timestamps = provenances.count { it == WorkoutDurationProvenance.START_END_TIMESTAMPS }
        val estimated = provenances.count { it == WorkoutDurationProvenance.ESTIMATED_FROM_SETS }
        val corrected = provenances.count { it == WorkoutDurationProvenance.USER_CORRECTED }
        val parts = buildList {
            if (recorded > 0) add("$recorded preserved from CSV")
            if (timestamps > 0) add("$timestamps from start/end timestamps")
            if (corrected > 0) add("$corrected edited in preview")
            if (estimated > 0) add("$estimated estimated from set count")
        }
        return parts.joinToString(", ").takeIf { it.isNotEmpty() }
    }

    private fun normalizeSetFingerprint(
        exerciseName: String,
        weightKg: Double,
        reps: Int,
        completed: Boolean,
        setType: String,
        rpe: Double?
    ): String {
        val ex = exerciseName.trim().lowercase(Locale.US)
        val wCenti = (weightKg * 100.0).roundToInt()
        val type = setType.trim().uppercase(Locale.US).ifBlank { "NORMAL" }
        val rpeDeci = rpe?.let { (it * 10.0).roundToInt() } ?: -1
        return "$ex|$wCenti|$reps|$completed|$type|$rpeDeci"
    }

    private fun buildWorkoutFingerprint(
        dateKey: String,
        title: String,
        startedAtMinute: Long?,
        setSignatures: List<String>
    ): String {
        val normTitle = title.trim().lowercase(Locale.US)
        val minutePart = startedAtMinute?.toString() ?: "*"
        return "$dateKey|$normTitle|$minutePart|${setSignatures.joinToString(";")}"
    }

    private fun normalizeBarcode(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val compact = trimmed.replace(Regex("[\\s-]+"), "")
        return compact.takeIf { it.isNotEmpty() }
    }

    private fun normalizeBrand(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed.equals("Imported CSV", ignoreCase = true)) return ""
        return trimmed.lowercase(Locale.US)
    }

    private fun buildFoodBaseKey(entry: FoodLogEntity): String {
        val slot = entry.mealSlot.trim().uppercase(Locale.US)
        val name = entry.name.trim().lowercase(Locale.US)
        val serving = (entry.servingGrams * 10.0).roundToInt()
        val cal = entry.calories.roundToInt()
        val pro = (entry.proteinG * 10.0).roundToInt()
        val carbs = (entry.carbsG * 10.0).roundToInt()
        val fat = (entry.fatG * 10.0).roundToInt()
        return "${entry.dateKey}|$slot|$name|$serving|$cal|$pro|$carbs|$fat"
    }

    /**
     * Builds a strict identity fingerprint for food log deduplication (#35):
     * - When a barcode is present, keys on the normalized barcode string (preserving leading zeros)
     *   so distinct products with identical names/macros NEVER collide.
     * - Otherwise falls back to brand + serving + macro identity.
     */
    private fun buildFoodLogFingerprint(entry: FoodLogEntity): String {
        val base = buildFoodBaseKey(entry)
        val barcode = normalizeBarcode(entry.barcode)
        if (barcode != null) {
            return "$base|bc:$barcode"
        }
        val brand = normalizeBrand(entry.brand)
        return "$base|br:$brand"
    }

    suspend fun previewWorkoutsCsvDuplicates(
        repository: CoreMetricRepository,
        csvText: String,
        dateOrder: CsvDateOrder = CsvDateOrder.AUTO_REJECT_AMBIGUOUS,
        splitAmbiguousSameDaySessions: Boolean = true
    ): Result<CsvDuplicatePreview> = importWorkoutsCsvInternal(
        repository = repository,
        csvText = csvText,
        dateOrder = dateOrder,
        splitAmbiguousSameDaySessions = splitAmbiguousSameDaySessions,
        duplicateHandling = CsvDuplicateHandling.SKIP_DUPLICATES,
        dryRun = true
    ).map { summary ->
        val total = summary.sessionsOrDaysImported + summary.duplicatesSkipped
        CsvDuplicatePreview(
            sourceFormat = summary.sourceFormat,
            totalCandidateItems = total,
            newItems = summary.sessionsOrDaysImported,
            duplicateItems = summary.duplicatesSkipped,
            duplicateExamples = summary.duplicatePreviewItems,
            uncertainMatchCount = summary.uncertainMatchCount,
            uncertainMatchExamples = summary.uncertainMatchExamples
        )
    }

    suspend fun previewNutritionCsvDuplicates(
        repository: CoreMetricRepository,
        csvText: String,
        dateOrder: CsvDateOrder = CsvDateOrder.AUTO_REJECT_AMBIGUOUS
    ): Result<CsvDuplicatePreview> = importNutritionCsvInternal(
        repository = repository,
        csvText = csvText,
        dateOrder = dateOrder,
        duplicateHandling = CsvDuplicateHandling.SKIP_DUPLICATES,
        dryRun = true
    ).map { summary ->
        val total = summary.rowsImported + summary.duplicatesSkipped
        CsvDuplicatePreview(
            sourceFormat = summary.sourceFormat,
            totalCandidateItems = total,
            newItems = summary.rowsImported,
            duplicateItems = summary.duplicatesSkipped,
            duplicateExamples = summary.duplicatePreviewItems,
            uncertainMatchCount = summary.uncertainMatchCount,
            uncertainMatchExamples = summary.uncertainMatchExamples
        )
    }

    private fun resolveHeaderIndex(
        rawHeaders: List<String>,
        lowerHeaders: List<String>,
        overrideName: String?,
        autoFinder: (List<String>) -> Int
    ): Int {
        if (!overrideName.isNullOrBlank()) {
            val exact = rawHeaders.indexOfFirst { it.equals(overrideName.trim(), ignoreCase = true) }
            if (exact >= 0) return exact
        }
        return autoFinder(lowerHeaders)
    }

    private fun detectDateFormatLabel(rawDates: List<String>, dateOrder: CsvDateOrder): String {
        val nonBlank = rawDates.map { it.trim() }.filter { it.isNotEmpty() }
        if (nonBlank.isEmpty()) return "None detected"
        var iso = 0
        var slash = 0
        var named = 0
        nonBlank.forEach { raw ->
            when {
                ISO_DATE_TIME_REGEX.matches(raw) -> iso++
                SLASH_DATE_TIME_REGEX.matches(raw) -> slash++
                DAY_MONTH_YEAR_REGEX.matches(raw) || MONTH_DAY_YEAR_REGEX.matches(raw) -> named++
            }
        }
        val formats = buildList {
            if (iso > 0) add("ISO (YYYY-MM-DD)")
            if (slash > 0) {
                add(
                    when (dateOrder) {
                        CsvDateOrder.MONTH_FIRST -> "Slash (MM/DD/YYYY)"
                        CsvDateOrder.DAY_FIRST -> "Slash (DD/MM/YYYY)"
                        CsvDateOrder.AUTO_REJECT_AMBIGUOUS -> "Slash (strict/auto)"
                    }
                )
            }
            if (named > 0) add("Named Month")
        }
        return when {
            formats.isEmpty() -> "Unrecognized"
            formats.size == 1 -> formats.first()
            else -> "Mixed (${formats.joinToString(", ")})"
        }
    }

    /**
     * Audit 12: Strictly read-only typed preview for workout CSVs.
     * Performs ZERO database writes, exposes mapped headers, assumed weight unit,
     * detected date format, row-level errors, and exact accepted/duplicate/rejected reconciliation.
     */
    suspend fun previewWorkoutsCsvTyped(
        repository: CoreMetricRepository,
        csvText: String,
        dateOrder: CsvDateOrder = CsvDateOrder.AUTO_REJECT_AMBIGUOUS,
        weightUnitAssumption: CsvWeightUnitAssumption = CsvWeightUnitAssumption.AUTO,
        mappingOverride: CsvColumnMappingOverride = CsvColumnMappingOverride(),
        splitAmbiguousSameDaySessions: Boolean = true
    ): Result<CsvTypedPreview> = try {
        val (hasSectionBanners, sections) = parseNativeCsvSections(csvText)
        val warnings = mutableListOf<String>()
        val skippedSections = mutableListOf<String>()

        val targetSection = if (hasSectionBanners) {
            val workoutSection = sections.firstOrNull { it.type == NativeCsvSectionType.WORKOUTS }
                ?: throw IllegalArgumentException("No Workouts section found in the combined CSV export.")
            sections.filter { it !== workoutSection }.forEach { other ->
                val label = other.displayLabel
                if (label !in skippedSections) skippedSections.add(label)
            }
            if (skippedSections.isNotEmpty()) {
                warnings += "Skipped non-workout section(s) from combined CSV: ${skippedSections.joinToString(", ")}."
            }
            workoutSection
        } else {
            sections.firstOrNull()
                ?: throw IllegalArgumentException("CSV must include a header row and at least one data row.")
        }

        val sectionRecords = targetSection.records
        require(sectionRecords.size >= 2) {
            "CSV must include a header row and at least one logged set."
        }
        val rawHeaders = sectionRecords.first().fields.map { it.trim() }
        val headers = rawHeaders.map { it.lowercase(Locale.US) }

        val startedAtIsoIdx = headers.indexOfFirst {
            it == "startedatiso" || it == "started_at" || it == "startedat" || it == "start_time" ||
                it == "start time" || it == "datetime" || it == "timestamp"
        }
        val dateIdx = resolveHeaderIndex(rawHeaders, headers, mappingOverride.dateColumn) { h ->
            val explicit = h.indexOfFirst { it == "date" }
                .takeIf { it >= 0 }
                ?: h.indexOfFirst { it.contains("date") && it != "datetime" }
            if (explicit >= 0) explicit else startedAtIsoIdx
        }
        val timeOnlyIdx = headers.withIndex().indexOfFirst { (idx, header) ->
            idx != dateIdx && (
                header == "time" || header == "workout time" || header == "workout_time" ||
                    header == "session_time" || header == "start time" || header == "start_time"
                )
        }
        val endTimeIdx = CsvDurationParser.findEndTimeColumnIndex(headers, dateIdx, startedAtIsoIdx)
        val sessionIdIdx = headers.indexOfFirst {
            it == "sessionid" || it == "session_id" || it == "workout_id" || it == "workoutid"
        }
        val titleIdx = headers.indexOfFirst {
            it == "workouttitle" || it == "workout name" || it == "workout_name" || it == "title" ||
                (it.contains("workout") && !it.contains("time") && !it.contains("id") && !it.contains("note") && !it.contains("date") && !it.contains("duration"))
        }
        val exerciseIdx = resolveHeaderIndex(rawHeaders, headers, mappingOverride.exerciseColumn) { h ->
            h.indexOfFirst { it.contains("exercise") }
        }
        val muscleIdx = headers.indexOfFirst { it == "musclegroup" || it == "muscle_group" }
        val setOrderIdx = headers.indexOfFirst {
            it == "set order" || it == "set_order" || it == "setorder" ||
                it == "setnumber" || it == "set_number" || it == "set_index" ||
                it == "set index" || it == "set num" || it == "set_num" ||
                it == "set #" || it == "set#" || it == "set"
        }
        val setTypeIdx = headers.indexOfFirst {
            it == "settype" || it == "set_type" || it == "set type" || it == "type"
        }
        val weightIdx = resolveHeaderIndex(rawHeaders, headers, mappingOverride.weightColumn) { h ->
            h.indexOfFirst { it.contains("weight") }
        }
        val repsIdx = resolveHeaderIndex(rawHeaders, headers, mappingOverride.repsColumn) { h ->
            h.indexOfFirst { it.contains("reps") }
        }
        val rpeIdx = headers.indexOfFirst { it == "rpe" }
        val completedIdx = headers.indexOfFirst { it == "completed" }
        val durationIdx = resolveHeaderIndex(rawHeaders, headers, mappingOverride.durationColumn) { h ->
            CsvDurationParser.findDurationColumnIndex(h)
        }
        val durationHeaderName = if (durationIdx >= 0) rawHeaders.getOrNull(durationIdx).orEmpty() else ""
        val notesIdx = headers.indexOfFirst { it == "sessionnotes" || it == "workout_notes" || it == "notes" }

        val isLbsColumn = when (weightUnitAssumption) {
            CsvWeightUnitAssumption.LB -> true
            CsvWeightUnitAssumption.KG -> false
            CsvWeightUnitAssumption.AUTO -> weightIdx >= 0 && headers[weightIdx].contains("lb")
        }
        val assumedUnitLabel = when {
            weightIdx < 0 -> "Unmapped (defaults to 0 kg)"
            isLbsColumn -> "Pounds (lb → converted to kg)"
            else -> "Kilograms (kg)"
        }
        if (weightIdx < 0) {
            warnings += "No Weight column was automatically matched. Select the renamed weight column below or weights will import as 0."
        }
        if (exerciseIdx < 0) {
            warnings += "No Exercise column was matched. Select the Exercise column below."
        }
        if (repsIdx < 0) {
            warnings += "No Reps column was matched. Select the Reps column below."
        }
        if (dateIdx < 0) {
            warnings += "No Date column was matched. Select the Date column below."
        }

        val isCoreMetricFormat = headers.contains("workouttitle") && headers.contains("weightkg")
        val isFitNotesFormat = headers.contains("category") && headers.any { it.startsWith("weight (kg") || it.startsWith("weight (lb") }
        val formatLabel = when {
            isCoreMetricFormat -> "Rynpace CSV"
            isFitNotesFormat -> "FitNotes CSV"
            headers.any { it.contains("start_time") || it == "title" } -> "Hevy CSV"
            else -> "Strong / Gym CSV"
        }

        val mappedColumns = linkedMapOf(
            "Date" to rawHeaders.getOrNull(dateIdx),
            "Exercise" to rawHeaders.getOrNull(exerciseIdx),
            "Weight" to rawHeaders.getOrNull(weightIdx),
            "Reps" to rawHeaders.getOrNull(repsIdx),
            "Duration" to rawHeaders.getOrNull(durationIdx),
            "Workout Title" to rawHeaders.getOrNull(titleIdx)
        )

        data class ParsedPreviewSet(
            val rowNumber: Int,
            val blankLineBefore: Boolean,
            val dateKey: String,
            val startedAtEpochMs: Long?,
            val hasTimeOfDay: Boolean,
            val sourceSessionId: String?,
            val workoutName: String,
            val exerciseName: String,
            val muscleGroup: String?,
            val setNumberHint: Int?,
            val weightKg: Double,
            val reps: Int,
            val completed: Boolean,
            val setType: String,
            val rpe: Double?,
            val durationMinHint: Int?,
            val durationInvalidReason: String?,
            val rawEndTime: String?,
            val notesHint: String?,
            val preservedDuration: String?
        )

        val parsedRows = mutableListOf<ParsedPreviewSet>()
        val rejectedRows = mutableListOf<CsvRejectedRow>()
        val observedRawDates = mutableListOf<String>()
        var totalDataRows = 0

        for (record in sectionRecords.drop(1)) {
            currentCoroutineContext().ensureActive()
            if (isLogicalSectionBanner(record) != null) break
            val lineNumber = record.startLineNumber
            val blankLineBefore = record.blankLineBefore
            totalDataRows++
            val cols = record.fields
            val exercise = ExportSafetyPolicy.restoreNeutralizedSpreadsheetText(
                cols.getOrNull(exerciseIdx)?.trim().orEmpty()
            )
            val rawReps = cols.getOrNull(repsIdx)?.trim().orEmpty()
            val rawStartedAt = if (startedAtIsoIdx >= 0 && mappingOverride.dateColumn.isNullOrBlank()) {
                cols.getOrNull(startedAtIsoIdx)?.trim().orEmpty()
            } else ""
            val rawDate = cols.getOrNull(dateIdx)?.trim().orEmpty()
            val rawDateForError = rawStartedAt.ifBlank { rawDate }
            if (rawDateForError.isNotBlank()) observedRawDates += rawDateForError

            if (dateIdx < 0 || exerciseIdx < 0 || repsIdx < 0) {
                rejectedRows += CsvRejectedRow(lineNumber, rawDateForError, "Required column mapping missing (Date, Exercise, or Reps)")
                continue
            }
            if (exercise.isBlank()) {
                rejectedRows += CsvRejectedRow(lineNumber, rawDateForError, "Missing exercise name")
                continue
            }
            val repsParsed = parseFiniteDouble(rawReps, "reps", min = 1.0, max = 1_000.0, allowBlank = false)
            if (repsParsed is NumericParseResult.Invalid) {
                rejectedRows += CsvRejectedRow(lineNumber, rawDateForError, repsParsed.reason)
                continue
            }
            val reps = (repsParsed as NumericParseResult.Valid).value.roundToInt()
            if (reps <= 0) {
                rejectedRows += CsvRejectedRow(lineNumber, rawDateForError, "Reps must be positive")
                continue
            }

            val rawTimeOnly = if (timeOnlyIdx >= 0 && timeOnlyIdx != dateIdx && timeOnlyIdx != startedAtIsoIdx) {
                cols.getOrNull(timeOnlyIdx)?.trim().orEmpty()
            } else ""
            val parsedStartedAtStandalone = rawStartedAt.takeIf { it.isNotBlank() }?.let {
                parseStrictCsvDate(it, dateOrder)
            }
            val dateCandidate = when {
                parsedStartedAtStandalone is ParsedCsvDateResult.Valid && parsedStartedAtStandalone.hasTimeOfDay -> rawStartedAt
                rawDate.isNotBlank() && rawStartedAt.isNotBlank() && rawDate != rawStartedAt && !rawDate.contains(":") &&
                    parsedStartedAtStandalone !is ParsedCsvDateResult.Valid -> "$rawDate $rawStartedAt"
                rawDate.isNotBlank() && rawTimeOnly.isNotBlank() && !rawDate.contains(":") -> "$rawDate $rawTimeOnly"
                parsedStartedAtStandalone is ParsedCsvDateResult.Valid -> rawStartedAt
                rawDate.isNotBlank() -> rawDate
                else -> rawStartedAt
            }
            val parsedDate = parseStrictCsvDate(dateCandidate, dateOrder)
            if (parsedDate is ParsedCsvDateResult.Invalid) {
                rejectedRows += CsvRejectedRow(lineNumber, dateCandidate, parsedDate.reason)
                continue
            }
            val validDate = parsedDate as ParsedCsvDateResult.Valid
            val finalDateKey = if (rawStartedAt.isNotBlank() && rawDate.isNotBlank() && rawDate != rawStartedAt) {
                (parseStrictCsvDate(rawDate, dateOrder) as? ParsedCsvDateResult.Valid)?.dateKey ?: validDate.dateKey
            } else {
                validDate.dateKey
            }

            val weightParsed = if (weightIdx >= 0) {
                parseFiniteDouble(cols.getOrNull(weightIdx), "weight", min = 0.0, max = 5_000.0, allowBlank = true, defaultIfBlank = 0.0)
            } else {
                NumericParseResult.Valid(0.0)
            }
            if (weightParsed is NumericParseResult.Invalid) {
                rejectedRows += CsvRejectedRow(lineNumber, dateCandidate, weightParsed.reason)
                continue
            }
            val rawWeight = (weightParsed as NumericParseResult.Valid).value
            val weightKg = if (isLbsColumn) (rawWeight / 2.20462262) else rawWeight
            if (!weightKg.isFinite() || weightKg < 0.0 || weightKg > 2_000.0) {
                rejectedRows += CsvRejectedRow(lineNumber, dateCandidate, "Out-of-range weight value \"$rawWeight\"")
                continue
            }

            val rawRpe = if (rpeIdx >= 0) cols.getOrNull(rpeIdx)?.trim().orEmpty() else ""
            val rpe: Double? = if (rawRpe.isNotEmpty()) {
                val rpeParsed = parseFiniteDouble(rawRpe, "RPE", min = 1.0, max = 10.0, allowBlank = false)
                if (rpeParsed is NumericParseResult.Invalid) {
                    rejectedRows += CsvRejectedRow(lineNumber, dateCandidate, rpeParsed.reason)
                    continue
                }
                (rpeParsed as NumericParseResult.Valid).value.coerceIn(5.0, 10.0)
            } else null

            val rawDuration = if (durationIdx >= 0) cols.getOrNull(durationIdx)?.trim().orEmpty() else ""
            var durationHint: Int? = null
            var durationInvalidReason: String? = null
            if (rawDuration.isNotEmpty()) {
                when (val durParsed = CsvDurationParser.parseDurationValue(rawDuration, durationHeaderName)) {
                    is CsvDurationParseResult.Valid -> durationHint = durParsed.minutes
                    is CsvDurationParseResult.Invalid -> durationInvalidReason = durParsed.reason
                }
            }
            val rawEndTime = if (endTimeIdx >= 0) cols.getOrNull(endTimeIdx)?.trim()?.takeIf { it.isNotEmpty() } else null

            val completed = if (completedIdx >= 0) {
                val rawCompleted = cols.getOrNull(completedIdx)?.trim()?.lowercase(Locale.US).orEmpty()
                rawCompleted.isBlank() || rawCompleted !in setOf("false", "0", "no", "n", "incomplete", "unchecked")
            } else true

            val sourceSessionId = cols.getOrNull(sessionIdIdx)?.trim()?.takeIf { it.isNotBlank() }
            val workoutName = cols.getOrNull(titleIdx)?.trim()
                ?.let { ExportSafetyPolicy.restoreNeutralizedSpreadsheetText(it) }
                ?.takeIf { it.isNotBlank() } ?: "Imported Workout"
            val rawSetOrder = cols.getOrNull(setOrderIdx)?.trim().orEmpty()
            val rawSetType = if (setTypeIdx >= 0) cols.getOrNull(setTypeIdx)?.trim().orEmpty() else ""
            val normalizedSetType = normalizeImportedSetType(rawSetType, rawSetOrder)
            val setNum = rawSetOrder.toIntOrNull() ?: Regex("""\d+""").find(rawSetOrder)?.value?.toIntOrNull()
            val muscle = cols.getOrNull(muscleIdx)?.trim()
                ?.let { ExportSafetyPolicy.restoreNeutralizedSpreadsheetText(it) }
                ?.takeIf { it.isNotBlank() }
            val notesHint = cols.getOrNull(notesIdx)?.trim()
                ?.let { ExportSafetyPolicy.restoreNeutralizedSpreadsheetText(it) }
                ?.takeIf { it.isNotBlank() }
            val roundedWeightKg = if (isLbsColumn) {
                (weightKg * 10.0).roundToInt() / 10.0
            } else {
                (weightKg * 100.0).roundToInt() / 100.0
            }

            parsedRows += ParsedPreviewSet(
                rowNumber = lineNumber,
                preservedDuration = cols.getOrNull(headers.indexOf("durationmethod"))?.trim()?.takeIf {
                    it in setOf("UNKNOWN", "RECORDED_DURATION", "USER_CORRECTED", "START_END_TIMESTAMPS", "ESTIMATED_FROM_SETS")
                },
                blankLineBefore = blankLineBefore,
                dateKey = finalDateKey,
                startedAtEpochMs = validDate.startedAtEpochMs,
                hasTimeOfDay = validDate.hasTimeOfDay,
                sourceSessionId = sourceSessionId,
                workoutName = workoutName,
                exerciseName = exercise,
                muscleGroup = muscle,
                setNumberHint = setNum,
                weightKg = roundedWeightKg,
                reps = reps,
                completed = completed,
                setType = normalizedSetType,
                rpe = rpe,
                durationMinHint = durationHint,
                durationInvalidReason = durationInvalidReason,
                rawEndTime = rawEndTime,
                notesHint = notesHint
            )
        }

        val groupedSessions = LinkedHashMap<String, MutableList<ParsedPreviewSet>>()
        val groupSplitOrder = mutableMapOf<String, Int>()
        val dayKeyLastActiveBlockKey = mutableMapOf<String, String>()
        val dayKeySplitIndex = mutableMapOf<String, Int>()
        val lastRowKeyForDayFallback = mutableMapOf<String, Int>()
        val blockLastSetNumberByExercise = mutableMapOf<String, MutableMap<String, Int>>()
        val blockLastExercise = mutableMapOf<String, String>()
        val blockSeenExercises = mutableMapOf<String, MutableSet<String>>()

        parsedRows.forEachIndexed { idx, row ->
            val groupKey = when {
                row.sourceSessionId != null -> "id:${row.sourceSessionId}"
                row.hasTimeOfDay && row.startedAtEpochMs != null -> "ts:${row.startedAtEpochMs}|${row.workoutName}"
                else -> {
                    val baseDayKey = "day:${row.dateKey}|${row.workoutName}"
                    val currentBlockKey = dayKeyLastActiveBlockKey[baseDayKey] ?: baseDayKey
                    val existingList = groupedSessions[currentBlockKey]
                    val nonContiguous = lastRowKeyForDayFallback[baseDayKey]?.let { prevIdx -> prevIdx != idx - 1 } == true
                    val blankSeparator = existingList != null && row.blankLineBefore
                    val exKey = row.exerciseName.lowercase(Locale.US)
                    val lastSetForEx = blockLastSetNumberByExercise[currentBlockKey]?.get(exKey)
                    val setOrderReset = existingList != null && row.setNumberHint != null && lastSetForEx != null && row.setNumberHint <= lastSetForEx
                    val lastExInBlock = blockLastExercise[currentBlockKey]
                    val seenInBlock = blockSeenExercises[currentBlockKey]
                    val exerciseRestartWithoutSetOrder = existingList != null && row.setNumberHint == null && lastExInBlock != null && exKey != lastExInBlock && seenInBlock != null && exKey in seenInBlock
                    if (nonContiguous || blankSeparator || setOrderReset || exerciseRestartWithoutSetOrder) {
                        if (splitAmbiguousSameDaySessions) {
                            val nextSplit = (dayKeySplitIndex[baseDayKey] ?: 0) + 1
                            dayKeySplitIndex[baseDayKey] = nextSplit
                            val splitKey = "$baseDayKey#split$nextSplit"
                            dayKeyLastActiveBlockKey[baseDayKey] = splitKey
                            groupSplitOrder[splitKey] = nextSplit
                        }
                    }
                    lastRowKeyForDayFallback[baseDayKey] = idx
                    val resolvedKey = dayKeyLastActiveBlockKey.getOrPut(baseDayKey) { baseDayKey }
                    row.setNumberHint?.let { setHint ->
                        blockLastSetNumberByExercise.getOrPut(resolvedKey) { mutableMapOf() }[exKey] = setHint
                    }
                    blockLastExercise[resolvedKey] = exKey
                    blockSeenExercises.getOrPut(resolvedKey) { mutableSetOf() }.add(exKey)
                    resolvedKey
                }
            }
            groupedSessions.getOrPut(groupKey) { mutableListOf() }.add(row)
        }

        val existingExactCounts = mutableMapOf<String, Int>()
        val existingDateOnlyCounts = mutableMapOf<String, Int>()
        repository.getWorkoutsOnce().forEach { existing ->
            val setSigs = existing.sets.sortedBy { it.setOrder }.map { s ->
                normalizeSetFingerprint(s.exerciseName, s.weightKg, s.reps, s.completed, s.setType, s.rpe)
            }
            val exactKey = buildWorkoutFingerprint(existing.session.dateKey, existing.session.title, existing.session.startedAtEpochMs / 60_000L, setSigs)
            val dateOnlyKey = buildWorkoutFingerprint(existing.session.dateKey, existing.session.title, null, setSigs)
            existingExactCounts[exactKey] = (existingExactCounts[exactKey] ?: 0) + 1
            existingDateOnlyCounts[dateOnlyKey] = (existingDateOnlyCounts[dateOnlyKey] ?: 0) + 1
        }

        val prepared = mutableListOf<PreparedWorkoutSessionImport>()
        var acceptedRows = 0
        var duplicateRows = 0
        var newSessions = 0
        var duplicateSessions = 0
        val duplicateExamples = mutableListOf<String>()

        for ((groupKey, rows) in groupedSessions) {
            currentCoroutineContext().ensureActive()
            val first = rows.first()
            val setSigs = rows.map { r ->
                normalizeSetFingerprint(r.exerciseName, r.weightKg, r.reps, r.completed, r.setType, r.rpe)
            }
            val splitOffsetMs = (groupSplitOrder[groupKey] ?: 0) * 60_000L
            val resolvedStartedAtMs = first.startedAtEpochMs ?: (CoreMetricDomain.dateKeyToMiddayEpochMs(first.dateKey) + splitOffsetMs)
            val dateOnlyKey = buildWorkoutFingerprint(first.dateKey, first.workoutName, null, setSigs)
            val isDuplicate = if (first.hasTimeOfDay && first.startedAtEpochMs != null) {
                val exactKey = buildWorkoutFingerprint(first.dateKey, first.workoutName, resolvedStartedAtMs / 60_000L, setSigs)
                val rem = existingExactCounts[exactKey] ?: 0
                if (rem > 0) {
                    existingExactCounts[exactKey] = rem - 1
                    val remDay = existingDateOnlyCounts[dateOnlyKey] ?: 0
                    if (remDay > 0) existingDateOnlyCounts[dateOnlyKey] = remDay - 1
                    true
                } else false
            } else {
                val remDay = existingDateOnlyCounts[dateOnlyKey] ?: 0
                if (remDay > 0) {
                    existingDateOnlyCounts[dateOnlyKey] = remDay - 1
                    true
                } else false
            }

            val totalVol = rows.filter { it.completed && !it.setType.equals("WARMUP", true) }.sumOf { it.weightKg * it.reps }
            val (durationMin, durationProvenance, durationDisclosure) = resolveSessionDuration(
                rowsDurationHints = rows.map { it.durationMinHint },
                rowsInvalidReasons = rows.map { it.durationInvalidReason },
                rowsEndTimes = rows.map { it.rawEndTime },
                firstDateKey = first.dateKey,
                firstStartedAtMs = first.startedAtEpochMs,
                firstHasTimeOfDay = first.hasTimeOfDay,
                setCount = rows.size,
                dateOrder = dateOrder,
                overrideMinutes = mappingOverride.durationOverrideMinutes
            )
            val estimatedBurn = DailyEnergy.strengthKcal(durationMin, totalVol)
            val baseNote = first.notesHint ?: "Imported via $formatLabel"
            val finalNote = if (durationDisclosure != null && !baseNote.contains("estimated from set count", ignoreCase = true)) {
                "$baseNote\n$durationDisclosure"
            } else {
                baseNote
            }
            val sessionEntity = WorkoutSessionEntity(
                title = first.workoutName,
                dateKey = first.dateKey,
                startedAtEpochMs = resolvedStartedAtMs,
                durationMinutes = durationMin,
                origin = "CSV",
                durationMethod = if (durationProvenance == WorkoutDurationProvenance.RECORDED_DURATION)
                    first.preservedDuration ?: durationProvenance.name else durationProvenance.name,
                totalVolumeKg = totalVol,
                estimatedCaloriesBurned = estimatedBurn,
                prCount = 0,
                notes = finalNote
            )
            val setEntities = rows.mapIndexed { idx, row ->
                WorkoutSetEntity(
                    sessionId = 0L,
                    exerciseName = row.exerciseName,
                    muscleGroup = row.muscleGroup ?: guessMuscleGroup(row.exerciseName),
                    setOrder = idx,
                    weightKg = row.weightKg,
                    reps = row.reps,
                    completed = row.completed,
                    setType = row.setType,
                    rpe = row.rpe
                )
            }
            prepared += PreparedWorkoutSessionImport(
                session = sessionEntity,
                sets = setEntities,
                isDuplicate = isDuplicate,
                durationProvenance = durationProvenance,
                durationDisclosure = durationDisclosure
            )
            if (isDuplicate) {
                duplicateSessions++
                duplicateRows += rows.size
                if (duplicateExamples.size < 10) {
                    duplicateExamples += "${first.dateKey} • ${first.workoutName} (${rows.size} sets)"
                }
            } else {
                newSessions++
                acceptedRows += rows.size
            }
        }

        val durationSummaryNote = buildDurationSummaryNote(prepared.map { it.durationProvenance })
        if (prepared.any { it.durationProvenance == WorkoutDurationProvenance.ESTIMATED_FROM_SETS }) {
            warnings += "One or more imported workouts had missing or invalid duration values and were estimated from set count. You can override duration in preview or edit sessions in history."
        }

        Result.success(
            CsvTypedPreview(
                isWorkouts = true,
                sourceFormat = formatLabel,
                availableHeaders = rawHeaders,
                mappedColumns = mappedColumns,
                assumedWeightUnit = assumedUnitLabel,
                detectedDateFormat = detectDateFormatLabel(observedRawDates, dateOrder),
                totalDataRows = totalDataRows,
                acceptedRowCount = acceptedRows,
                duplicateRowCount = duplicateRows,
                rejectedRowCount = rejectedRows.size,
                newSessionsOrDays = newSessions,
                duplicateSessionsOrItems = duplicateSessions,
                duplicateExamples = duplicateExamples,
                rejectedRows = rejectedRows,
                warnings = warnings,
                skippedSections = skippedSections,
                durationSummaryNote = durationSummaryNote,
                dateOrderUsed = dateOrder,
                weightUnitUsed = weightUnitAssumption,
                mappingUsed = mappingOverride,
                preparedWorkouts = prepared
            )
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Result.failure(e)
    }

    private data class NutritionRows(
        val rawHeaders: List<String>,
        val mappedColumns: Map<String, String?>,
        val formatLabel: String,
        val observedDates: List<String>,
        val entries: List<FoodLogEntity>,
        val rejectedRows: List<CsvRejectedRow>
    )

    // Both direct imports and the Settings review must prepare the same complete food records.
    private suspend fun parseNutritionRows(
        sectionRecords: List<CsvParsedRecord>,
        dateOrder: CsvDateOrder,
        mappingOverride: CsvColumnMappingOverride
    ): NutritionRows {
        val rawHeaders = sectionRecords.first().fields.map { it.trim() }
        val headers = rawHeaders.map { it.lowercase(Locale.US) }

        val dateIdx = resolveHeaderIndex(rawHeaders, headers, mappingOverride.dateColumn) { h ->
            h.indexOfFirst { it == "date" || it == "day" || it.contains("date") }
        }
        val mealIdx = resolveHeaderIndex(rawHeaders, headers, mappingOverride.mealColumn) { h ->
            h.indexOfFirst { it == "mealslot" || it == "group" || it.contains("meal") || it.contains("slot") }
        }
        val nameIdx = resolveHeaderIndex(rawHeaders, headers, mappingOverride.foodNameColumn) { h ->
            h.indexOfFirst { it == "foodname" || it.contains("food") || it.contains("name") || it.contains("item") }
        }
        val calIdx = resolveHeaderIndex(rawHeaders, headers, mappingOverride.caloriesColumn) { h ->
            h.indexOfFirst { it == "calorieskcal" || it.contains("calor") || it.contains("kcal") }
        }
        val brandIdx = headers.indexOfFirst { it == "brand" || it.contains("brand") }
        val barcodeIdx = headers.indexOfFirst { it == "barcode" || it.contains("barcode") }
        val healthScoreIdx = headers.indexOfFirst { it == "healthscore" || it.contains("health_score") || it.contains("healthscore") }
        val servingTypeIdx = headers.indexOfFirst { it == "servingtype" || it == "serving_type" || it == "serving type" }
        val servingIdx = headers.indexOfFirst { it == "servinggrams" || it.contains("serving_gram") || it.contains("serving (g)") || it.contains("servingg") }
        val proIdx = headers.indexOfFirst { it == "proteing" || it.contains("protein") }
        val carbIdx = headers.indexOfFirst { it == "carbsg" || it.contains("carb") }
        val fatIdx = headers.indexOfFirst { it == "fatg" || (it.contains("fat") && !it.contains("sat")) }
        val fiberIdx = headers.indexOfFirst { it == "fiberg" || it.contains("fiber") }
        val sugarIdx = headers.indexOfFirst { it == "sugarg" || it.contains("sugar") }
        val satFatIdx = headers.indexOfFirst { it == "satfatg" || (it.contains("sat") && it.contains("fat")) }
        val sodiumIdx = headers.indexOfFirst { it == "sodiummg" || it.contains("sodium") }
        val vitAIdx = headers.indexOfFirst { it == "vitamcg" || it.contains("vitamin_a") || it.contains("vitamin a") }
        val vitCIdx = headers.indexOfFirst { it == "vitcmg" || it.contains("vitamin_c") || it.contains("vitamin c") }
        val vitDIdx = headers.indexOfFirst { it == "vitdmcg" || it.contains("vitamin_d") || it.contains("vitamin d") }
        val vitB12Idx = headers.indexOfFirst { it == "vitb12mcg" || it.contains("vitamin_b12") || it.contains("b12") }
        val calciumIdx = headers.indexOfFirst { it == "calciummg" || it.contains("calcium") }
        val ironIdx = headers.indexOfFirst { it == "ironmg" || it.contains("iron") }
        val potassiumIdx = headers.indexOfFirst { it == "potassiummg" || it.contains("potassium") }
        val magnesiumIdx = headers.indexOfFirst { it == "magnesiummg" || it.contains("magnesium") }
        val zincIdx = headers.indexOfFirst { it == "zincmg" || it.contains("zinc") }

        val isCoreMetricFormat = servingIdx >= 0 && headers.contains("calorieskcal")
        val isCronometerFormat = headers.any { it.contains("energy (kcal)") }
        val missingIdx = headers.indexOf("missingfields")
        val formatLabel = when {
            isCoreMetricFormat -> "Rynpace CSV"
            isCronometerFormat -> "Cronometer CSV"
            else -> "MyFitnessPal / Food CSV"
        }
        val mappedColumns = linkedMapOf(
            "Date" to rawHeaders.getOrNull(dateIdx),
            "Meal" to rawHeaders.getOrNull(mealIdx),
            "Food" to rawHeaders.getOrNull(nameIdx),
            "Calories" to rawHeaders.getOrNull(calIdx),
            "Protein" to rawHeaders.getOrNull(proIdx)
        )

        val entries = mutableListOf<FoodLogEntity>()
        val rejectedRows = mutableListOf<CsvRejectedRow>()
        val observedDates = mutableListOf<String>()

        for (record in sectionRecords.drop(1)) {
            currentCoroutineContext().ensureActive()
            if (isLogicalSectionBanner(record) != null) break
            val lineNumber = record.startLineNumber
            val cols = record.fields
            val rawDate = cols.getOrNull(dateIdx)?.trim().orEmpty()
            if (rawDate.isNotBlank()) observedDates += rawDate

            if (calIdx < 0 || dateIdx < 0) {
                rejectedRows += CsvRejectedRow(lineNumber, rawDate, "Required column mapping missing (Date or Calories)")
                continue
            }
            val missing = if (isCoreMetricFormat && missingIdx >= 0)
                cols.getOrNull(missingIdx).orEmpty().split(';').filter {
                    it in setOf("calories", "protein", "carbs", "fat", "fiber", "sugar", "satFat", "sodium", "vitaminA", "vitaminC", "vitaminD", "vitaminB12", "calcium", "iron", "potassium", "magnesium", "zinc")
                } else emptyList()
            val note = "calories" in missing && cols.getOrNull(calIdx).isNullOrBlank()
            val caloriesParsed = parseFiniteDouble(cols.getOrNull(calIdx), "calories", min = 0.0, max = 50_000.0,
                allowBlank = note, defaultIfBlank = 0.0)
            if (caloriesParsed is NumericParseResult.Invalid) {
                rejectedRows += CsvRejectedRow(lineNumber, rawDate, caloriesParsed.reason)
                continue
            }
            val calories = (caloriesParsed as NumericParseResult.Valid).value
            if (!isCoreMetricFormat && calories <= 0.0) {
                rejectedRows += CsvRejectedRow(lineNumber, rawDate, "Non-positive calories ($calories)")
                continue
            }
            val parsedDate = parseStrictCsvDate(rawDate, dateOrder)
            if (parsedDate is ParsedCsvDateResult.Invalid) {
                rejectedRows += CsvRejectedRow(lineNumber, rawDate, parsedDate.reason)
                continue
            }
            val dateKey = (parsedDate as ParsedCsvDateResult.Valid).dateKey
            val mealRaw = cols.getOrNull(mealIdx)?.trim().orEmpty()
            val slot = when {
                mealRaw.equals("BREAKFAST", true) || mealRaw.contains("break", true) -> MealSlot.BREAKFAST
                mealRaw.equals("LUNCH", true) || mealRaw.contains("lunch", true) -> MealSlot.LUNCH
                mealRaw.equals("DINNER", true) || mealRaw.contains("dinner", true) -> MealSlot.DINNER
                else -> MealSlot.SNACKS
            }
            val foodName = cols.getOrNull(nameIdx)?.trim()
                ?.let { ExportSafetyPolicy.restoreNeutralizedSpreadsheetText(it) }
                ?.takeIf { it.isNotBlank() } ?: "${slot.label} Entry"
            val brand = if (brandIdx >= 0) {
                ExportSafetyPolicy.restoreNeutralizedSpreadsheetText(cols.getOrNull(brandIdx)?.trim().orEmpty())
            } else {
                "Imported CSV"
            }
            val barcode = cols.getOrNull(barcodeIdx)?.trim()?.takeIf { it.isNotBlank() }

            val rawHealthScore = if (healthScoreIdx >= 0) cols.getOrNull(healthScoreIdx)?.trim().orEmpty() else ""
            val healthScore: Int? = if (rawHealthScore.isNotEmpty()) {
                val hsParsed = parseFiniteDouble(rawHealthScore, "healthScore", min = 0.0, max = 100.0, allowBlank = false)
                if (hsParsed is NumericParseResult.Invalid) {
                    rejectedRows += CsvRejectedRow(lineNumber, rawDate, hsParsed.reason)
                    continue
                }
                (hsParsed as NumericParseResult.Valid).value.roundToInt().coerceIn(0, 100)
            } else null

            val rawServingType = if (servingTypeIdx >= 0) cols.getOrNull(servingTypeIdx)?.trim().orEmpty() else ""
            val isCalorieOnlyRow = rawServingType.equals(FoodServingType.CALORIE_ONLY, ignoreCase = true) ||
                (servingTypeIdx >= 0 && rawServingType.contains("calorie", ignoreCase = true))
            val resolvedServingType = if (isCalorieOnlyRow) FoodServingType.CALORIE_ONLY else FoodServingType.MEASURED_GRAMS

            val servingGrams = if (isCalorieOnlyRow) {
                0.0
            } else {
                val servingParsed = if (servingIdx >= 0) {
                    parseFiniteDouble(
                        raw = cols.getOrNull(servingIdx),
                        fieldName = "servingGrams",
                        min = 0.0,
                        max = 50_000.0,
                        allowBlank = true,
                        defaultIfBlank = 100.0,
                        strictlyGreaterThanMin = true
                    )
                } else {
                    NumericParseResult.Valid(100.0)
                }
                if (servingParsed is NumericParseResult.Invalid) {
                    rejectedRows += CsvRejectedRow(lineNumber, rawDate, servingParsed.reason)
                    continue
                }
                (servingParsed as NumericParseResult.Valid).value
            }

            var rowNumericError: String? = null
            fun parseNutrientCol(idx: Int, name: String, max: Double): Double {
                if (idx < 0 || rowNumericError != null) return 0.0
                return when (val res = parseFiniteDouble(cols.getOrNull(idx), name, min = 0.0, max = max, allowBlank = true, defaultIfBlank = 0.0)) {
                    is NumericParseResult.Valid -> res.value
                    is NumericParseResult.Invalid -> {
                        rowNumericError = res.reason
                        0.0
                    }
                }
            }

            val proteinG = parseNutrientCol(proIdx, "protein", 10_000.0)
            val carbsG = parseNutrientCol(carbIdx, "carbs", 10_000.0)
            val fatG = parseNutrientCol(fatIdx, "fat", 10_000.0)
            val fiberG = parseNutrientCol(fiberIdx, "fiber", 10_000.0)
            val sugarG = parseNutrientCol(sugarIdx, "sugar", 10_000.0)
            val satFatG = parseNutrientCol(satFatIdx, "saturated fat", 10_000.0)
            val sodiumMg = parseNutrientCol(sodiumIdx, "sodium", 1_000_000.0)
            val vitAMcg = parseNutrientCol(vitAIdx, "vitamin A", 1_000_000.0)
            val vitCMg = parseNutrientCol(vitCIdx, "vitamin C", 1_000_000.0)
            val vitDMcg = parseNutrientCol(vitDIdx, "vitamin D", 1_000_000.0)
            val vitB12Mcg = parseNutrientCol(vitB12Idx, "vitamin B12", 1_000_000.0)
            val calciumMg = parseNutrientCol(calciumIdx, "calcium", 1_000_000.0)
            val ironMg = parseNutrientCol(ironIdx, "iron", 1_000_000.0)
            val potassiumMg = parseNutrientCol(potassiumIdx, "potassium", 1_000_000.0)
            val magnesiumMg = parseNutrientCol(magnesiumIdx, "magnesium", 1_000_000.0)
            val zincMg = parseNutrientCol(zincIdx, "zinc", 1_000_000.0)

            val numError = rowNumericError
            if (numError != null) {
                rejectedRows += CsvRejectedRow(lineNumber, rawDate, numError)
                continue
            }

            entries.add(
                FoodLogEntity(
                    dateKey = dateKey,
                    mealSlot = slot.key,
                    name = foodName,
                    brand = brand,
                    barcode = barcode,
                    servingGrams = servingGrams,
                    servingType = resolvedServingType,
                    missingFields = missing.takeIf { it.isNotEmpty() }?.joinToString(","),
                    calories = calories,
                    proteinG = proteinG,
                    carbsG = carbsG,
                    fatG = fatG,
                    fiberG = fiberG,
                    sugarG = sugarG,
                    satFatG = satFatG,
                    sodiumMg = sodiumMg,
                    vitaminAMcg = vitAMcg,
                    vitaminCMg = vitCMg,
                    vitaminDMcg = vitDMcg,
                    vitaminB12Mcg = vitB12Mcg,
                    calciumMg = calciumMg,
                    ironMg = ironMg,
                    potassiumMg = potassiumMg,
                    magnesiumMg = magnesiumMg,
                    zincMg = zincMg,
                    healthScore = healthScore
                )
            )
        }
        return NutritionRows(rawHeaders, mappedColumns, formatLabel, observedDates, entries, rejectedRows)
    }

    /**
     * Audit 12: Strictly read-only typed preview for nutrition CSVs.
     * Performs ZERO database writes and reconciles every source data row into accepted, duplicate, or rejected.
     */
    suspend fun previewNutritionCsvTyped(
        repository: CoreMetricRepository,
        csvText: String,
        dateOrder: CsvDateOrder = CsvDateOrder.AUTO_REJECT_AMBIGUOUS,
        mappingOverride: CsvColumnMappingOverride = CsvColumnMappingOverride()
    ): Result<CsvTypedPreview> = try {
        val (hasSectionBanners, sections) = parseNativeCsvSections(csvText)
        val warnings = mutableListOf<String>()
        val skippedSections = mutableListOf<String>()

        val targetSection = if (hasSectionBanners) {
            val nutritionSection = sections.firstOrNull { it.type == NativeCsvSectionType.NUTRITION }
                ?: throw IllegalArgumentException("No Nutrition section found in the combined CSV export.")
            sections.filter { it !== nutritionSection }.forEach { other ->
                val label = other.displayLabel
                if (label !in skippedSections) skippedSections.add(label)
            }
            if (skippedSections.isNotEmpty()) {
                warnings += "Skipped non-nutrition section(s) from combined CSV: ${skippedSections.joinToString(", ")}."
            }
            nutritionSection
        } else {
            sections.firstOrNull()
                ?: throw IllegalArgumentException("CSV must include a header row and at least one food entry.")
        }

        val sectionRecords = targetSection.records
        require(sectionRecords.size >= 2) {
            "CSV must include a header row and at least one food entry."
        }
        val (rawHeaders, mappedColumns, formatLabel, observedDates, entries, rejectedRows) =
            parseNutritionRows(sectionRecords, dateOrder, mappingOverride)
        if (mappedColumns["Calories"] == null) warnings += "No Calories column was matched. Select the Calories column below."
        if (mappedColumns["Date"] == null) warnings += "No Date column was matched. Select the Date column below."

        val existingExactCounts = mutableMapOf<String, Int>()
        val existingEntriesByBaseKey = mutableMapOf<String, MutableList<FoodLogEntity>>()
        repository.getAllFoodLogsOnce().forEach { existing ->
            val fp = buildFoodLogFingerprint(existing)
            existingExactCounts[fp] = (existingExactCounts[fp] ?: 0) + 1
            existingEntriesByBaseKey.getOrPut(buildFoodBaseKey(existing)) { mutableListOf() }.add(existing)
        }

        val newFoods = mutableListOf<FoodLogEntity>()
        val dupFoods = mutableListOf<FoodLogEntity>()
        val dupExamples = mutableListOf<String>()
        var uncertainCount = 0
        val uncertainExamples = mutableListOf<String>()

        for (entry in entries) {
            currentCoroutineContext().ensureActive()
            val fp = buildFoodLogFingerprint(entry)
            val rem = existingExactCounts[fp] ?: 0
            if (rem > 0) {
                existingExactCounts[fp] = rem - 1
                dupFoods += entry
                if (dupExamples.size < 10) {
                    dupExamples += "${entry.dateKey} • ${entry.name} (${entry.calories.roundToInt()} kcal)"
                }
            } else {
                val baseMatches = existingEntriesByBaseKey[buildFoodBaseKey(entry)].orEmpty()
                val entryBarcode = normalizeBarcode(entry.barcode)
                val entryBrand = normalizeBrand(entry.brand)
                val isUncertain = baseMatches.any { existing ->
                    val eb = normalizeBarcode(existing.barcode)
                    val ebr = normalizeBrand(existing.brand)
                    val distinctBc = entryBarcode != null && eb != null && entryBarcode != eb
                    val distinctBr = entryBrand.isNotEmpty() && ebr.isNotEmpty() && entryBrand != ebr
                    !distinctBc && !distinctBr && (entryBarcode != eb || entryBrand != ebr)
                }
                if (isUncertain) {
                    uncertainCount++
                    if (uncertainExamples.size < 10) {
                        uncertainExamples += "${entry.dateKey} • ${entry.name} (${entry.calories.roundToInt()} kcal)"
                    }
                }
                newFoods += entry
            }
        }

        Result.success(
            CsvTypedPreview(
                isWorkouts = false,
                sourceFormat = formatLabel,
                availableHeaders = rawHeaders,
                mappedColumns = mappedColumns,
                assumedWeightUnit = "Calories (kcal) & Grams (g)",
                detectedDateFormat = detectDateFormatLabel(observedDates, dateOrder),
                totalDataRows = entries.size + rejectedRows.size,
                acceptedRowCount = newFoods.size,
                duplicateRowCount = dupFoods.size,
                rejectedRowCount = rejectedRows.size,
                newSessionsOrDays = newFoods.size,
                duplicateSessionsOrItems = dupFoods.size,
                duplicateExamples = dupExamples,
                uncertainMatchCount = uncertainCount,
                uncertainMatchExamples = uncertainExamples,
                rejectedRows = rejectedRows,
                warnings = warnings,
                skippedSections = skippedSections,
                dateOrderUsed = dateOrder,
                mappingUsed = mappingOverride,
                preparedNewFoods = newFoods,
                preparedDuplicateFoods = dupFoods
            )
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Result.failure(e)
    }

    /**
     * Audit 12: Commits the exact pre-parsed records from [preview] inside a single transaction,
     * guaranteeing previewed totals and units match committed database records identically.
     */
    suspend fun commitTypedPreview(
        repository: CoreMetricRepository,
        preview: CsvTypedPreview,
        duplicateHandling: CsvDuplicateHandling = CsvDuplicateHandling.SKIP_DUPLICATES
    ): Result<CsvMigrationSummary> = try {
        if (preview.isWorkouts) {
            val sessionsToWrite = if (duplicateHandling == CsvDuplicateHandling.IMPORT_ALL) {
                preview.preparedWorkouts
            } else {
                preview.preparedWorkouts.filterNot { it.isDuplicate }
            }
            val skippedSessions = preview.preparedWorkouts.size - sessionsToWrite.size
            val skippedSets = preview.preparedWorkouts.filter { it.isDuplicate && duplicateHandling == CsvDuplicateHandling.SKIP_DUPLICATES }
                .sumOf { it.sets.size }
            var totalSetsSaved = 0
            if (sessionsToWrite.isNotEmpty()) {
                repository.database.withTransaction {
                    val workoutDao = repository.database.workoutDao()
                    for (item in sessionsToWrite) {
                        val sessionId = workoutDao.insertSession(item.session)
                        item.sets.asSequence().chunked(500).forEach { chunk ->
                            currentCoroutineContext().ensureActive()
                            workoutDao.insertSets(chunk.map { it.copy(sessionId = sessionId) })
                            totalSetsSaved += chunk.size
                        }
                    }
                    repository.recomputeChronologicalPrCounts()
                }
            }
            Result.success(
                CsvMigrationSummary(
                    sourceFormat = preview.sourceFormat,
                    sessionsOrDaysImported = sessionsToWrite.size,
                    rowsImported = totalSetsSaved,
                    duplicatesSkipped = skippedSessions,
                    duplicateRowsSkipped = skippedSets,
                    duplicatePreviewItems = preview.duplicateExamples,
                    rejectedRows = preview.rejectedRows,
                    warnings = preview.warnings,
                    skippedSections = preview.skippedSections
                )
            )
        } else {
            val foodsToWrite = if (duplicateHandling == CsvDuplicateHandling.IMPORT_ALL) {
                preview.preparedNewFoods + preview.preparedDuplicateFoods
            } else {
                preview.preparedNewFoods
            }
            val skipped = if (duplicateHandling == CsvDuplicateHandling.IMPORT_ALL) 0 else preview.preparedDuplicateFoods.size
            if (foodsToWrite.isNotEmpty()) {
                repository.database.withTransaction {
                    foodsToWrite.asSequence().chunked(500).forEach { chunk ->
                        currentCoroutineContext().ensureActive()
                        repository.database.nutritionDao().insertFoodLogs(chunk)
                    }
                }
            }
            val days = foodsToWrite.map { it.dateKey }.distinct().size
            Result.success(
                CsvMigrationSummary(
                    sourceFormat = preview.sourceFormat,
                    sessionsOrDaysImported = days,
                    rowsImported = foodsToWrite.size,
                    duplicatesSkipped = skipped,
                    duplicateRowsSkipped = skipped,
                    duplicatePreviewItems = preview.duplicateExamples,
                    uncertainMatchCount = preview.uncertainMatchCount,
                    uncertainMatchExamples = preview.uncertainMatchExamples,
                    rejectedRows = preview.rejectedRows,
                    warnings = preview.warnings,
                    skippedSections = preview.skippedSections
                )
            )
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Result.failure(e)
    }

    suspend fun importWorkoutsCsv(
        repository: CoreMetricRepository,
        csvText: String,
        dateOrder: CsvDateOrder = CsvDateOrder.AUTO_REJECT_AMBIGUOUS,
        splitAmbiguousSameDaySessions: Boolean = true,
        duplicateHandling: CsvDuplicateHandling = CsvDuplicateHandling.SKIP_DUPLICATES
    ): Result<CsvMigrationSummary> = importWorkoutsCsvInternal(
        repository = repository,
        csvText = csvText,
        dateOrder = dateOrder,
        splitAmbiguousSameDaySessions = splitAmbiguousSameDaySessions,
        duplicateHandling = duplicateHandling,
        dryRun = false
    )

    private suspend fun importWorkoutsCsvInternal(
        repository: CoreMetricRepository,
        csvText: String,
        dateOrder: CsvDateOrder,
        splitAmbiguousSameDaySessions: Boolean,
        duplicateHandling: CsvDuplicateHandling,
        dryRun: Boolean
    ): Result<CsvMigrationSummary> = try {
        val (hasSectionBanners, sections) = parseNativeCsvSections(csvText)
        val warnings = mutableListOf<String>()
        val skippedSections = mutableListOf<String>()

        val targetSection = if (hasSectionBanners) {
            val workoutSection = sections.firstOrNull { it.type == NativeCsvSectionType.WORKOUTS }
                ?: throw IllegalArgumentException("No Workouts section found in the combined CSV export.")
            sections.filter { it !== workoutSection }.forEach { other ->
                val label = other.displayLabel
                if (label !in skippedSections) skippedSections.add(label)
            }
            if (skippedSections.isNotEmpty()) {
                warnings += "Skipped non-workout section(s) from combined CSV: ${skippedSections.joinToString(", ")}."
            }
            workoutSection
        } else {
            sections.firstOrNull()
                ?: throw IllegalArgumentException("CSV must include a header row and at least one logged set.")
        }

        val sectionRecords = targetSection.records
        require(sectionRecords.size >= 2) {
            "CSV must include a header row and at least one logged set."
        }
        val rawHeaders = sectionRecords.first().fields.map { it.trim() }
        val headers = rawHeaders.map { it.lowercase(Locale.US) }

        val explicitDateIdx = headers.indexOfFirst { it == "date" }
            .takeIf { it >= 0 }
            ?: headers.indexOfFirst { it.contains("date") && it != "datetime" }
        val startedAtIsoIdx = headers.indexOfFirst {
            it == "startedatiso" || it == "started_at" || it == "startedat" || it == "start_time" ||
                it == "start time" || it == "datetime" || it == "timestamp"
        }
        val dateIdx = if (explicitDateIdx >= 0) explicitDateIdx else startedAtIsoIdx
        val timeOnlyIdx = headers.withIndex().indexOfFirst { (idx, header) ->
            idx != dateIdx && (
                header == "time" || header == "workout time" || header == "workout_time" ||
                    header == "session_time" || header == "start time" || header == "start_time"
                )
        }
        val endTimeIdx = CsvDurationParser.findEndTimeColumnIndex(headers, dateIdx, startedAtIsoIdx)
        val sessionIdIdx = headers.indexOfFirst {
            it == "sessionid" || it == "session_id" || it == "workout_id" || it == "workoutid"
        }
        val titleIdx = headers.indexOfFirst {
            it == "workouttitle" || it == "workout name" || it == "workout_name" || it == "title" ||
                (it.contains("workout") && !it.contains("time") && !it.contains("id") && !it.contains("note") && !it.contains("date") && !it.contains("duration"))
        }
        val exerciseIdx = headers.indexOfFirst { it.contains("exercise") }
        val muscleIdx = headers.indexOfFirst { it == "musclegroup" || it == "muscle_group" }
        val setOrderIdx = headers.indexOfFirst {
            it == "set order" || it == "set_order" || it == "setorder" ||
                it == "setnumber" || it == "set_number" || it == "set_index" ||
                it == "set index" || it == "set num" || it == "set_num" ||
                it == "set #" || it == "set#" || it == "set"
        }
        val setTypeIdx = headers.indexOfFirst {
            it == "settype" || it == "set_type" || it == "set type" || it == "type"
        }
        val weightIdx = headers.indexOfFirst { it.contains("weight") }
        val repsIdx = headers.indexOfFirst { it.contains("reps") }
        val rpeIdx = headers.indexOfFirst { it == "rpe" }
        val completedIdx = headers.indexOfFirst { it == "completed" }
        val durationIdx = CsvDurationParser.findDurationColumnIndex(headers)
        val durationHeaderName = if (durationIdx >= 0) rawHeaders.getOrNull(durationIdx).orEmpty() else ""
        val notesIdx = headers.indexOfFirst { it == "sessionnotes" || it == "workout_notes" || it == "notes" }
        val isLbsColumn = weightIdx >= 0 && headers[weightIdx].contains("lb")

        require(exerciseIdx >= 0 && repsIdx >= 0) {
            "Unrecognized workout CSV. Expected Strong/Hevy/Rynpace columns: Date, Workout Name, Exercise Name, Weight, Reps."
        }
        require(dateIdx >= 0 || startedAtIsoIdx >= 0) {
            "Workout CSV is missing a Date or start_time column."
        }

        val isCoreMetricFormat = headers.contains("workouttitle") && headers.contains("weightkg")
        val isFitNotesFormat = headers.contains("category") && headers.any { it.startsWith("weight (kg") || it.startsWith("weight (lb") }
        val formatLabel = when {
            isCoreMetricFormat -> "Rynpace CSV"
            isFitNotesFormat -> "FitNotes CSV"
            headers.any { it.contains("start_time") || it == "title" } -> "Hevy CSV"
            else -> "Strong / Gym CSV"
        }

        data class ParsedSetRow(
            val rowNumber: Int,
            val blankLineBefore: Boolean,
            val dateKey: String,
            val startedAtEpochMs: Long?,
            val hasTimeOfDay: Boolean,
            val sourceSessionId: String?,
            val workoutName: String,
            val exerciseName: String,
            val muscleGroup: String?,
            val setNumberHint: Int?,
            val weightKg: Double,
            val reps: Int,
            val completed: Boolean,
            val setType: String,
            val rpe: Double?,
            val durationMinHint: Int?,
            val durationInvalidReason: String?,
            val rawEndTime: String?,
            val notesHint: String?,
            val preservedDuration: String?
        )

        val parsedRows = mutableListOf<ParsedSetRow>()
        val rejectedRows = mutableListOf<CsvRejectedRow>()

        for (record in sectionRecords.drop(1)) {
            currentCoroutineContext().ensureActive()
            if (isLogicalSectionBanner(record) != null) break
            val lineNumber = record.startLineNumber
            val blankLineBefore = record.blankLineBefore
            val cols = record.fields
            val exercise = ExportSafetyPolicy.restoreNeutralizedSpreadsheetText(
                cols.getOrNull(exerciseIdx)?.trim().orEmpty()
            )
            val rawReps = cols.getOrNull(repsIdx)?.trim().orEmpty()
            val rawStartedAt = cols.getOrNull(startedAtIsoIdx)?.trim().orEmpty()
            val rawDate = cols.getOrNull(dateIdx)?.trim().orEmpty()
            val rawDateForError = rawStartedAt.ifBlank { rawDate }

            // Skip empty-session placeholder rows exported by CsvExportHelper
            if (exercise.isBlank() && (rawReps.isEmpty() || rawReps == "0")) continue
            if (exercise.isBlank()) {
                rejectedRows += CsvRejectedRow(lineNumber, rawDateForError, "Missing exercise name")
                continue
            }

            val repsParsed = parseFiniteDouble(rawReps, "reps", min = 1.0, max = 1_000.0, allowBlank = false)
            if (repsParsed is NumericParseResult.Invalid) {
                rejectedRows += CsvRejectedRow(lineNumber, rawDateForError, repsParsed.reason)
                continue
            }
            val reps = (repsParsed as NumericParseResult.Valid).value.roundToInt()
            if (reps <= 0) {
                rejectedRows += CsvRejectedRow(lineNumber, rawDateForError, "Reps must be positive")
                continue
            }

            val rawTimeOnly = if (timeOnlyIdx >= 0 && timeOnlyIdx != dateIdx && timeOnlyIdx != startedAtIsoIdx) {
                cols.getOrNull(timeOnlyIdx)?.trim().orEmpty()
            } else {
                ""
            }
            val parsedStartedAtStandalone = rawStartedAt.takeIf { it.isNotBlank() }?.let {
                parseStrictCsvDate(it, dateOrder)
            }
            val dateCandidate = when {
                parsedStartedAtStandalone is ParsedCsvDateResult.Valid && parsedStartedAtStandalone.hasTimeOfDay -> rawStartedAt
                rawDate.isNotBlank() && rawStartedAt.isNotBlank() && rawDate != rawStartedAt && !rawDate.contains(":") &&
                    parsedStartedAtStandalone !is ParsedCsvDateResult.Valid -> "$rawDate $rawStartedAt"
                rawDate.isNotBlank() && rawTimeOnly.isNotBlank() && !rawDate.contains(":") -> "$rawDate $rawTimeOnly"
                parsedStartedAtStandalone is ParsedCsvDateResult.Valid -> rawStartedAt
                rawDate.isNotBlank() -> rawDate
                else -> rawStartedAt
            }
            val parsedDate = parseStrictCsvDate(dateCandidate, dateOrder)
            if (parsedDate is ParsedCsvDateResult.Invalid) {
                rejectedRows += CsvRejectedRow(lineNumber, dateCandidate, parsedDate.reason)
                continue
            }
            val validDate = parsedDate as ParsedCsvDateResult.Valid

            val finalDateKey = if (rawStartedAt.isNotBlank() && rawDate.isNotBlank() && rawDate != rawStartedAt) {
                (parseStrictCsvDate(rawDate, dateOrder) as? ParsedCsvDateResult.Valid)?.dateKey ?: validDate.dateKey
            } else {
                validDate.dateKey
            }

            val weightParsed = if (weightIdx >= 0) {
                parseFiniteDouble(cols.getOrNull(weightIdx), "weight", min = 0.0, max = 5_000.0, allowBlank = true, defaultIfBlank = 0.0)
            } else {
                NumericParseResult.Valid(0.0)
            }
            if (weightParsed is NumericParseResult.Invalid) {
                rejectedRows += CsvRejectedRow(lineNumber, dateCandidate, weightParsed.reason)
                continue
            }
            val rawWeight = (weightParsed as NumericParseResult.Valid).value
            val weightKg = if (isLbsColumn) (rawWeight / 2.20462262) else rawWeight
            if (!weightKg.isFinite() || weightKg < 0.0 || weightKg > 2_000.0) {
                rejectedRows += CsvRejectedRow(lineNumber, dateCandidate, "Out-of-range weight value \"$rawWeight\"")
                continue
            }

            val rawRpe = if (rpeIdx >= 0) cols.getOrNull(rpeIdx)?.trim().orEmpty() else ""
            val rpe: Double? = if (rawRpe.isNotEmpty()) {
                val rpeParsed = parseFiniteDouble(rawRpe, "RPE", min = 1.0, max = 10.0, allowBlank = false)
                if (rpeParsed is NumericParseResult.Invalid) {
                    rejectedRows += CsvRejectedRow(lineNumber, dateCandidate, rpeParsed.reason)
                    continue
                }
                (rpeParsed as NumericParseResult.Valid).value.coerceIn(5.0, 10.0)
            } else null

            val rawDuration = if (durationIdx >= 0) cols.getOrNull(durationIdx)?.trim().orEmpty() else ""
            var durationHint: Int? = null
            var durationInvalidReason: String? = null
            if (rawDuration.isNotEmpty()) {
                when (val durParsed = CsvDurationParser.parseDurationValue(rawDuration, durationHeaderName)) {
                    is CsvDurationParseResult.Valid -> durationHint = durParsed.minutes
                    is CsvDurationParseResult.Invalid -> durationInvalidReason = durParsed.reason
                }
            }
            val rawEndTime = if (endTimeIdx >= 0) cols.getOrNull(endTimeIdx)?.trim()?.takeIf { it.isNotEmpty() } else null

            val completed = if (completedIdx >= 0) {
                val rawCompleted = cols.getOrNull(completedIdx)?.trim()?.lowercase(Locale.US).orEmpty()
                if (rawCompleted.isBlank()) {
                    true
                } else {
                    rawCompleted !in setOf("false", "0", "no", "n", "incomplete", "unchecked")
                }
            } else true

            val sourceSessionId = cols.getOrNull(sessionIdIdx)?.trim()?.takeIf { it.isNotBlank() }
            val workoutName = cols.getOrNull(titleIdx)?.trim()
                ?.let { ExportSafetyPolicy.restoreNeutralizedSpreadsheetText(it) }
                ?.takeIf { it.isNotBlank() } ?: "Imported Workout"
            val rawSetOrder = cols.getOrNull(setOrderIdx)?.trim().orEmpty()
            val rawSetType = if (setTypeIdx >= 0) cols.getOrNull(setTypeIdx)?.trim().orEmpty() else ""
            val normalizedSetType = normalizeImportedSetType(rawSetType, rawSetOrder)
            val setNum = rawSetOrder.toIntOrNull()
                ?: Regex("""\d+""").find(rawSetOrder)?.value?.toIntOrNull()
            val muscle = cols.getOrNull(muscleIdx)?.trim()
                ?.let { ExportSafetyPolicy.restoreNeutralizedSpreadsheetText(it) }
                ?.takeIf { it.isNotBlank() }
            val notesHint = cols.getOrNull(notesIdx)?.trim()
                ?.let { ExportSafetyPolicy.restoreNeutralizedSpreadsheetText(it) }
                ?.takeIf { it.isNotBlank() }
            val roundedWeightKg = if (isLbsColumn) {
                (weightKg * 10.0).roundToInt() / 10.0
            } else {
                (weightKg * 100.0).roundToInt() / 100.0
            }

            parsedRows.add(
                ParsedSetRow(
                    rowNumber = lineNumber,
                    preservedDuration = cols.getOrNull(headers.indexOf("durationmethod"))?.trim()?.takeIf {
                        it in setOf("UNKNOWN", "RECORDED_DURATION", "USER_CORRECTED", "START_END_TIMESTAMPS", "ESTIMATED_FROM_SETS")
                    },
                    blankLineBefore = blankLineBefore,
                    dateKey = finalDateKey,
                    startedAtEpochMs = validDate.startedAtEpochMs,
                    hasTimeOfDay = validDate.hasTimeOfDay,
                    sourceSessionId = sourceSessionId,
                    workoutName = workoutName,
                    exerciseName = exercise,
                    muscleGroup = muscle,
                    setNumberHint = setNum,
                    weightKg = roundedWeightKg,
                    reps = reps,
                    completed = completed,
                    setType = normalizedSetType,
                    rpe = rpe,
                    durationMinHint = durationHint,
                    durationInvalidReason = durationInvalidReason,
                    rawEndTime = rawEndTime,
                    notesHint = notesHint
                )
            )
        }

        if (parsedRows.isEmpty()) {
            if (rejectedRows.isNotEmpty()) {
                val details = rejectedRows.take(3).joinToString("; ") { "row ${it.rowNumber} (${it.rawDate.ifBlank { "blank" }}): ${it.reason}" }
                throw IllegalArgumentException("Workout CSV rejected due to invalid row(s): $details")
            }
            throw IllegalArgumentException("No valid workout sets found in the CSV file.")
        }

        val groupedSessions = LinkedHashMap<String, MutableList<ParsedSetRow>>()
        val groupSplitOrder = mutableMapOf<String, Int>()
        val ambiguousDayKeys = mutableSetOf<String>()
        val dayKeyLastActiveBlockKey = mutableMapOf<String, String>()
        val dayKeySplitIndex = mutableMapOf<String, Int>()
        val lastRowKeyForDayFallback = mutableMapOf<String, Int>() // last row index seen for this day+title
        val blockLastSetNumberByExercise = mutableMapOf<String, MutableMap<String, Int>>()
        val blockLastExercise = mutableMapOf<String, String>()
        val blockSeenExercises = mutableMapOf<String, MutableSet<String>>()

        parsedRows.forEachIndexed { idx, row ->
            val groupKey = when {
                row.sourceSessionId != null -> "id:${row.sourceSessionId}"
                row.hasTimeOfDay && row.startedAtEpochMs != null -> "ts:${row.startedAtEpochMs}|${row.workoutName}"
                else -> {
                    val baseDayKey = "day:${row.dateKey}|${row.workoutName}"
                    val currentBlockKey = dayKeyLastActiveBlockKey[baseDayKey] ?: baseDayKey
                    val existingList = groupedSessions[currentBlockKey]
                    val nonContiguous = lastRowKeyForDayFallback[baseDayKey]?.let { prevIdx -> prevIdx != idx - 1 } == true
                    val blankSeparator = existingList != null && row.blankLineBefore

                    val exKey = row.exerciseName.lowercase(Locale.US)
                    val lastSetForEx = blockLastSetNumberByExercise[currentBlockKey]?.get(exKey)
                    val setOrderReset = existingList != null &&
                        row.setNumberHint != null &&
                        lastSetForEx != null &&
                        row.setNumberHint <= lastSetForEx

                    val lastExInBlock = blockLastExercise[currentBlockKey]
                    val seenInBlock = blockSeenExercises[currentBlockKey]
                    val exerciseRestartWithoutSetOrder = existingList != null &&
                        row.setNumberHint == null &&
                        lastExInBlock != null &&
                        exKey != lastExInBlock &&
                        seenInBlock != null &&
                        exKey in seenInBlock

                    val blockDuration = existingList?.firstNotNullOfOrNull { it.durationMinHint }
                    val blockNotes = existingList?.firstNotNullOfOrNull { it.notesHint }
                    val metadataChanged = existingList != null && (
                        (blockDuration != null && row.durationMinHint != null && row.durationMinHint != blockDuration) ||
                            (blockNotes != null && row.notesHint != null && !row.notesHint.equals(blockNotes, ignoreCase = true))
                        )

                    if (nonContiguous || blankSeparator || setOrderReset || exerciseRestartWithoutSetOrder || metadataChanged) {
                        if (ambiguousDayKeys.add(baseDayKey)) {
                            warnings += if (splitAmbiguousSameDaySessions) {
                                "Same-day workout \"${row.workoutName}\" on ${row.dateKey} had no timestamps or session IDs and was imported as separate sessions."
                            } else {
                                "Same-day workout \"${row.workoutName}\" on ${row.dateKey} had no timestamps or session IDs and may represent multiple sessions."
                            }
                        }
                        if (splitAmbiguousSameDaySessions) {
                            val nextSplit = (dayKeySplitIndex[baseDayKey] ?: 0) + 1
                            dayKeySplitIndex[baseDayKey] = nextSplit
                            val splitKey = "$baseDayKey#split$nextSplit"
                            dayKeyLastActiveBlockKey[baseDayKey] = splitKey
                            groupSplitOrder[splitKey] = nextSplit
                        }
                    }
                    lastRowKeyForDayFallback[baseDayKey] = idx
                    val resolvedKey = dayKeyLastActiveBlockKey.getOrPut(baseDayKey) { baseDayKey }
                    row.setNumberHint?.let { setHint ->
                        blockLastSetNumberByExercise.getOrPut(resolvedKey) { mutableMapOf() }[exKey] = setHint
                    }
                    blockLastExercise[resolvedKey] = exKey
                    blockSeenExercises.getOrPut(resolvedKey) { mutableSetOf() }.add(exKey)
                    resolvedKey
                }
            }
            groupedSessions.getOrPut(groupKey) { mutableListOf() }.add(row)
        }

        // Occurrence-counting deduplication against existing stored sessions (#35)
        val existingExactCounts = mutableMapOf<String, Int>()
        val existingDateOnlyCounts = mutableMapOf<String, Int>()
        if (duplicateHandling == CsvDuplicateHandling.SKIP_DUPLICATES) {
            val existingWorkouts = repository.getWorkoutsOnce()
            existingWorkouts.forEach { existing ->
                val setSigs = existing.sets
                    .sortedBy { it.setOrder }
                    .map { s ->
                        normalizeSetFingerprint(
                            exerciseName = s.exerciseName,
                            weightKg = s.weightKg,
                            reps = s.reps,
                            completed = s.completed,
                            setType = s.setType,
                            rpe = s.rpe
                        )
                    }
                val exactKey = buildWorkoutFingerprint(
                    dateKey = existing.session.dateKey,
                    title = existing.session.title,
                    startedAtMinute = existing.session.startedAtEpochMs / 60_000L,
                    setSignatures = setSigs
                )
                val dateOnlyKey = buildWorkoutFingerprint(
                    dateKey = existing.session.dateKey,
                    title = existing.session.title,
                    startedAtMinute = null,
                    setSignatures = setSigs
                )
                existingExactCounts[exactKey] = (existingExactCounts[exactKey] ?: 0) + 1
                existingDateOnlyCounts[dateOnlyKey] = (existingDateOnlyCounts[dateOnlyKey] ?: 0) + 1
            }
        }

        val sessionsToImport = LinkedHashMap<String, List<ParsedSetRow>>()
        var duplicatesSkipped = 0
        var duplicateSetsSkipped = 0
        val duplicatePreviewItems = mutableListOf<String>()

        for ((groupKey, rows) in groupedSessions) {
            currentCoroutineContext().ensureActive()
            val first = rows.first()
            val setSigs = rows.map { r ->
                normalizeSetFingerprint(
                    exerciseName = r.exerciseName,
                    weightKg = r.weightKg,
                    reps = r.reps,
                    completed = r.completed,
                    setType = r.setType,
                    rpe = r.rpe
                )
            }
            val splitOffsetMs = (groupSplitOrder[groupKey] ?: 0) * 60_000L
            val resolvedStartedAtMs = first.startedAtEpochMs
                ?: (CoreMetricDomain.dateKeyToMiddayEpochMs(first.dateKey) + splitOffsetMs)
            val isDuplicate = if (duplicateHandling == CsvDuplicateHandling.SKIP_DUPLICATES) {
                val dateOnlyKey = buildWorkoutFingerprint(first.dateKey, first.workoutName, null, setSigs)
                if (first.hasTimeOfDay && first.startedAtEpochMs != null) {
                    val exactKey = buildWorkoutFingerprint(
                        dateKey = first.dateKey,
                        title = first.workoutName,
                        startedAtMinute = resolvedStartedAtMs / 60_000L,
                        setSignatures = setSigs
                    )
                    val remainingExact = existingExactCounts[exactKey] ?: 0
                    if (remainingExact > 0) {
                        existingExactCounts[exactKey] = remainingExact - 1
                        val remDateOnly = existingDateOnlyCounts[dateOnlyKey] ?: 0
                        if (remDateOnly > 0) existingDateOnlyCounts[dateOnlyKey] = remDateOnly - 1
                        true
                    } else {
                        false
                    }
                } else {
                    val remainingDateOnly = existingDateOnlyCounts[dateOnlyKey] ?: 0
                    if (remainingDateOnly > 0) {
                        existingDateOnlyCounts[dateOnlyKey] = remainingDateOnly - 1
                        true
                    } else {
                        false
                    }
                }
            } else {
                false
            }

            if (isDuplicate) {
                duplicatesSkipped++
                duplicateSetsSkipped += rows.size
                if (duplicatePreviewItems.size < 10) {
                    duplicatePreviewItems += "${first.dateKey} • ${first.workoutName} (${rows.size} sets)"
                }
            } else {
                sessionsToImport[groupKey] = rows
            }
        }

        if (duplicatesSkipped > 0) {
            warnings += "Skipped $duplicatesSkipped duplicate workout session(s) ($duplicateSetsSkipped sets) already present."
        }

        var totalSetsSaved = 0
        if (dryRun) {
            totalSetsSaved = sessionsToImport.values.sumOf { it.size }
        } else if (sessionsToImport.isNotEmpty()) {
            repository.database.withTransaction {
                val workoutDao = repository.database.workoutDao()
                for ((groupKey, rows) in sessionsToImport) {
                    val first = rows.first()
                    val totalVol = rows
                        .filter { it.completed && !it.setType.equals("WARMUP", ignoreCase = true) }
                        .sumOf { it.weightKg * it.reps }
                    val (durationMin, durationProvenance, durationDisclosure) = resolveSessionDuration(
                        rowsDurationHints = rows.map { it.durationMinHint },
                        rowsInvalidReasons = rows.map { it.durationInvalidReason },
                        rowsEndTimes = rows.map { it.rawEndTime },
                        firstDateKey = first.dateKey,
                        firstStartedAtMs = first.startedAtEpochMs,
                        firstHasTimeOfDay = first.hasTimeOfDay,
                        setCount = rows.size,
                        dateOrder = dateOrder,
                        overrideMinutes = null
                    )
                    val estimatedBurn = DailyEnergy.strengthKcal(durationMin, totalVol)
                    val splitOffsetMs = (groupSplitOrder[groupKey] ?: 0) * 60_000L
                    val resolvedStartedAtMs = first.startedAtEpochMs
                        ?: (CoreMetricDomain.dateKeyToMiddayEpochMs(first.dateKey) + splitOffsetMs)
                    val baseNote = first.notesHint ?: "Imported via $formatLabel"
                    val finalNote = if (durationDisclosure != null && !baseNote.contains("estimated from set count", ignoreCase = true)) {
                        "$baseNote\n$durationDisclosure"
                    } else {
                        baseNote
                    }
                    val sessionId = workoutDao.insertSession(
                        WorkoutSessionEntity(
                            title = first.workoutName,
                            dateKey = first.dateKey,
                            startedAtEpochMs = resolvedStartedAtMs,
                            durationMinutes = durationMin,
                            origin = "CSV",
                            durationMethod = if (durationProvenance == WorkoutDurationProvenance.RECORDED_DURATION)
                                first.preservedDuration ?: durationProvenance.name else durationProvenance.name,
                            totalVolumeKg = totalVol,
                            estimatedCaloriesBurned = estimatedBurn,
                            prCount = 0,
                            notes = finalNote
                        )
                    )
                    val setEntities = rows.mapIndexed { idx, row ->
                        val muscle = row.muscleGroup ?: guessMuscleGroup(row.exerciseName)
                        WorkoutSetEntity(
                            sessionId = sessionId,
                            exerciseName = row.exerciseName,
                            muscleGroup = muscle,
                            setOrder = idx,
                            weightKg = row.weightKg,
                            reps = row.reps,
                            completed = row.completed,
                            setType = row.setType,
                            rpe = row.rpe
                        )
                    }
                    workoutDao.insertSets(setEntities)
                    totalSetsSaved += setEntities.size
                }
                repository.recomputeChronologicalPrCounts()
            }
        }

        Result.success(
            CsvMigrationSummary(
                sourceFormat = formatLabel,
                sessionsOrDaysImported = sessionsToImport.size,
                rowsImported = totalSetsSaved,
                duplicatesSkipped = duplicatesSkipped,
                duplicateRowsSkipped = duplicateSetsSkipped,
                duplicatePreviewItems = duplicatePreviewItems,
                rejectedRows = rejectedRows,
                warnings = warnings,
                skippedSections = skippedSections
            )
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Result.failure(e)
    }

    suspend fun importNutritionCsv(
        repository: CoreMetricRepository,
        csvText: String,
        dateOrder: CsvDateOrder = CsvDateOrder.AUTO_REJECT_AMBIGUOUS,
        duplicateHandling: CsvDuplicateHandling = CsvDuplicateHandling.SKIP_DUPLICATES
    ): Result<CsvMigrationSummary> = importNutritionCsvInternal(
        repository = repository,
        csvText = csvText,
        dateOrder = dateOrder,
        duplicateHandling = duplicateHandling,
        dryRun = false
    )

    private suspend fun importNutritionCsvInternal(
        repository: CoreMetricRepository,
        csvText: String,
        dateOrder: CsvDateOrder,
        duplicateHandling: CsvDuplicateHandling,
        dryRun: Boolean
    ): Result<CsvMigrationSummary> = try {
        val (hasSectionBanners, sections) = parseNativeCsvSections(csvText)
        val warnings = mutableListOf<String>()
        val skippedSections = mutableListOf<String>()

        val targetSection = if (hasSectionBanners) {
            val nutritionSection = sections.firstOrNull { it.type == NativeCsvSectionType.NUTRITION }
                ?: throw IllegalArgumentException("No Nutrition section found in the combined CSV export.")
            sections.filter { it !== nutritionSection }.forEach { other ->
                val label = other.displayLabel
                if (label !in skippedSections) skippedSections.add(label)
            }
            if (skippedSections.isNotEmpty()) {
                warnings += "Skipped non-nutrition section(s) from combined CSV: ${skippedSections.joinToString(", ")}."
            }
            nutritionSection
        } else {
            sections.firstOrNull()
                ?: throw IllegalArgumentException("CSV must include a header row and at least one food entry.")
        }

        val sectionRecords = targetSection.records
        require(sectionRecords.size >= 2) {
            "CSV must include a header row and at least one food entry."
        }

        val parsed = parseNutritionRows(sectionRecords, dateOrder, CsvColumnMappingOverride())
        require(parsed.mappedColumns["Calories"] != null) {
            "Unrecognized nutrition CSV. Expected Rynpace or MyFitnessPal columns: Date, Meal, Food, Calories, Protein, Carbs, Fat."
        }
        require(parsed.mappedColumns["Date"] != null) { "Nutrition CSV is missing a Date column." }
        val entries = parsed.entries
        val rejectedRows = parsed.rejectedRows
        val formatLabel = parsed.formatLabel

        if (entries.isEmpty()) {
            if (rejectedRows.isNotEmpty()) {
                val details = rejectedRows.take(3).joinToString("; ") { "row ${it.rowNumber} (${it.rawDate.ifBlank { "blank" }}): ${it.reason}" }
                throw IllegalArgumentException("Nutrition CSV rejected due to invalid row(s): $details")
            }
            throw IllegalArgumentException("No valid food rows found in the CSV file.")
        }

        // Occurrence-counting multiset deduplication against existing food logs (#35):
        // - Confirmed duplicates match exact identity (normalized barcode when present, or brand + serving + macros).
        // - Distinct known barcodes NEVER collide even with identical name/serving/macros.
        // - Uncertain matches (same base name/macros where barcode/brand is missing on only one side) are NOT silently
        //   skipped; they are flagged for user review.
        val existingExactCounts = mutableMapOf<String, Int>()
        val existingEntriesByBaseKey = mutableMapOf<String, MutableList<FoodLogEntity>>()
        if (duplicateHandling == CsvDuplicateHandling.SKIP_DUPLICATES) {
            repository.getAllFoodLogsOnce().forEach { existing ->
                val fp = buildFoodLogFingerprint(existing)
                existingExactCounts[fp] = (existingExactCounts[fp] ?: 0) + 1
                existingEntriesByBaseKey.getOrPut(buildFoodBaseKey(existing)) { mutableListOf() }.add(existing)
            }
        }

        val entriesToImport = mutableListOf<FoodLogEntity>()
        val importedUniqueDays = mutableSetOf<String>()
        var duplicatesSkipped = 0
        val duplicatePreviewItems = mutableListOf<String>()
        var uncertainMatchCount = 0
        val uncertainMatchExamples = mutableListOf<String>()

        for (entry in entries) {
            currentCoroutineContext().ensureActive()
            val isDuplicate = if (duplicateHandling == CsvDuplicateHandling.SKIP_DUPLICATES) {
                val fp = buildFoodLogFingerprint(entry)
                val remaining = existingExactCounts[fp] ?: 0
                if (remaining > 0) {
                    existingExactCounts[fp] = remaining - 1
                    true
                } else {
                    // Check for uncertain partial match (same date/meal/name/serving/macros where one side lacks barcode/brand)
                    val baseMatches = existingEntriesByBaseKey[buildFoodBaseKey(entry)].orEmpty()
                    val entryBarcode = normalizeBarcode(entry.barcode)
                    val entryBrand = normalizeBrand(entry.brand)
                    val isUncertain = baseMatches.any { existing ->
                        val existingBarcode = normalizeBarcode(existing.barcode)
                        val existingBrand = normalizeBrand(existing.brand)
                        val distinctKnownBarcodes = entryBarcode != null && existingBarcode != null && entryBarcode != existingBarcode
                        val distinctKnownBrands = entryBrand.isNotEmpty() && existingBrand.isNotEmpty() && entryBrand != existingBrand
                        !distinctKnownBarcodes && !distinctKnownBrands && (entryBarcode != existingBarcode || entryBrand != existingBrand)
                    }
                    if (isUncertain) {
                        uncertainMatchCount++
                        if (uncertainMatchExamples.size < 10) {
                            val brandLabel = entry.brand.takeIf { it.isNotBlank() && !it.equals("Imported CSV", true) }?.let { " ($it)" }.orEmpty()
                            uncertainMatchExamples += "${entry.dateKey} • ${entry.name}$brandLabel (${entry.calories.roundToInt()} kcal)"
                        }
                    }
                    false
                }
            } else {
                false
            }
            if (isDuplicate) {
                duplicatesSkipped++
                if (duplicatePreviewItems.size < 10) {
                    val detail = normalizeBarcode(entry.barcode)?.let { " [#$it]" }
                        ?: entry.brand.takeIf { it.isNotBlank() && !it.equals("Imported CSV", true) }?.let { " ($it)" }.orEmpty()
                    duplicatePreviewItems += "${entry.dateKey} • ${entry.name}$detail (${entry.calories.roundToInt()} kcal)"
                }
            } else {
                entriesToImport.add(entry)
                importedUniqueDays.add(entry.dateKey)
            }
        }

        if (duplicatesSkipped > 0) {
            warnings += "Skipped $duplicatesSkipped duplicate food entry(s) already present."
        }
        if (uncertainMatchCount > 0) {
            warnings += "$uncertainMatchCount entry(s) matched by name/macros with differing barcode or brand metadata and were imported for review."
        }

        if (!dryRun && entriesToImport.isNotEmpty()) {
            repository.database.withTransaction {
                repository.database.nutritionDao().insertFoodLogs(entriesToImport)
            }
        }

        Result.success(
            CsvMigrationSummary(
                sourceFormat = formatLabel,
                sessionsOrDaysImported = importedUniqueDays.size,
                rowsImported = entriesToImport.size,
                duplicatesSkipped = duplicatesSkipped,
                duplicateRowsSkipped = duplicatesSkipped,
                duplicatePreviewItems = duplicatePreviewItems,
                uncertainMatchCount = uncertainMatchCount,
                uncertainMatchExamples = uncertainMatchExamples,
                rejectedRows = rejectedRows,
                warnings = warnings,
                skippedSections = skippedSections
            )
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Result.failure(e)
    }

    /**
     * Strict calendar date/timestamp parser (#28, #32):
     * - Validates exact Gregorian calendar days (including leap years)
     * - Rejects blank, impossible, or ambiguous numeric slash dates (unless dateOrder is specified)
     * - Never silently falls back to today's date
     */
    fun parseStrictCsvDate(
        raw: String,
        dateOrder: CsvDateOrder = CsvDateOrder.AUTO_REJECT_AMBIGUOUS
    ): ParsedCsvDateResult {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) {
            return ParsedCsvDateResult.Invalid("Missing date")
        }

        // 1. ISO date / ISO timestamp (yyyy-MM-dd[T| H:mm[:ss][ AM/PM][Z|±HH:MM]])
        ISO_DATE_TIME_REGEX.matchEntire(trimmed)?.let { m ->
            val year = m.groupValues[1].toIntOrNull() ?: return ParsedCsvDateResult.Invalid("Invalid year")
            val month = m.groupValues[2].toIntOrNull() ?: return ParsedCsvDateResult.Invalid("Invalid month")
            val day = m.groupValues[3].toIntOrNull() ?: return ParsedCsvDateResult.Invalid("Invalid day")
            if (!isValidCalendarDate(year, month, day)) {
                return ParsedCsvDateResult.Invalid("Invalid calendar date \"$trimmed\"")
            }
            return buildValidatedDateResult(
                year = year,
                month = month,
                day = day,
                hourStr = m.groupValues[4],
                minStr = m.groupValues[5],
                secStr = m.groupValues[6],
                ampmStr = m.groupValues[7],
                tzStr = m.groupValues[8],
                raw = trimmed
            )
        }

        // 2. Named-month formats: "14 Jan 2025[, 08:00[:00][ AM/PM]]"
        DAY_MONTH_YEAR_REGEX.matchEntire(trimmed)?.let { m ->
            val day = m.groupValues[1].toIntOrNull() ?: return ParsedCsvDateResult.Invalid("Invalid day")
            val month = MONTH_NAMES[m.groupValues[2].lowercase(Locale.US)]
                ?: return ParsedCsvDateResult.Invalid("Unrecognized month \"${m.groupValues[2]}\"")
            val year = m.groupValues[3].toIntOrNull() ?: return ParsedCsvDateResult.Invalid("Invalid year")
            if (!isValidCalendarDate(year, month, day)) {
                return ParsedCsvDateResult.Invalid("Invalid calendar date \"$trimmed\"")
            }
            return buildValidatedDateResult(
                year, month, day,
                m.groupValues[4], m.groupValues[5], m.groupValues[6], m.groupValues[7], "", trimmed
            )
        }

        // 3. Named-month formats: "Jan 14, 2025[, 08:00[:00][ AM/PM]]"
        MONTH_DAY_YEAR_REGEX.matchEntire(trimmed)?.let { m ->
            val month = MONTH_NAMES[m.groupValues[1].lowercase(Locale.US)]
                ?: return ParsedCsvDateResult.Invalid("Unrecognized month \"${m.groupValues[1]}\"")
            val day = m.groupValues[2].toIntOrNull() ?: return ParsedCsvDateResult.Invalid("Invalid day")
            val year = m.groupValues[3].toIntOrNull() ?: return ParsedCsvDateResult.Invalid("Invalid year")
            if (!isValidCalendarDate(year, month, day)) {
                return ParsedCsvDateResult.Invalid("Invalid calendar date \"$trimmed\"")
            }
            return buildValidatedDateResult(
                year, month, day,
                m.groupValues[4], m.groupValues[5], m.groupValues[6], m.groupValues[7], "", trimmed
            )
        }

        // 4. Slash numeric dates: MM/DD/YYYY or DD/MM/YYYY
        SLASH_DATE_TIME_REGEX.matchEntire(trimmed)?.let { m ->
            val first = m.groupValues[1].toIntOrNull() ?: return ParsedCsvDateResult.Invalid("Invalid date component")
            val second = m.groupValues[2].toIntOrNull() ?: return ParsedCsvDateResult.Invalid("Invalid date component")
            val year = m.groupValues[3].toIntOrNull() ?: return ParsedCsvDateResult.Invalid("Invalid year")
            val (month, day) = when (dateOrder) {
                CsvDateOrder.MONTH_FIRST -> first to second
                CsvDateOrder.DAY_FIRST -> second to first
                CsvDateOrder.AUTO_REJECT_AMBIGUOUS -> {
                    when {
                        first in 1..12 && second in 1..12 && first != second -> {
                            return ParsedCsvDateResult.Invalid(
                                reason = "Ambiguous numeric date \"$trimmed\" (could be MM/DD/YYYY or DD/MM/YYYY); choose a date format or use YYYY-MM-DD",
                                isAmbiguous = true
                            )
                        }
                        first > 12 && second in 1..12 -> second to first
                        second > 12 && first in 1..12 -> first to second
                        first == second && first in 1..12 -> first to second
                        else -> return ParsedCsvDateResult.Invalid("Invalid calendar date \"$trimmed\"")
                    }
                }
            }
            if (!isValidCalendarDate(year, month, day)) {
                return ParsedCsvDateResult.Invalid("Invalid calendar date \"$trimmed\"")
            }
            return buildValidatedDateResult(
                year, month, day,
                m.groupValues[4], m.groupValues[5], m.groupValues[6], m.groupValues[7], "", trimmed
            )
        }

        return ParsedCsvDateResult.Invalid("Unrecognized date format \"$trimmed\"")
    }

    private fun buildValidatedDateResult(
        year: Int,
        month: Int,
        day: Int,
        hourStr: String,
        minStr: String,
        secStr: String,
        ampmStr: String,
        tzStr: String,
        raw: String
    ): ParsedCsvDateResult {
        val dateKey = String.format(Locale.US, "%04d-%02d-%02d", year, month, day)
        if (hourStr.isBlank()) {
            return ParsedCsvDateResult.Valid(dateKey = dateKey, startedAtEpochMs = null, hasTimeOfDay = false)
        }
        val rawHour = hourStr.toIntOrNull() ?: return ParsedCsvDateResult.Invalid("Invalid hour in \"$raw\"")
        val minute = minStr.toIntOrNull() ?: return ParsedCsvDateResult.Invalid("Invalid minute in \"$raw\"")
        val second = if (secStr.isBlank()) 0 else (secStr.toIntOrNull() ?: return ParsedCsvDateResult.Invalid("Invalid second in \"$raw\""))
        val hour = if (ampmStr.isNotBlank()) {
            if (rawHour !in 1..12) return ParsedCsvDateResult.Invalid("Invalid 12-hour value in \"$raw\"")
            val isPm = ampmStr.equals("PM", ignoreCase = true)
            when {
                isPm && rawHour < 12 -> rawHour + 12
                !isPm && rawHour == 12 -> 0
                else -> rawHour
            }
        } else {
            rawHour
        }
        if (hour !in 0..23 || minute !in 0..59 || second !in 0..59) {
            return ParsedCsvDateResult.Invalid("Invalid time-of-day in \"$raw\"")
        }
        val tz = when {
            tzStr == "Z" -> TimeZone.getTimeZone("UTC")
            tzStr.isNotBlank() -> TimeZone.getTimeZone("GMT$tzStr")
            else -> TimeZone.getDefault()
        }
        val cal = Calendar.getInstance(tz).apply {
            clear()
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month - 1)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, second)
            set(Calendar.MILLISECOND, 0)
        }
        return ParsedCsvDateResult.Valid(
            dateKey = dateKey,
            startedAtEpochMs = cal.timeInMillis,
            hasTimeOfDay = true
        )
    }

    internal fun isValidCalendarDate(year: Int, month: Int, day: Int): Boolean {
        if (year !in 1970..2100 || month !in 1..12 || day < 1) return false
        val isLeap = (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)
        val maxDay = when (month) {
            1, 3, 5, 7, 8, 10, 12 -> 31
            4, 6, 9, 11 -> 30
            2 -> if (isLeap) 29 else 28
            else -> return false
        }
        return day <= maxDay
    }

    internal fun parseCsvLine(line: String): List<String> =
        CsvRecordReader.parseSingleRecord(line)

    private fun normalizeImportedSetType(rawSetType: String, rawSetOrder: String): String {
        val explicit = rawSetType.trim().lowercase(Locale.US)
        if (explicit.isNotEmpty()) {
            return when (explicit) {
                "warmup", "warm-up", "warm up", "w" -> "WARMUP"
                "drop", "dropset", "drop_set", "drop set", "drop-set", "d" -> "DROP"
                "failure", "fail", "to failure", "to_failure", "to-failure", "f" -> "FAILURE"
                "normal", "working", "work", "regular", "standard", "n" -> "NORMAL"
                else -> "NORMAL"
            }
        }
        return when (rawSetOrder.trim().lowercase(Locale.US)) {
            "w", "warmup", "warm-up", "warm up" -> "WARMUP"
            "d", "drop", "dropset", "drop_set", "drop set" -> "DROP"
            "f", "failure", "fail" -> "FAILURE"
            else -> "NORMAL"
        }
    }

    private fun guessMuscleGroup(exerciseName: String): String {
        val lower = exerciseName.lowercase(Locale.US)
        return when {
            lower.contains("bench") || lower.contains("chest") || lower.contains("push-up") || lower.contains("fly") -> "Chest"
            lower.contains("row") || lower.contains("pull-up") || lower.contains("pulldown") || lower.contains("deadlift") -> "Back"
            lower.contains("squat") || lower.contains("leg") || lower.contains("lunge") || lower.contains("calf") || lower.contains("thrust") -> "Legs"
            lower.contains("shoulder") || lower.contains("overhead") || lower.contains("lateral") || lower.contains("face pull") -> "Shoulders"
            lower.contains("curl") || lower.contains("tricep") || lower.contains("pushdown") || lower.contains("dip") -> "Arms"
            lower.contains("plank") || lower.contains("crunch") || lower.contains("ab") || lower.contains("core") -> "Core"
            else -> "Full Body"
        }
    }
}
