package app.rynpace.github.data

import java.text.Normalizer
import java.util.Locale

/**
 * Centralized export safety policies for CoreMetric spreadsheet CSV exports and user-facing
 * export filenames (Gemini report follow-up #1).
 *
 * Design separation:
 * 1. **Spreadsheet free-text cells** ([serializeSpreadsheetTextCell]): User-authored text
 *    (workout titles, notes, exercise names, food names, brands, activity labels) is neutralized
 *    against spreadsheet formula interpretation by prefixing a single apostrophe (`'`) whenever
 *    the value begins with—or has leading whitespace followed by—a formula trigger character
 *    (`=`, `+`, `-`, `@`, `\t`, `\r`). RFC 4180 CSV quoting is then applied whenever commas,
 *    quotes, or line breaks appear. Native JSON backups remain untouched and preserve verbatim
 *    strings.
 * 2. **Numeric cells** ([serializeSpreadsheetNumericCell]): Genuine numeric measurements
 *    (weights, reps, calories, macros, biometrics) bypass text formula prefixing so spreadsheets
 *    preserve numeric types and calculations.
 * 3. **User-facing export filenames** ([normalizeExportFilename]): Centralizes character
 *    sanitization, path-traversal protection, Unicode normalization, length bounds, readable
 *    fallback defaults for blank/symbol-only names, and guaranteed extension retention.
 */
object ExportSafetyPolicy {

    /** Leading or post-whitespace characters that spreadsheet applications treat as formulas. */
    private val FORMULA_TRIGGERS = charArrayOf('=', '+', '-', '@', '\t', '\r')

    /** Filesystem-reserved or shell/SAF-unsafe characters stripped from user-facing filenames. */
    private val UNSAFE_FILENAME_CHARS = Regex("[/\\\\:*?\"<>|\\u0000-\\u001F\\u007F]+")

    /** Reserved DOS/Windows device names avoided for cross-platform export compatibility. */
    private val RESERVED_DEVICE_NAMES = setOf(
        "con", "prn", "aux", "nul",
        "com1", "com2", "com3", "com4", "com5", "com6", "com7", "com8", "com9",
        "lpt1", "lpt2", "lpt3", "lpt4", "lpt5", "lpt6", "lpt7", "lpt8", "lpt9"
    )

    const val DEFAULT_MAX_FILENAME_BASE_LENGTH = 64

    /**
     * Neutralizes a user-supplied text value for spreadsheet CSV cells without altering genuine
     * numeric columns or native JSON backups.
     *
     * Note: Even if a user enters text like `"+100"` or `"-5"` in a free-text column (such as
     * WorkoutTitle, FoodName, or Notes), it is treated as literal text rather than a formula.
     */
    fun neutralizeSpreadsheetText(raw: String): String {
        if (raw.isEmpty()) return raw
        val firstChar = raw[0]
        val trimmedStart = raw.trimStart { it.isWhitespace() || it == '\uFEFF' }
        val firstNonWhitespace = trimmedStart.firstOrNull()
        val needsPrefix = firstChar in FORMULA_TRIGGERS ||
            (firstNonWhitespace != null && firstNonWhitespace in FORMULA_TRIGGERS) ||
            (firstChar == '\'' && raw.length > 1 && raw.substring(1).let { rest ->
                val restFirst = rest.trimStart().firstOrNull()
                rest[0] in FORMULA_TRIGGERS || (restFirst != null && restFirst in FORMULA_TRIGGERS)
            })
        return if (needsPrefix) "'$raw" else raw
    }

    /**
     * Reverses [neutralizeSpreadsheetText] when round-tripping CoreMetric-generated CSV files
     * back through the CSV importer.
     */
    fun restoreNeutralizedSpreadsheetText(cell: String): String {
        if (cell.length < 2 || cell[0] != '\'') return cell
        val rest = cell.substring(1)
        val firstRest = rest[0]
        val firstNonWs = rest.trimStart { it.isWhitespace() || it == '\uFEFF' }.firstOrNull()
        val wasPrefixed = firstRest in FORMULA_TRIGGERS ||
            (firstNonWs != null && firstNonWs in FORMULA_TRIGGERS) ||
            (firstRest == '\'' && rest.length > 1 && rest.substring(1).let { inner ->
                val innerNonWs = inner.trimStart().firstOrNull()
                inner[0] in FORMULA_TRIGGERS || (innerNonWs != null && innerNonWs in FORMULA_TRIGGERS)
            })
        return if (wasPrefixed) rest else cell
    }

    /**
     * Formats a user-supplied free-text cell for CSV output using [neutralizeSpreadsheetText]
     * followed by RFC 4180 quoting.
     */
    fun serializeSpreadsheetTextCell(raw: String): String =
        quoteCsvField(neutralizeSpreadsheetText(raw))

