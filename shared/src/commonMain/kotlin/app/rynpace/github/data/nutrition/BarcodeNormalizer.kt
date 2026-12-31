package app.rynpace.github.data.nutrition

/**
 * Pure-Kotlin GS1 barcode validator, UPC-E expander, and canonical lookup candidate generator.
 * Shared across Android, iOS, and JVM tests.
 */
object BarcodeNormalizer {

    fun sanitize(raw: String): String = raw.filter { it.isDigit() }

    /**
     * Validates standard GS1 GTIN check digits (GTIN-8, UPC-A/GTIN-12, EAN-13/GTIN-13, GTIN-14).
     * Returns true for valid check digits; returns false for non-GTIN lengths or failed checksums.
     */
    fun isValidGtinCheckDigit(digits: String): Boolean {
        val clean = sanitize(digits)
        if (clean.length !in setOf(8, 12, 13, 14)) return false
        val body = clean.dropLast(1)
        val expectedCheck = clean.last().digitToInt()
        var sum = 0
        // Starting from rightmost body digit, alternate weights 3 and 1
        for (i in body.indices.reversed()) {
            val posFromRight = body.length - 1 - i
            val weight = if (posFromRight % 2 == 0) 3 else 1
            sum += body[i].digitToInt() * weight
        }
        val computedCheck = (10 - (sum % 10)) % 10
        return computedCheck == expectedCheck
    }

    /**
     * Expands an 8-digit UPC-E (or 6-digit zero-suppressed core) into its canonical 12-digit UPC-A.
     * Returns null if input is not a valid UPC-E representation.
     */
    fun expandUpcE(raw: String): String? {
        val clean = sanitize(raw)
        val (numberSystem, body, checkDigit) = when (clean.length) {
            8 -> {
                val ns = clean[0]
                if (ns != '0' && ns != '1') return null
                Triple(ns, clean.substring(1, 7), clean[7])
            }
            6 -> Triple('0', clean, null)
            else -> return null
        }

        val d1 = body[0]
        val d2 = body[1]
        val d3 = body[2]
        val d4 = body[3]
        val d5 = body[4]
        val d6 = body[5]

        val manufacturerAndProduct = when (d6) {
            '0', '1', '2' -> "$d1$d2${d6}0000$d3$d4$d5"
            '3' -> "$d1$d2${d3}00000$d4$d5"
            '4' -> "$d1$d2$d3${d4}00000$d5"
            '5', '6', '7', '8', '9' -> "$d1$d2$d3$d4${d5}0000$d6"
            else -> return null
        }
        val eleven = "$numberSystem$manufacturerAndProduct"
        var sum = 0
        for (i in eleven.indices.reversed()) {
            val posFromRight = eleven.length - 1 - i
            val weight = if (posFromRight % 2 == 0) 3 else 1
            sum += eleven[i].digitToInt() * weight
        }
        val computedCheck = ((10 - (sum % 10)) % 10).digitToChar()
        if (checkDigit != null && checkDigit != computedCheck) {
            return null
        }
        return "$eleven$computedCheck"
    }

    /**
     * Produces ordered, deduplicated lookup candidates for Open Food Facts / local catalog lookups:
     * - 8-digit UPC-E (starting with 0 or 1 and passing UPC-E check digit): expanded 12-digit UPC-A,
     *   13-digit EAN-13 ("0" + UPC-A), and the original 8-digit code.
     * - 12-digit UPC-A: original 12-digit and 0-padded 13-digit EAN-13.
     * - 13-digit EAN-13 starting with "0": original 13-digit and stripped 12-digit UPC-A.
     * - 14-digit GTIN-14 starting with "0": original 14-digit and stripped 13-digit (plus 12-digit if applicable).
     */
    fun candidateLookupCodes(raw: String): List<String> {
        val clean = sanitize(raw)
        if (clean.length < 6) return emptyList()
        val out = linkedSetOf<String>()
        when (clean.length) {
            8 -> {
                // If it's a valid UPC-E (number system 0/1), expand first while also keeping raw EAN-8
                if (clean[0] == '0' || clean[0] == '1') {
                    val upcA = expandUpcE(clean)
                    if (upcA != null) {
                        out += "0$upcA"
                        out += upcA
                    }
                }
                out += clean
            }
            12 -> {
                out += clean
                out += "0$clean"
            }
            13 -> {
                out += clean
                if (clean.startsWith("0")) {
                    out += clean.drop(1)
                }
            }
            14 -> {
                out += clean
                if (clean.startsWith("0")) {
                    val ean13 = clean.drop(1)
                    out += ean13
                    if (ean13.startsWith("0")) {
                        out += ean13.drop(1)
                    }
                }
            }
            else -> out += clean
        }
        return out.toList()
    }
}
