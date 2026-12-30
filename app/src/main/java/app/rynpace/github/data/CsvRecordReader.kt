package app.rynpace.github.data

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Thrown when RFC 4180 CSV syntax is malformed (for example, an unterminated quoted field)
 * or exceeds safe memory bounds.
 */
class CsvFormatException(
    message: String,
    val affectedRecordNumber: Int? = null,
    val affectedLineNumber: Int? = null
) : IllegalArgumentException(message)

/**
 * A single logical RFC 4180 CSV record that may span multiple physical lines when fields
 * contain quoted embedded newlines.
 */
data class CsvParsedRecord(
    val recordNumber: Int,
    val startLineNumber: Int,
    val fields: List<String>,
    val blankLineBefore: Boolean,
    val singleFieldWasQuoted: Boolean = false
)

/**
 * Bounded-memory, record-aware RFC 4180 CSV reader (Audit 34).
 *
 * Guarantees:
 * - Strips leading UTF-8 BOM (`\uFEFF`)
 * - Handles CRLF (`\r\n`), LF (`\n`), and bare CR (`\r`)
 * - Preserves embedded commas, escaped quotes (`""`), and embedded newlines inside quoted fields
 * - Ignores trailing/final blank lines while tracking blank-line separators between logical records
 * - Fails cleanly before commit on unterminated quoted fields with the affected record and line number
 */
object CsvRecordReader {

    const val MAX_CSV_CHARS = 25_000_000
    const val MAX_CSV_RECORDS = 150_000
    const val MAX_FIELD_CHARS = 65_536

    // Enforce the same bounds during SAF ingestion and pasted-input parsing.
    suspend fun readDocument(reader: java.io.Reader, limit: Int = MAX_CSV_CHARS): String {
        val chunk = CharArray(8192)
        val result = StringBuilder()
        while (true) {
            currentCoroutineContext().ensureActive()
            val count = reader.read(chunk)
            if (count < 0) return result.toString()
            if (count > limit - result.length) {
                throw CsvFormatException("CSV exceeds $limit characters. Split the file at a complete day boundary.")
            }
            result.append(chunk, 0, count)
        }
    }

