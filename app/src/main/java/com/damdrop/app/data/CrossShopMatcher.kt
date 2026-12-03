package com.damdrop.app.data

import java.util.Locale
import kotlin.math.max

/**
 * On-device auto cross-shop matching. Pure Kotlin, hand-written fuzzy
 * match — no library, no network. A candidate is a match only when ALL
 * three checks pass; otherwise it is dropped silently, never shown as a
 * guess. Results are never stored — the caller shows them for confirmation
 * and only a confirmed row becomes an Offer.
 *
 * 1. Title similarity ≥ 0.85 (token overlap + Jaro-Winkler, combined
 *    50/50, OR canonical-token F1 — the spellings "8/128GB" and
 *    "8GB, 128GB" fold to the same tokens) AND the brand token and every
 *    main model token of the tracked title are present in the candidate title,
 *    AND every key token of the candidate title is present in the tracked
 *    title (audit #9 E9: "Galaxy Watch 6 Classic" is a different model
 *    from "Galaxy Watch 6", not a match for it).
 * 2. Variant agreement: storage / RAM / colour / size stated on both sides
 *    must agree; a variant stated on one side only needs similarity ≥ 0.90.
 *    Colours compare as phrases/sets ("Midnight Black" ≡ "Black", E11).
 * 3. Price plausible: same currency only (never compare ৳ with $) and the
 *    candidate price within 50–200% of the tracked price.
 */
object CrossShopMatcher {

    enum class Confidence { STRONG, POSSIBLE }

    /**
     * A candidate found on another shop. [similarity] and [confidence]
     * are outputs: callers pass candidates with any placeholder values
     * and [match] returns copies with the computed ones.
     */
    data class Candidate(
        val title: String,
        val shop: String,
        val url: String,
        val price: Double,
        val currency: String,
        val similarity: Double = 0.0,
        val confidence: Confidence = Confidence.POSSIBLE,
    )

    private const val MIN_SIMILARITY = 0.85
    private const val ONE_SIDED_VARIANT_MIN_SIMILARITY = 0.90
    private const val STRONG_MIN_SIMILARITY = 0.90
    private const val MIN_PRICE_FACTOR = 0.5
    private const val MAX_PRICE_FACTOR = 2.0

    /** Words that carry no product identity; excluded from key tokens. */
    private val GENERIC_TOKENS = setOf(
        "5g", "4g", "3g", "gb", "ram", "rom", "phone", "smartphone", "mobile",
        "original", "official", "new", "inch", "inches",
    )

    private val COLOURS = setOf(
        "black", "white", "blue", "red", "green", "gold", "silver", "purple",
        "pink", "grey", "gray", "brown", "orange", "titanium", "midnight",
        "starlight", "navy", "beige", "yellow",
    )

    private val APPAREL_WORDS = setOf(
        "shirt", "tshirt", "t-shirt", "dress", "jacket", "pant", "pants",
        "shoe", "shoes", "kurta", "saree", "hoodie", "sweater", "jeans",
    )

    private val CLOTHING_SIZES = setOf("xs", "s", "m", "l", "xl", "xxl", "xxxl")

    /** Brand spellings that mean the same brand (Xiaomi sells as Redmi/Mi). */
    private val BRAND_ALIASES = setOf(setOf("xiaomi", "redmi", "mi"))
    private val ALIAS_TOKENS = BRAND_ALIASES.flatten().toSet()

    /** Lowercase, strip punctuation, collapse spaces. */
    fun normalize(title: String): String =
        title.lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9\\u0980-\\u09ff ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun tokens(title: String): List<String> =
        normalize(title).split(" ").filter { it.isNotBlank() }

    /** Jaro-Winkler similarity, 0.0–1.0. Pure and unit-testable. */
    fun jaroWinkler(s1: String, s2: String): Double {
        if (s1 == s2) return 1.0
        if (s1.isEmpty() || s2.isEmpty()) return 0.0
        val jaro = jaro(s1, s2)
        var prefix = 0
        while (prefix < minOf(4, minOf(s1.length, s2.length)) &&
            s1[prefix] == s2[prefix]
        ) {
            prefix++
        }
        return (jaro + prefix * 0.1 * (1.0 - jaro)).coerceIn(0.0, 1.0)
    }

