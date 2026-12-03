package com.damdrop.app.data

import java.time.LocalDate
import androidx.room.Entity

/** One discount code from the user's own local coupons file. Never downloaded, never invented. */
@Entity(tableName = "coupons", primaryKeys = ["shop", "code"])
data class Coupon(
    val shop: String,
    val code: String,
    val title: String,
    val discountText: String?,
    val expiry: LocalDate?,
    val link: String?,
    val minSpend: String?,
    val importedAt: Long = System.currentTimeMillis(),
)

/** A shop+code the user blocked. Survives re-imports, backup restores and app updates. */
@Entity(tableName = "blocked_coupon_codes", primaryKeys = ["shop", "code"])
data class BlockedCouponCode(
    val shop: String,
    val code: String,
    val blockedAt: Long = System.currentTimeMillis(),
)

/** Import summary: imported = visible coupons for tracked shops. */
data class CouponImportResult(
    val imported: Int,
    val skipped: Int,
    val expired: Int,
    val blocked: Int,
    val hiddenNoShop: Int,
)

/**
 * Coupons from a local JSON file (feature 10). Pure Kotlin, no network, no server.
 *
 * The file is a JSON array; each entry needs `shop` and `code` (`title`, `discountText`,
 * `expiry` YYYY-MM-DD, `link`, `minSpend` optional). Rules, in order:
 * entries without shop/code are skipped (a code is never invented); duplicates
 * (same shop + code, shop lowercased / code uppercased) are kept once with the later
 * expiry (no expiry counts as the latest); blocked codes stay hidden; expired codes
 * (expiry before today) are hidden; coupons for shops with no TRACKING product are
 * stored but hidden and counted as [CouponImportResult.hiddenNoShop].
 *
 * A broken file (not JSON, not an array) throws [IllegalArgumentException] and the
 * caller must change nothing — old coupons stay untouched.
 *
 * The parser is a small hand-written JSON reader on purpose: the app's `org.json`
 * classes are Android stubs that throw in JVM unit tests, and coupons must stay
 * testable without a device.
 */
object CouponImporter {

    fun parseAndFilter(
        json: String,
        trackedShops: Set<String>,
        blocked: Set<Pair<String, String>> = emptySet(),
        today: LocalDate = LocalDate.now(),
    ): Pair<List<Coupon>, CouponImportResult> {
        val entries = CouponJsonParser.parseArray(json)
        val tracked = trackedShops.map { it.trim().lowercase() }.toSet()
        val blockedNorm = blocked.map { (shop, code) ->
            shop.trim().lowercase() to code.trim().uppercase()
        }.toSet()

        var skipped = 0
        // Dedupe shop+code, keeping the later expiry (null expiry = still running = latest).
        val deduped = linkedMapOf<Pair<String, String>, Map<String, String?>>()
        for (entry in entries) {
            val shop = entry["shop"]?.trim().orEmpty()
            val code = entry["code"]?.trim().orEmpty()
            if (shop.isBlank() || code.isBlank()) {
                skipped++
                continue
            }
            val key = shop.lowercase() to code.uppercase()
            val prev = deduped[key]
            val newExpiry = expiryOf(entry) ?: LocalDate.MAX
            val prevExpiry = prev?.let { expiryOf(it) } ?: LocalDate.MAX
            if (prev == null || newExpiry >= prevExpiry) {
                deduped[key] = entry
            }
        }

        val coupons = mutableListOf<Coupon>()
        var expired = 0
        var blockedCount = 0
        var hiddenNoShop = 0
        for ((key, entry) in deduped) {
            val (shopNorm, codeNorm) = key
            if (key in blockedNorm) {
                blockedCount++
                continue
            }
            val expiry = expiryOf(entry)
            if (expiry != null && expiry.isBefore(today)) {
                expired++
                continue
            }
            if (shopNorm !in tracked) {
                hiddenNoShop++
                continue
            }
            coupons += Coupon(
                shop = entry["shop"]!!.trim(),
                code = entry["code"]!!.trim(),
                title = entry["title"]?.trim().orEmpty(),
                discountText = entry["discountText"]?.trim()?.ifBlank { null },
                expiry = expiry,
                link = entry["link"]?.trim()?.ifBlank { null },
                minSpend = entry["minSpend"]?.trim()?.ifBlank { null },
            )
        }
        return coupons to CouponImportResult(
            imported = coupons.size,
            skipped = skipped,
            expired = expired,
            blocked = blockedCount,
            hiddenNoShop = hiddenNoShop,
        )
    }

