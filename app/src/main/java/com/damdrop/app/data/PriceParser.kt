package com.damdrop.app.data

/** Result of reading a price out of text. We never invent a price. */
data class ParsedPrice(
    val amount: Double,
    val currency: String, // symbol/code exactly as detected; "" if none
    val rawText: String,
)

object PriceParser {

    private val SYMBOLS = listOf("৳", "$", "₹", "€", "£")
    // Extra currency tokens mapped to a canonical symbol for display when present.
    private val CODE_MAP = linkedMapOf(
        "BDT" to "৳", "TK" to "৳", "TK." to "৳", "TAKA" to "৳",
        "USD" to "$", "US$" to "$",
        "INR" to "₹", "RS" to "₹", "RS." to "₹",
        "EUR" to "€", "GBP" to "£",
    )

    private val BANGLA_DIGITS = "০১২৩৪৫৬৭৮৯"

    fun toAsciiDigits(s: String): String = buildString {
        for (c in s) {
            val idx = BANGLA_DIGITS.indexOf(c)
            append(if (idx >= 0) ('0' + idx) else c)
        }
    }

    /** Detect currency from text; returns the exact symbol/code as it appears, canonicalized. */
    fun detectCurrency(text: String): String {
        val t = text.trim()
        // Symbols first.
        for (sym in SYMBOLS) if (t.contains(sym)) return sym
        val upper = t.uppercase()
        // Longest keys first to match "US$" before "$" etc.
        for (key in CODE_MAP.keys.sortedByDescending { it.length }) {
            if (upper.contains(key)) return CODE_MAP[key]!!
        }
        return ""
    }

    /**
     * Extract a numeric price from arbitrary text. Returns null if no number is present.
     * Handles Bangla digits, thousands separators, and decimal commas.
     */
    fun parse(text: String): ParsedPrice? {
        val currency = detectCurrency(text)
        val normalized = toAsciiDigits(text)
        // Find first numeric token: digits with optional . , spaces separators.
        val match = Regex("""\d[\d\s.,]*\d|\d""").find(normalized) ?: return null
        val token = match.value.trim().trim('.', ',', ' ')
        val amount = parseAmount(token) ?: return null
        return ParsedPrice(amount = amount, currency = currency, rawText = text.trim())
    }

    /** Parse a pure numeric token like "1,299.00" / "1.299,00" / "1299". */
    fun parseAmount(token0: String): Double? {
        val token = toAsciiDigits(token0).replace(" ", "")
        if (token.isEmpty() || !token.any { it.isDigit() }) return null

        val hasComma = token.contains(',')
        val hasDot = token.contains('.')

        val normalized = when {
            hasComma && hasDot -> {
                // The rightmost separator is the decimal point.
                if (token.lastIndexOf(',') > token.lastIndexOf('.')) {
                    token.replace(".", "").replace(',', '.')
                } else {
                    token.replace(",", "")
                }
            }
            hasComma -> {
                val groups = token.split(',')
                val rest = groups.drop(1)
                // Thousands grouping (western 1,000,000; Indian 1,00,000; "1,299") -> strip commas.
                // A single comma with a non-3-digit tail ("1,29") -> decimal comma.
                val looksThousands = groups.size >= 2 &&
                    groups.first().isNotEmpty() &&
                    rest.all { it.length == 3 } ||
                    groups.size >= 3 && rest.dropLast(1).all { it.length == 2 } && rest.last().length == 3
                if (looksThousands) token.replace(",", "") else token.replace(",", ".")
            }
            hasDot -> {
                val last = token.substringAfterLast('.')
                val parts = token.split('.')
                // Multiple dots = thousands ("1.299.000"); single dot with 3 trailing digits = thousands if >1 group
                if (parts.size > 2) token.replace(".", "")
                else if (last.length == 3 && parts[0].length >= 1 && parts.size == 2) {
                    // ambiguous "1.299": in BDT/INR style, treat trailing-3 as thousands only if integer part non-empty
                    // Keep as thousands for safety with shops; "x.xxx" decimals are rare in prices.
                    token.replace(".", "")
                } else token
            }
            else -> token
        }
        return normalized.toDoubleOrNull()?.takeIf { !it.isNaN() && !it.isInfinite() }
    }
}