    private fun jaro(s1: String, s2: String): Double {
        val matchDistance = max(0, max(s1.length, s2.length) / 2 - 1)
        val s1Matches = BooleanArray(s1.length)
        val s2Matches = BooleanArray(s2.length)
        var matches = 0
        for (i in s1.indices) {
            val start = maxOf(0, i - matchDistance)
            val end = minOf(i + matchDistance + 1, s2.length)
            for (j in start until end) {
                if (!s2Matches[j] && s1[i] == s2[j]) {
                    s1Matches[i] = true
                    s2Matches[j] = true
                    matches++
                    break
                }
            }
        }
        if (matches == 0) return 0.0
        var transpositions = 0
        var k = 0
        for (i in s1.indices) {
            if (!s1Matches[i]) continue
            while (!s2Matches[k]) k++
            if (s1[i] != s2[k]) transpositions++
            k++
        }
        val m = matches.toDouble()
        return (m / s1.length + m / s2.length + (m - transpositions / 2.0) / m) / 3.0
    }

    private data class Variants(
        val ramGb: Int?,
        val storageGb: Int?,
        /** All colour words in the title ("Midnight Black" -> {midnight, black}, E11). */
        val colours: Set<String>,
        val screenInch: Double?,
        val clothingSize: String?,
        /** Tokens consumed by a variant (e.g. "8" and "128gb" from "8/128GB"). */
        val variantTokens: Set<String>,
    )

    private fun extractVariants(title: String): Variants {
        val norm = normalize(title)
        val rawLower = title.lowercase(Locale.ROOT)
        val toks = norm.split(" ").filter { it.isNotBlank() }
        val variantTokens = mutableSetOf<String>()

        var ramGb: Int? = null
        var storageGb: Int? = null
        // "8/128gb" form: first is RAM, second is storage.
        val slash = Regex("(\\d+)\\s*/\\s*(\\d+)\\s*gb").find(rawLower)
        if (slash != null) {
            ramGb = slash.groupValues[1].toIntOrNull()
            storageGb = slash.groupValues[2].toIntOrNull()
            variantTokens += slash.groupValues[1]
            variantTokens += slash.groupValues[2] + "gb"
        }
        val ramMatch = Regex("(\\d+)\\s*gb\\s*ram").find(norm)
        if (ramMatch != null) {
            ramGb = ramMatch.groupValues[1].toIntOrNull()
            variantTokens += ramMatch.groupValues[1] + "gb"
        }
        val storageMatch = Regex("(\\d+)\\s*gb\\s*(storage|rom)").find(norm)
        if (storageMatch != null) {
            storageGb = storageMatch.groupValues[1].toIntOrNull()
            variantTokens += storageMatch.groupValues[1] + "gb"
        }
        if (slash == null) {
            // Bare "128GB" / "8GB": >= 64 GB is storage, below is RAM.
            for (m in Regex("(\\d+)\\s*gb").findAll(norm)) {
                val value = m.groupValues[1].toIntOrNull() ?: continue
                variantTokens += m.groupValues[1] + "gb"
                if (value >= 64 && storageGb == null) storageGb = value
                if (value < 64 && ramGb == null) ramGb = value
            }
        }
        val tbMatch = Regex("(\\d+)\\s*tb").find(norm)
        if (tbMatch != null) {
            // E24: a TB drive must not overwrite a GB drive ("512GB SSD + 1TB HDD"
            // keeps 512 GB of storage); TB only fills an empty storage slot.
            if (storageGb == null) {
                storageGb = (tbMatch.groupValues[1].toIntOrNull() ?: 0) * 1024
            }
            variantTokens += tbMatch.groupValues[1] + "tb"
        }

        // E11: colours are a *phrase*, not one token — "Midnight Black" is one
        // colour, and "Black" alone is the same colour, not a different one.
        val colours = toks.filter { it in COLOURS }.toSet()
        if (colours.isNotEmpty()) variantTokens += colours
        // E10: the screen-size regex runs on the RAW title (lowercased), because
        // normalize() strips the decimal point ("6.5 inch" -> "6 5 inch") and the
        // old regex then read 5.0". A decimal number is also a variant token even
        // without the word "inch" ("6.5" alone is still a screen size, never a
        // model token) — this is what keeps the E9 reverse check from rejecting
        // "6.5 inch" vs "6.5".
        val screenMatch = Regex("(\\d+(\\.\\d+)?)[\\s-]*(inch|inches)").find(rawLower)
        val screenInch = screenMatch?.groupValues?.get(1)?.toDoubleOrNull()
        if (screenMatch != null) {
            variantTokens += screenMatch.groupValues[1].split(".")
        }
        for (decimal in Regex("\\d+\\.\\d+").findAll(rawLower)) {
            variantTokens += decimal.value.split(".")
        }
        val clothingSize =
            if (toks.any { it in APPAREL_WORDS }) toks.firstOrNull { it in CLOTHING_SIZES } else null
        if (clothingSize != null) variantTokens += clothingSize

        return Variants(ramGb, storageGb, colours, screenInch, clothingSize, variantTokens)
    }