    fun readRecords(
        csvText: String,
        maxChars: Int = MAX_CSV_CHARS,
        maxRecords: Int = MAX_CSV_RECORDS,
        checkActive: () -> Unit = {}
    ): List<CsvParsedRecord> {
        if (csvText.length > maxChars) {
            throw CsvFormatException(
                "CSV file exceeds the maximum supported size of ${maxChars / 1_000_000} MB."
            )
        }
        val startOffset = if (csvText.isNotEmpty() && csvText[0] == '\uFEFF') 1 else 0
        val length = csvText.length
        if (startOffset >= length) return emptyList()

        val records = mutableListOf<CsvParsedRecord>()
        var i = startOffset
        var physicalLine = 1
        var sawBlankBefore = false

        while (i < length) {
            checkActive()
            // Skip physical blank lines between logical records
            val lineProbeStart = i
            var probe = i
            while (probe < length && (csvText[probe] == ' ' || csvText[probe] == '\t')) {
                probe++
            }
            if (probe >= length) {
                // Trailing whitespace-only tail at EOF: ignore cleanly
                break
            }
            if (csvText[probe] == '\r' || csvText[probe] == '\n') {
                if (records.isNotEmpty()) {
                    sawBlankBefore = true
                }
                if (csvText[probe] == '\r' && probe + 1 < length && csvText[probe + 1] == '\n') {
                    i = probe + 2
                } else {
                    i = probe + 1
                }
                physicalLine++
                continue
            }

            if (records.size >= maxRecords) {
                throw CsvFormatException(
                    message = "CSV exceeds the maximum supported limit of $maxRecords records.",
                    affectedRecordNumber = records.size + 1,
                    affectedLineNumber = physicalLine
                )
            }

            val nextRecordNumber = records.size + 1
            val recordStartLine = physicalLine
            val fields = mutableListOf<String>()
            val currentField = StringBuilder()
            var inQuotes = false
            var fieldHasContent = false
            var currentFieldWasQuoted = false
            var firstFieldWasQuoted = false
            var recordFinished = false

            i = lineProbeStart
            while (i < length && !recordFinished) {
                if (i % 8192 == 0) checkActive()
                if (fields.size >= 256) throw CsvFormatException("CSV supports at most 256 columns.", nextRecordNumber, physicalLine)
                val ch = csvText[i]
                if (inQuotes) {
                    when (ch) {
                        '"' -> {
                            if (i + 1 < length && csvText[i + 1] == '"') {
                                appendBounded(currentField, '"', nextRecordNumber, recordStartLine)
                                i += 2
                            } else {
                                inQuotes = false
                                i++
                            }
                        }
                        '\r' -> {
                            appendBounded(currentField, '\n', nextRecordNumber, recordStartLine)
                            if (i + 1 < length && csvText[i + 1] == '\n') {
                                i += 2
                            } else {
                                i++
                            }
                            physicalLine++
                        }
                        '\n' -> {
                            appendBounded(currentField, '\n', nextRecordNumber, recordStartLine)
                            i++
                            physicalLine++
                        }
                        else -> {
                            appendBounded(currentField, ch, nextRecordNumber, recordStartLine)
                            i++
                        }
                    }
                } else {
                    when (ch) {
                        '"' -> {
                            if (!fieldHasContent && currentField.all { it == ' ' || it == '\t' }) {
                                currentField.clear()
                                inQuotes = true
                                fieldHasContent = true
                                currentFieldWasQuoted = true
                                if (fields.isEmpty()) firstFieldWasQuoted = true
                                i++
                            } else {
                                appendBounded(currentField, ch, nextRecordNumber, recordStartLine)
                                fieldHasContent = true
                                i++
                            }
                        }
                        ',' -> {
                            fields.add(currentField.toString())
                            currentField.clear()
                            fieldHasContent = false
                            currentFieldWasQuoted = false
                            i++
                        }
                        '\r' -> {
                            fields.add(currentField.toString())
                            currentField.clear()
                            if (i + 1 < length && csvText[i + 1] == '\n') {
                                i += 2
                            } else {
                                i++
                            }
                            physicalLine++
                            recordFinished = true
                        }
                        '\n' -> {
                            fields.add(currentField.toString())
                            currentField.clear()
                            i++
                            physicalLine++
                            recordFinished = true
                        }
                        else -> {
                            if (ch != ' ' && ch != '\t') {
                                fieldHasContent = true
                            }
                            appendBounded(currentField, ch, nextRecordNumber, recordStartLine)
                            i++
                        }
                    }
                }
            }

            if (inQuotes) {
                throw CsvFormatException(
                    message = "Malformed CSV: unterminated quoted field in record #$nextRecordNumber (line $recordStartLine). Close the opening quote before importing.",
                    affectedRecordNumber = nextRecordNumber,
                    affectedLineNumber = recordStartLine
                )
            }

            if (!recordFinished) {
                fields.add(currentField.toString())
            }

            // Skip completely empty non-quoted lines (defensive)
            val isBlankRecord = fields.size == 1 && !firstFieldWasQuoted && fields[0].isBlank()
            if (!isBlankRecord) {
                records.add(
                    CsvParsedRecord(
                        recordNumber = nextRecordNumber,
                        startLineNumber = recordStartLine,
                        fields = fields,
                        blankLineBefore = sawBlankBefore,
                        singleFieldWasQuoted = fields.size == 1 && (firstFieldWasQuoted || currentFieldWasQuoted)
                    )
                )
                sawBlankBefore = false
            }
        }

        return records
    }

    fun parseSingleRecord(line: String): List<String> {
        val parsed = readRecords(line)
        return parsed.firstOrNull()?.fields ?: listOf("")
    }

    private fun appendBounded(
        sb: StringBuilder,
        ch: Char,
        recordNumber: Int,
        lineNumber: Int
    ) {
        if (sb.length >= MAX_FIELD_CHARS) {
            throw CsvFormatException(
                message = "CSV field in record #$recordNumber (line $lineNumber) exceeds maximum allowed length ($MAX_FIELD_CHARS chars).",
                affectedRecordNumber = recordNumber,
                affectedLineNumber = lineNumber
            )
        }
        sb.append(ch)
    }
}

/**
 * Provenance for imported workout duration and derived calorie burn (Audit 33).
 */
enum class WorkoutDurationProvenance(val label: String, val noteSummary: String) {
    RECORDED_DURATION(
        label = "Recorded duration",
        noteSummary = "Duration preserved from CSV"
    ),
    START_END_TIMESTAMPS(
        label = "Start/end timestamps",
        noteSummary = "Duration derived from start & end timestamps"
    ),
    ESTIMATED_FROM_SETS(
        label = "Estimated from set count",
        noteSummary = "Duration & calorie burn estimated from set count (no valid duration in CSV)"
    ),
    USER_CORRECTED(
        label = "Edited in preview",
        noteSummary = "Duration adjusted during import preview"
    )
}

sealed interface CsvDurationParseResult {
    data class Valid(val minutes: Int) : CsvDurationParseResult
    data class Invalid(val reason: String) : CsvDurationParseResult
}

