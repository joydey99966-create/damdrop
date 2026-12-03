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
    private val DEVANAGARI_DIGITS = "०१२३४५६७८९"
    private val ARABIC_INDIC_DIGITS = "٠١٢٣٤٥٦٧٨٩"

    fun toAsciiDigits(s: String): String = buildString {
        for (c in s) {
            // Bangla first, then Devanagari (०-९, used for ₹ prices) and
            // Arabic-Indic (٠-٩); anything else passes through unchanged.
            val idx = BANGLA_DIGITS.indexOf(c)
                .takeIf { it >= 0 }
                ?: DEVANAGARI_DIGITS.indexOf(c).takeIf { it >= 0 }
                ?: ARABIC_INDIC_DIGITS.indexOf(c)
            append(if (idx >= 0) ('0' + idx) else c)
        }
    }

    /** One currency mark found in the text, with its position (for nearest-mark matching). */
    private data class CurrencyMark(val index: Int, val symbol: String, val length: Int)

    /**
     * All currency marks in [text], in text order: every symbol occurrence, plus
     * every currency code matched on word boundaries — a code must not be
     * immediately preceded or followed by a letter or digit, so "RS" never fires
     * inside "first" / "worst" / "person". Keys ending in "." ("RS.", "TK.")
     * match with or without the dot.
     */
    private fun findCurrencyMarks(text: String): List<CurrencyMark> {
        val marks = mutableListOf<CurrencyMark>()
        for (sym in SYMBOLS) {
            var idx = text.indexOf(sym)
            while (idx >= 0) {
                marks.add(CurrencyMark(idx, sym, sym.length))
                idx = text.indexOf(sym, idx + sym.length)
            }
        }
        for ((key, sym) in CODE_MAP) {
            val base = key.trimEnd('.')
            val pattern = Regex(
                "(?<![A-Za-z0-9])" + Regex.escape(base) + "(?![A-Za-z0-9])",
                RegexOption.IGNORE_CASE,
            )
            for (m in pattern.findAll(text)) {
                marks.add(CurrencyMark(m.range.first, sym, m.value.length))
            }
        }
        return marks.distinct().sortedBy { it.index }
    }

    /** Detect currency from text; returns the exact symbol/code as it appears, canonicalized. */
    fun detectCurrency(text: String): String {
        val t = text.trim()
        // Symbols first (list order, as before).
        for (sym in SYMBOLS) if (t.contains(sym)) return sym
        val upper = t.uppercase()
        // Codes on word boundaries: "RS" inside "first" is not a currency.
        // Longest keys first to match "US$" before "$" etc.
        for (key in CODE_MAP.keys.sortedByDescending { it.length }) {
            val base = key.trimEnd('.')
            if (Regex("(?<![A-Z0-9])" + Regex.escape(base) + "(?![A-Z0-9])").containsMatchIn(upper)) {
                return CODE_MAP[key]!!
            }
        }
        return ""
    }

    /**
     * Extract a numeric price from arbitrary text. Returns null if no number is present.
     * Handles Bangla digits, thousands separators, and decimal commas.
     *
     * Amount and currency are chosen TOGETHER: the numeric token NEAREST a currency
     * mark wins ("Save 20% — now ৳899" reads 899, never 20; "Buy 2, get ৳500 off"
     * reads 500, never 2). On a tie (two tokens equally adjacent to a mark) the
     * LATER token wins — in promo text the current price follows the saving / old
     * price ("Save $10, now ৳899" reads 899). With no currency mark at all the
     * first token wins, as before. A token with an immediately attached leading
     * minus ("−৳500 off") is a discount amount, not a price, and returns null.
     * A zero or negative amount is never a price (null) — a recorded 0 would make
     * lowest-ever 0 forever and the dashboard "saved" the full first price.
     */
    fun parse(text: String): ParsedPrice? {
        val normalized = toAsciiDigits(text)
        // Pre-normalise space-separated thousands ("1 299" -> "1299"). The
        // lookarounds keep "4.5 899" as two tokens: the "5 899" candidate is
        // preceded by '.', so it is not glued into 4.5899.
        val spaced = Regex("""(?<![\d.])\d{1,3}(?: \d{3})+(?:[.,]\d+)?(?![\d.])""")
            .replace(normalized) { it.value.replace(" ", "") }
        val tokens = Regex("""\d[\d.,]*\d|\d""").findAll(spaced).toList()
        if (tokens.isEmpty()) return null
        val marks = findCurrencyMarks(spaced)
        // Nearest mark wins; ties go to the later token (see KDoc). With no
        // currency mark at all the first token wins, as before — the tie rule
        // must not apply to the no-mark case, or "4.5 899" would read 899.
        val (bestToken, bestMark) = if (marks.isEmpty()) {
            tokens.first() to null
        } else {
            var bt = tokens.first()
            var bm: CurrencyMark? = null
            var bd = Int.MAX_VALUE
            for (tok in tokens) {
                val nearest = marks.minByOrNull { gap(tok.range, it) }!!
                val dist = gap(tok.range, nearest)
                if (dist <= bd) {
                    bd = dist
                    bt = tok
                    bm = nearest
                }
            }
            bt to bm
        }
        // Attached leading minus ("−৳500", "-250"): a discount amount, not a price.
        // Only an immediately adjacent minus counts — "Total - ৳1,299" (space before
        // the mark) is a real price and parses normally.
        val anchorStart = bestMark?.index ?: bestToken.range.first
        val before = spaced.getOrNull(anchorStart - 1)
        if (before == '-' || before == '−') return null
        val tokenText = bestToken.value.trim().trim('.', ',')
        val currency = bestMark?.symbol ?: ""
        val amount = parseAmount(tokenText, currency) ?: return null
        if (amount <= 0) return null
        return ParsedPrice(amount = amount, currency = currency, rawText = text.trim())
    }

    /** Gap in characters between a token range (inclusive) and a mark; 0 when adjacent. */
    private fun gap(range: IntRange, mark: CurrencyMark): Int {
        val markEnd = mark.index + mark.length
        return when {
            markEnd <= range.first -> range.first - markEnd
            mark.index >= range.last + 1 -> mark.index - (range.last + 1)
            else -> 0
        }
    }

    /**
     * Parse a pure numeric token like "1,299.00" / "1.299,00" / "1299".
     * [currency] (the mark nearest the token, "" if none) decides the ambiguous
     * cases: a single dot with 3 trailing digits and a single comma with a
     * 2-digit tail are thousands grouping only in ৳/₹ text, decimals otherwise.
     */
    fun parseAmount(token0: String, currency: String = ""): Double? {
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
                // Malformed grouping ("12,3456", "1234,567"): never guess, reject.
                if (groups.first().length > 3 || rest.any { it.length >= 4 }) return null
                // Thousands grouping (western 1,000,000; Indian 1,00,000; "1,299") -> strip commas.
                // A single comma with a non-3-digit tail ("1,29") -> decimal comma, except
                // in ৳/₹ text where a 2-digit tail is Indian grouping ("1,00" -> 100).
                val looksThousands = groups.size >= 2 &&
                    groups.first().isNotEmpty() &&
                    rest.all { it.length == 3 } ||
                    groups.size >= 3 && rest.dropLast(1).all { it.length == 2 } && rest.last().length == 3
                val twoDigitTail = groups.size == 2 && rest.single().length == 2 &&
                    (currency == "৳" || currency == "₹")
                if (looksThousands || twoDigitTail) token.replace(",", "") else token.replace(",", ".")
            }
            hasDot -> {
                val last = token.substringAfterLast('.')
                val parts = token.split('.')
                // Multiple dots = thousands ("1.299.000").
                if (parts.size > 2) token.replace(".", "")
                // Single dot with 3 trailing digits: thousands only in ৳/₹ text
                // ("1.299" -> 1299); otherwise a decimal ("$1.500" -> 1.5, never 1500).
                else if (last.length == 3 && parts.size == 2) {
                    if (currency == "৳" || currency == "₹") token.replace(".", "") else token
                } else token
            }
            else -> token
        }
        return normalized.toDoubleOrNull()?.takeIf { !it.isNaN() && !it.isInfinite() }
    }
}