    /** Token F1 (Dice) on two token sets: 2*|A∩B| / (|A|+|B|). */
    private fun tokenF1(a: Set<String>, b: Set<String>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        return 2.0 * a.intersect(b).size / (a.size + b.size)
    }

    /**
     * Canonical tokens: brand aliases fold to "brand"; RAM/storage spellings
     * fold to "ram<N>" / "storage<N>" so "8/128GB" and "8GB, 128GB" compare
     * equal; other tokens (model numbers, "5g", colours) pass through.
     */
    private fun canonicalTokens(title: String): Set<String> {
        val variants = extractVariants(title)
        return tokens(title).map { token ->
            when {
                token in ALIAS_TOKENS -> "brand"
                else -> {
                    val sized = Regex("""^(\d+(?:\.\d+)?)(gb|tb)$""").matchEntire(token)
                    val gbValue = when {
                        sized != null -> {
                            val value = sized.groupValues[1].toDoubleOrNull() ?: 0.0
                            if (sized.groupValues[2] == "tb") value * 1024.0 else value
                        }
                        token.toDoubleOrNull() != null -> token.toDoubleOrNull()
                        else -> null
                    }
                    val intValue = gbValue?.toInt()
                    when {
                        intValue != null && intValue == variants.ramGb -> "ram${variants.ramGb}"
                        intValue != null && intValue == variants.storageGb -> "storage${variants.storageGb}"
                        else -> token
                    }
                }
            }
        }.toSet()
    }

    /** Content tokens: everything except variants and generic words. */
    private fun keyTokens(title: String): List<String> {
        val variantTokens = extractVariants(title).variantTokens
        return tokens(title).filter { token ->
            token !in GENERIC_TOKENS &&
                token !in COLOURS &&
                token !in CLOTHING_SIZES &&
                token !in variantTokens
        }
    }

    /** Brand-alias tokens fold to one "brand" token for the reverse model check (E9). */
    private fun foldAlias(token: String): String = if (token in ALIAS_TOKENS) "brand" else token

    /** BDT/Tk/৳ → ৳, USD/$ → $, INR/Rs/₹ → ₹; anything else lowercased. */
    fun normalizeCurrency(currency: String): String = when (currency.trim().lowercase()) {
        "bdt", "tk", "taka", "৳" -> "৳"
        "usd", "us\$", "\$" -> "\$"
        "inr", "rs", "rs.", "₹" -> "₹"
        "eur", "€" -> "€"
        "gbp", "£" -> "£"
        else -> currency.trim().lowercase()
    }