    /** Unparseable expiry is treated as "no expiry" (still running) — never invented, never fatal. */
    private fun expiryOf(entry: Map<String, String?>): LocalDate? {
        val raw = entry["expiry"]?.trim().orEmpty()
        if (raw.isBlank()) return null
        return runCatching { LocalDate.parse(raw) }.getOrNull()
    }
}

/** Minimal JSON reader: top-level array of flat objects with scalar values. */
internal object CouponJsonParser {

    fun parseArray(text: String): List<Map<String, String?>> {
        val parser = Parser(text)
        parser.skipWs()
        if (parser.peek() != '[') throw IllegalArgumentException("Invalid JSON: expected an array")
        val result = parser.parseArray()
        parser.skipWs()
        if (!parser.atEnd()) throw IllegalArgumentException("Invalid JSON: trailing content")
        return result
    }

    private class Parser(private val text: String) {
        private var pos = 0

        fun atEnd(): Boolean = pos >= text.length
        fun peek(): Char? = text.getOrNull(pos)

        fun skipWs() {
            while (pos < text.length && text[pos].isWhitespace()) pos++
        }

        fun parseArray(): List<Map<String, String?>> {
            expect('[')
            val items = mutableListOf<Map<String, String?>>()
            skipWs()
            if (peek() == ']') {
                pos++
                return items
            }
            while (true) {
                skipWs()
                items += parseObject()
                skipWs()
                when (peek()) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return items
                    }
                    else -> throw IllegalArgumentException("Invalid JSON: expected ',' or ']' in array")
                }
            }
        }

        fun parseObject(): Map<String, String?> {
            expect('{')
            val map = linkedMapOf<String, String?>()
            skipWs()
            if (peek() == '}') {
                pos++
                return map
            }
            while (true) {
                skipWs()
                val key = parseString()
                skipWs()
                expect(':')
                skipWs()
                map[key] = parseValue()
                skipWs()
                when (peek()) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> throw IllegalArgumentException("Invalid JSON: expected ',' or '}' in object")
                }
            }
        }

        fun parseValue(): String? {
            return when (peek()) {
                '"' -> parseString()
                'n' -> {
                    expectLiteral("null")
                    null
                }
                't' -> {
                    expectLiteral("true")
                    "true"
                }
                'f' -> {
                    expectLiteral("false")
                    "false"
                }
                '{', '[' -> throw IllegalArgumentException("Invalid JSON: nested values not supported in coupons")
                else -> parseNumber()
            }
        }

        private fun parseNumber(): String {
            val start = pos
            while (pos < text.length && (text[pos].isDigit() || text[pos] in "+-.eE")) pos++
            if (pos == start) throw IllegalArgumentException("Invalid JSON: bad value at $pos")
            return text.substring(start, pos)
        }

        fun parseString(): String {
            expect('"')
            val out = StringBuilder()
            while (true) {
                val c = text.getOrNull(pos) ?: throw IllegalArgumentException("Invalid JSON: unterminated string")
                pos++
                when (c) {
                    '"' -> return out.toString()
                    '\\' -> {
                        val esc = text.getOrNull(pos) ?: throw IllegalArgumentException("Invalid JSON: bad escape")
                        pos++
                        when (esc) {
                            '"', '\\', '/' -> out.append(esc)
                            'b' -> out.append('\b')
                            'f' -> out.append('\u000C')
                            'n' -> out.append('\n')
                            'r' -> out.append('\r')
                            't' -> out.append('\t')
                            'u' -> {
                                val hex = text.substring(pos, minOf(pos + 4, text.length))
                                if (hex.length != 4) throw IllegalArgumentException("Invalid JSON: bad \\u escape")
                                out.append(hex.toIntOrNull(16)?.toChar()
                                    ?: throw IllegalArgumentException("Invalid JSON: bad \\u escape"))
                                pos += 4
                            }
                            else -> throw IllegalArgumentException("Invalid JSON: bad escape '\\$esc'")
                        }
                    }
                    else -> out.append(c)
                }
            }
        }

        private fun expect(ch: Char) {
            skipWs()
            if (text.getOrNull(pos) != ch) throw IllegalArgumentException("Invalid JSON: expected '$ch'")
            pos++
        }

        private fun expectLiteral(literal: String) {
            if (!text.startsWith(literal, pos)) throw IllegalArgumentException("Invalid JSON: bad literal")
            pos += literal.length
        }
    }
}