    /**
     * Formats a genuine numeric measurement cell for CSV output without formula-guard apostrophes
     * so spreadsheet applications keep the column numeric.
     */
    fun serializeSpreadsheetNumericCell(formattedNumber: String): String {
        val trimmed = formattedNumber.trim()
        if (trimmed.isEmpty()) return ""
        return if (trimmed.toDoubleOrNull() != null && trimmed.toDouble().isFinite()) {
            trimmed
        } else {
            // Defensive fallback if a caller passes non-numeric data into a numeric slot
            serializeSpreadsheetTextCell(formattedNumber)
        }
    }

    /**
     * Formats a structured non-free-text cell (ISO dates, enum keys, booleans, barcodes).
     */
    fun serializeSpreadsheetStructuredCell(raw: String): String =
        quoteCsvField(neutralizeSpreadsheetText(raw))

    private fun quoteCsvField(value: String): String {
        val needsQuoting = value.contains(',') ||
            value.contains('"') ||
            value.contains('\n') ||
            value.contains('\r')
        return if (needsQuoting) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
    }

    /**
     * Normalizes an export filename safely across Android SAF, local cache FileProvider, and
     * desktop filesystems while preserving safe localized Unicode characters and exact extension.
     */
    fun normalizeExportFilename(
        rawBaseName: String,
        defaultBaseName: String,
        extension: String,
        maxBaseLength: Int = DEFAULT_MAX_FILENAME_BASE_LENGTH
    ): String {
        val cleanExtension = extension
            .trim()
            .trimStart('.')
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]"), "")
            .ifEmpty { "txt" }

        val cleanFallback = sanitizeSegment(defaultBaseName).ifEmpty { "rynpace_export" }
        val normalizedBase = sanitizeSegment(rawBaseName)
            .takeIf { it.isNotEmpty() && it.lowercase(Locale.US) !in RESERVED_DEVICE_NAMES }
            ?: cleanFallback

        val boundedBase = truncateUtf16Safely(normalizedBase, maxBaseLength.coerceAtLeast(8))
            .trim('_', '-', '.')
            .ifEmpty { cleanFallback }

        return "$boundedBase.$cleanExtension"
    }

    /**
     * Builds a safe, readable Family Pack filename for a household group name.
     */
    fun familyPackFilename(groupName: String): String {
        val cleanGroup = sanitizeSegment(groupName)
        val rawBase = if (cleanGroup.isEmpty()) {
            "rynpace_family_group"
        } else {
            "rynpace_family_$cleanGroup"
        }
        return normalizeExportFilename(
            rawBaseName = rawBase,
            defaultBaseName = "rynpace_family_group",
            extension = "json",
            maxBaseLength = DEFAULT_MAX_FILENAME_BASE_LENGTH
        )
    }

    /**
     * Builds a safe CSV export filename for the given [CsvExportScope] and date key.
     */
    fun csvExportFilename(scope: CsvExportScope, dateKey: String): String =
        normalizeExportFilename(
            rawBaseName = "${scope.filePrefix}_$dateKey",
            defaultBaseName = scope.filePrefix,
            extension = "csv",
            maxBaseLength = DEFAULT_MAX_FILENAME_BASE_LENGTH
        )

    /**
     * Builds a safe JSON backup filename for plain or encrypted backups.
     */
    fun backupExportFilename(dateKey: String, encrypted: Boolean): String {
        val prefix = if (encrypted) "rynpace_encrypted_backup" else "rynpace_backup"
        return normalizeExportFilename(
            rawBaseName = "${prefix}_$dateKey",
            defaultBaseName = prefix,
            extension = "json",
            maxBaseLength = DEFAULT_MAX_FILENAME_BASE_LENGTH
        )
    }

    private fun sanitizeSegment(raw: String): String {
        if (raw.isBlank()) return ""
        val nfc = Normalizer.normalize(raw, Normalizer.Form.NFC)
        val stripped = nfc
            .replace(UNSAFE_FILENAME_CHARS, " ")
            .replace("'", "")
            .replace("..", " ")
        val sb = StringBuilder(stripped.length)
        var lastWasSep = false
        var i = 0
        while (i < stripped.length) {
            val cp = stripped.codePointAt(i)
            val charCount = Character.charCount(cp)
            val isSafe = Character.isLetterOrDigit(cp) || cp == '-'.code || cp == '_'.code
            if (isSafe) {
                if (cp == '_'.code) {
                    if (!lastWasSep && sb.isNotEmpty()) {
                        sb.append('_')
                        lastWasSep = true
                    }
                } else {
                    sb.appendCodePoint(cp)
                    lastWasSep = false
                }
            } else if (!lastWasSep && sb.isNotEmpty()) {
                sb.append('_')
                lastWasSep = true
            }
            i += charCount
        }
        return sb.toString().trim('_', '-', '.')
    }

    private fun truncateUtf16Safely(text: String, maxLength: Int): String {
        if (text.length <= maxLength) return text
        var end = maxLength
        if (end > 0 && Character.isHighSurrogate(text[end - 1])) {
            end -= 1
        }
        return text.substring(0, end)
    }
}