    /**
     * The candidates that pass all three checks, best first, with
     * [Candidate.similarity] and [Candidate.confidence] filled in.
     */
    fun match(
        trackedTitle: String,
        trackedPrice: Double,
        currency: String,
        candidates: List<Candidate>,
    ): List<Candidate> {
        if (trackedPrice <= 0.0) return emptyList()
        val trackedTokens = tokens(trackedTitle)
        val trackedKeys = keyTokens(trackedTitle)
        val trackedVariants = extractVariants(trackedTitle)
        val wantedCurrency = normalizeCurrency(currency)
        val normalizedTracked = normalize(trackedTitle)

        val passed = mutableListOf<Candidate>()
        for (candidate in candidates) {
            if (candidate.price <= 0.0) continue
            // Check 3 — price: same currency, 50–200% of the tracked price.
            if (normalizeCurrency(candidate.currency) != wantedCurrency) continue
            if (candidate.price < trackedPrice * MIN_PRICE_FACTOR ||
                candidate.price > trackedPrice * MAX_PRICE_FACTOR
            ) {
                continue
            }

            // Check 1 — similarity.
            val candidateTokens = tokens(candidate.title)
            val intersection = trackedTokens.intersect(candidateTokens.toSet()).size
            val union = trackedTokens.union(candidateTokens.toSet()).size
            val jaccard = if (union == 0) 0.0 else intersection.toDouble() / union
            val blend = 0.5 * jaccard + 0.5 * jaroWinkler(normalizedTracked, normalize(candidate.title))
            // FIX (tests agent, 3 Dec 2026): the 50/50 blend alone scores the
            // contract's must-match case (a) — "Redmi Note 14 Pro 5G 8/128GB"
            // vs "Xiaomi Redmi Note 14 Pro 5G (8GB, 128GB)" — at 0.71 and
            // rejects it, because the titles differ in brand prefix and in
            // variant spelling. The canonical-token F1 folds both differences
            // away and scores it 1.0, so it must also count.
            val similarity = maxOf(
                blend,
                tokenF1(canonicalTokens(trackedTitle), canonicalTokens(candidate.title)),
            )
            if (similarity < MIN_SIMILARITY) continue

            // Check 1b — brand token + every main model token must be present.
            if (trackedKeys.isNotEmpty()) {
                val brand = trackedKeys.first()
                val modelTokens = trackedKeys.drop(1)
                // FIX (tests agent, 3 Dec 2026): brand aliases count — a tracked
                // "Xiaomi Redmi ..." and a candidate "Redmi ..." are the same brand.
                val brandOk = brand in candidateTokens ||
                    BRAND_ALIASES.any { group -> brand in group && group.any { it in candidateTokens } }
                if (!brandOk) continue
                if (modelTokens.any { it !in candidateTokens }) continue
                // E9 (audit #9): the reverse direction too — every candidate key
                // token (alias-folded, so "Xiaomi" folds to the same "brand" as
                // tracked "Redmi") must be present in the tracked title, or the
                // candidate is a *different model* ("Galaxy Watch 6 Classic",
                // "Redmi Note 14 Pro Max") that merely contains the tracked one.
                val candidateKeys = keyTokens(candidate.title)
                val trackedKeySet = trackedKeys.map(::foldAlias).toSet()
                if (candidateKeys.any { foldAlias(it) !in trackedKeySet }) continue
            } else if (similarity < ONE_SIDED_VARIANT_MIN_SIMILARITY) {
                // No key tokens to check: demand the higher bar.
                continue
            }

            // Check 2 — variants must agree; one-sided needs ≥ 0.90.
            val candidateVariants = extractVariants(candidate.title)
            // E11: colours agree when one side's set contains the other's
            // ("Midnight Black" vs "Black"); they differ only when neither
            // contains the other ("Black" vs "Blue").
            val colourDiffers =
                trackedVariants.colours.isNotEmpty() && candidateVariants.colours.isNotEmpty() &&
                    !trackedVariants.colours.containsAll(candidateVariants.colours) &&
                    !candidateVariants.colours.containsAll(trackedVariants.colours)
            val variantDiffers =
                (trackedVariants.ramGb != null && candidateVariants.ramGb != null &&
                    trackedVariants.ramGb != candidateVariants.ramGb) ||
                    (trackedVariants.storageGb != null && candidateVariants.storageGb != null &&
                        trackedVariants.storageGb != candidateVariants.storageGb) ||
                    colourDiffers ||
                    (trackedVariants.screenInch != null && candidateVariants.screenInch != null &&
                        trackedVariants.screenInch != candidateVariants.screenInch) ||
                    (trackedVariants.clothingSize != null && candidateVariants.clothingSize != null &&
                        trackedVariants.clothingSize != candidateVariants.clothingSize)
            if (variantDiffers) continue
            val oneSidedVariant =
                (trackedVariants.ramGb == null) != (candidateVariants.ramGb == null) ||
                    (trackedVariants.storageGb == null) != (candidateVariants.storageGb == null) ||
                    (trackedVariants.colours.isEmpty()) != (candidateVariants.colours.isEmpty()) ||
                    (trackedVariants.screenInch == null) != (candidateVariants.screenInch == null) ||
                    (trackedVariants.clothingSize == null) != (candidateVariants.clothingSize == null)
            if (oneSidedVariant && similarity < ONE_SIDED_VARIANT_MIN_SIMILARITY) continue

            passed += candidate.copy(
                similarity = similarity,
                confidence = if (similarity >= STRONG_MIN_SIMILARITY) {
                    Confidence.STRONG
                } else {
                    Confidence.POSSIBLE
                },
            )
        }
        return passed.sortedByDescending { it.similarity }
    }
}