/**
 * Parses workout duration columns in minutes, seconds, hours, human units ("1h 15m", "45 min",
 * "2700s"), and clock notation ("1:15:00", "45:00"), or derives elapsed minutes from start/end
 * timestamps including overnight workouts crossing midnight (Audit 33).
 */
object CsvDurationParser {

    const val MIN_DURATION_MINUTES = 1
    const val MAX_DURATION_MINUTES = 1_440

    private val HOURS_MINUTES_SECONDS_REGEX = Regex(
        """^(?:(\d+(?:\.\d+)?)\s*(?:hours?|hrs?|h))?\s*(?:(\d+(?:\.\d+)?)\s*(?:minutes?|mins?|m))?\s*(?:(\d+(?:\.\d+)?)\s*(?:seconds?|secs?|s))?$""",
        RegexOption.IGNORE_CASE
    )
    private val CLOCK_HMS_REGEX = Regex("""^(\d{1,2}):(\d{2}):(\d{2})$""")
    private val CLOCK_TWO_PART_REGEX = Regex("""^(\d{1,3}):(\d{2})$""")
    private val TIME_ONLY_REGEX = Regex("""^(\d{1,2}):(\d{2})(?::(\d{2}))?(?:\s*([AaPp][Mm]))?$""")

    fun findDurationColumnIndex(lowerHeaders: List<String>): Int {
        val exactPriority = listOf(
            "durationmin", "duration_min", "duration_minutes", "duration (min)", "duration (minutes)",
            "workout_duration", "workout duration", "workoutduration",
            "duration", "duration_sec", "duration_seconds", "durationsec", "duration (s)", "duration (sec)",
            "duration (seconds)", "duration_hr", "duration_hrs", "duration_hours", "duration (h)", "duration (hours)",
            "elapsed_time", "elapsed time", "elapsed_seconds", "time_min", "time_sec", "session_duration", "length_min", "length"
        )
        for (candidate in exactPriority) {
            val idx = lowerHeaders.indexOfFirst { it == candidate }
            if (idx >= 0) return idx
        }
        return lowerHeaders.indexOfFirst { header ->
            header.contains("duration") ||
                header.contains("elapsed") ||
                header == "workout_length"
        }
    }

    fun findEndTimeColumnIndex(
        lowerHeaders: List<String>,
        dateIdx: Int,
        startTimeIdx: Int
    ): Int {
        val candidates = setOf(
            "end_time", "end time", "endtime",
            "ended_at", "endedat", "endedatiso", "ended_at_iso",
            "finish_time", "finish time", "finishtime",
            "finished_at", "completed_at"
        )
        return lowerHeaders.withIndex().indexOfFirst { (idx, header) ->
            idx != dateIdx && idx != startTimeIdx && (header in candidates || header.contains("end_time") || header.contains("ended_at"))
        }
    }

    fun parseDurationValue(raw: String, headerName: String): CsvDurationParseResult {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return CsvDurationParseResult.Invalid("Missing duration value")
        }
        val lowerHeader = headerName.lowercase(Locale.US)
        val headerIsSeconds = lowerHeader.contains("sec") || lowerHeader.endsWith("(s)") || lowerHeader == "s"
        val headerIsHours = lowerHeader.contains("hour") || lowerHeader.contains("hr") || lowerHeader.endsWith("(h)")

        // 1. Clock format H:MM:SS
        CLOCK_HMS_REGEX.matchEntire(trimmed)?.let { m ->
            val h = m.groupValues[1].toIntOrNull() ?: return CsvDurationParseResult.Invalid("Invalid clock duration \"$trimmed\"")
            val min = m.groupValues[2].toIntOrNull() ?: return CsvDurationParseResult.Invalid("Invalid clock duration \"$trimmed\"")
            val sec = m.groupValues[3].toIntOrNull() ?: return CsvDurationParseResult.Invalid("Invalid clock duration \"$trimmed\"")
            if (min !in 0..59 || sec !in 0..59) {
                return CsvDurationParseResult.Invalid("Invalid clock duration \"$trimmed\"")
            }
            val totalMinutes = ((h * 3600 + min * 60 + sec) / 60.0).roundToInt()
            return validateMinutes(totalMinutes, trimmed)
        }

        // 2. Two-part clock format A:BB
        CLOCK_TWO_PART_REGEX.matchEntire(trimmed)?.let { m ->
            val first = m.groupValues[1].toIntOrNull() ?: return CsvDurationParseResult.Invalid("Invalid clock duration \"$trimmed\"")
            val second = m.groupValues[2].toIntOrNull() ?: return CsvDurationParseResult.Invalid("Invalid clock duration \"$trimmed\"")
            if (second !in 0..59) {
                return CsvDurationParseResult.Invalid("Invalid clock duration \"$trimmed\"")
            }
            val totalMinutes = when {
                headerIsSeconds -> ((first * 60 + second) / 60.0).roundToInt()
                headerIsHours -> first * 60 + second
                first >= 10 -> ((first * 60 + second) / 60.0).roundToInt() // e.g., "45:00" -> 45 min
                else -> first * 60 + second // e.g., "1:15" -> 75 min
            }
            return validateMinutes(totalMinutes, trimmed)
        }

        // 3. Plain numeric value (with unit determined by column header)
        val plainNum = trimmed.replace(",", ".").toDoubleOrNull()
        if (plainNum != null) {
            if (!plainNum.isFinite() || plainNum <= 0.0) {
                return CsvDurationParseResult.Invalid("Non-positive or non-finite duration \"$trimmed\"")
            }
            val minutes = when {
                headerIsSeconds -> (plainNum / 60.0).roundToInt()
                headerIsHours -> (plainNum * 60.0).roundToInt()
                else -> plainNum.roundToInt()
            }
            return validateMinutes(minutes, trimmed)
        }

        // 4. Compound unit strings ("1h 15m", "45 min", "2700s", "1.5 hrs")
        HOURS_MINUTES_SECONDS_REGEX.matchEntire(trimmed)?.let { m ->
            val hStr = m.groupValues[1]
            val mStr = m.groupValues[2]
            val sStr = m.groupValues[3]
            if (hStr.isNotEmpty() || mStr.isNotEmpty() || sStr.isNotEmpty()) {
                val hours = hStr.toDoubleOrNull() ?: 0.0
                val mins = mStr.toDoubleOrNull() ?: 0.0
                val secs = sStr.toDoubleOrNull() ?: 0.0
                val totalMin = (hours * 60.0 + mins + secs / 60.0).roundToInt()
                return validateMinutes(totalMin, trimmed)
            }
        }

        return CsvDurationParseResult.Invalid("Unrecognized duration \"$trimmed\"")
    }

    fun deriveDurationFromStartEnd(
        startDateKey: String,
        startEpochMs: Long,
        rawEnd: String,
        dateOrder: CsvDateOrder,
        dateParser: (String, CsvDateOrder) -> ParsedCsvDateResult
    ): CsvDurationParseResult {
        val trimmedEnd = rawEnd.trim()
        if (trimmedEnd.isEmpty()) {
            return CsvDurationParseResult.Invalid("Missing end timestamp")
        }

        // Case A: full date+time end timestamp
        val fullParsed = dateParser(trimmedEnd, dateOrder)
        if (fullParsed is ParsedCsvDateResult.Valid && fullParsed.hasTimeOfDay && fullParsed.startedAtEpochMs != null) {
            val deltaMs = fullParsed.startedAtEpochMs - startEpochMs
            if (deltaMs <= 0L) {
                return CsvDurationParseResult.Invalid("End timestamp \"$trimmedEnd\" is not after start time")
            }
            val minutes = (deltaMs / 60_000.0).roundToInt()
            return validateMinutes(minutes, trimmedEnd)
        }

        // Case B: time-only end string ("00:35", "11:45 PM") — supports overnight rollover!
        TIME_ONLY_REGEX.matchEntire(trimmedEnd)?.let {
            val combinedSameDay = dateParser("$startDateKey $trimmedEnd", dateOrder)
            if (combinedSameDay is ParsedCsvDateResult.Valid && combinedSameDay.startedAtEpochMs != null) {
                var endMs = combinedSameDay.startedAtEpochMs
                if (endMs <= startEpochMs) {
                    // Overnight session crossing midnight: advance end timestamp by 1 calendar day
                    val cal = Calendar.getInstance().apply {
                        timeInMillis = endMs
                        add(Calendar.DAY_OF_YEAR, 1)
                    }
                    endMs = cal.timeInMillis
                }
                val deltaMs = endMs - startEpochMs
                val minutes = (deltaMs / 60_000.0).roundToInt()
                return validateMinutes(minutes, trimmedEnd)
            }
        }

        return CsvDurationParseResult.Invalid("Unrecognized end timestamp \"$trimmedEnd\"")
    }

    private fun validateMinutes(minutes: Int, raw: String): CsvDurationParseResult {
        if (minutes < MIN_DURATION_MINUTES || minutes > MAX_DURATION_MINUTES) {
            return CsvDurationParseResult.Invalid(
                "Out-of-range duration \"$raw\" ($minutes min; expected $MIN_DURATION_MINUTES..$MAX_DURATION_MINUTES min)"
            )
        }
        return CsvDurationParseResult.Valid(minutes)
    }
}
