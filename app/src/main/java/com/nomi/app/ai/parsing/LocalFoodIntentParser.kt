package com.nomi.app.ai.parsing

import com.nomi.app.ai.model.ParsedFoodIntent
import com.nomi.app.ai.model.ParsedFoodItem
import java.util.Locale
import com.nomi.app.ai.validation.UserQuantityResolver

/**
 * Fast on-device parser for unambiguous single- and multi-item meal descriptions.
 *
 * Avoids spending an AI interpretation round trip on clear entries such as `apple`, `250 g Skyr`,
 * `250 ml 1,5% Milch`, or `200 g Reis mit 150 g Hähnchenbrust`. Anything encoding a package
 * fraction, brand preposition, saved meal, or unquantified compound dish returns null and
 * continues through the configured interpretation provider.
 */
object LocalFoodIntentParser {
    private const val MAX_INPUT_LENGTH = 240

    /** Allows fat/cocoa percentages like `1,5%` or `85%` inside a food name (e.g. `250 ml 1,5% Milch`). */
    private val foodNameSegment =
        """(?:[\p{L}][\p{L}'’.-]*|\d+(?:[.,]\d+)?%)(?:\s+(?:[\p{L}][\p{L}'’.-]*|\d+(?:[.,]\d+)?%)){0,5}"""

    private val explicitAmountFood = Regex(
        """(?iu)^(\d+(?:[.,]\d+)?)\s*""" +
            """(mg|milligrams?|milligramm|kg|kilograms?|kilogramm|g|grams?|gramm|""" +
            """ml|milliliters?|millilitres?|cl|dl|deciliters?|decilitres?|deziliter|l|liters?|litres?|""" +
            """essl(?:\u00f6|oe|o)ffel|el|tbsp|tbs|tablespoons?|""" +
            """teel(?:\u00f6|oe|o)ffel|tl|tsp|teaspoons?|""" +
            """l(?:\u00f6|oe|o)ffel|spoons?)\s+""" +
            """($foodNameSegment)$""",
    )

    // One named food with a trailing measure. Mixed lists require the interpretation
    // provider because quantity reconciliation normally binds amounts to the following food.
    private val trailingMeasure = Regex(
        """(?iu)^($foodNameSegment)[ \t]+(\d+(?:[.,]\d+)?)\s*(mg|kg|g|ml|cl|dl|l|oz|lbs?)$""",
    )
    private val ambiguousBeforeMeasure = setOf(
        "of", "quarter", "third", "halb", "viertel", "drittel", "pro", "per", "je",
        "or", "oder", "without", "ohne", "minus", "each", "à", "ca", "ca.", "about",
        "et", "avec", "und", "y", "con", "e", "en", "met", "com", "dhe", "och", "ve",
    )

    private val articles = setOf(
        "a", "an", "the",
        "ein", "eine", "einen", "einem", "einer", "eines", "der", "die", "das",
    )
    private val unsafeCharacters = Regex("[,;\\n\\r%+&/\\d]")
    private val providerRequiredWords = setOf(
        "meal", "breakfast", "lunch", "dinner", "snack",
        "essen", "fruehstueck", "frühstück", "mittagessen", "abendessen",
        "package", "pack", "bag", "can", "serving", "portion",
        "packung", "tuete", "tüte", "beutel", "dose",
        "and", "plus", "with", "from", "by", "my", "usual",
        "und", "mit", "von", "bei", "mein", "meine", "meinen", "ueblich", "üblich",
    )
    private val singleFoodToken = Regex("^[\\p{L}][\\p{L}'’.-]*$")

    fun parseOrNull(rawText: String): ParsedFoodIntent? {
        val text = rawText.trim().replace(Regex("[ \\t]+"), " ")
        if (text.isBlank() || text.length > MAX_INPUT_LENGTH) return null

        parseExplicitAmount(text)?.let { return it }
        trailingMeasure.matchEntire(text)?.let { match ->
            val (food, amount, unit) = match.destructured
            val words = food.lowercase(Locale.ROOT).split(' ')
            if (food.first().isLetter() && '\n' !in food && '\r' !in food &&
                words.none { it in articles || it in listLeadingQuantifiers || it in ambiguousBeforeMeasure ||
                    it in providerRequiredWords }
            ) {
                // Use the same ounce/pound conversion and metadata as a leading amount.
                val leading = "$amount $unit $food"
                return (parseExplicitAmount(leading) ?: UserQuantityResolver.parseCountIntentOrNull(leading))
                    ?.copy(originalText = text)
            }
        }
        UserQuantityResolver.parseCountIntentOrNull(text)?.let { return it }
        parseAmountList(text)?.let { return it }
        if (unsafeCharacters.containsMatchIn(text)) return null

        val tokens = text.split(' ')
        if (tokens.any { it.lowercase(Locale.ROOT) in providerRequiredWords }) return null
        val articleCount = tokens.takeWhile { it.lowercase(Locale.ROOT) in articles }.size
        val foodTokens = tokens.drop(articleCount)
        if (foodTokens.size != 1 || !singleFoodToken.matches(foodTokens.single())) return null

        return ParsedFoodIntent(
            originalText = text,
            items = listOf(
                ParsedFoodItem(
                    name = foodTokens.single(),
                    // "ein Duplo" is an explicit count, even though it contains no metric unit.
                    // Keeping that fact locally saves the interpretation-model round trip while
                    // web research remains responsible for finding the product's grams per piece.
                    quantity = 1.0.takeIf { articleCount > 0 },
                    unit = "piece".takeIf { articleCount > 0 },
                ),
            ),
        )
    }

    /**
     * Skips a full interpretation-provider round trip for an unambiguous amount + unit + food.
     * Nutrition research still runs, and UserQuantityResolver remains authoritative for the
     * decimal comma and unit conversion.
     */
    private fun parseExplicitAmount(text: String): ParsedFoodIntent? {
        val match = explicitAmountFood.matchEntire(text) ?: return null
        val foodName = match.groupValues[3].trim()
        val foodTokens = foodName.split(' ')
        if (foodTokens.none { it.any(Char::isLetter) }) return null
        if (foodTokens.any { it.lowercase(Locale.ROOT) in providerRequiredWords }) return null

        return ParsedFoodIntent(
            originalText = text,
            items = listOf(
                ParsedFoodItem(
                    name = foodName,
                    quantity = match.groupValues[1].replace(',', '.').toDouble(),
                    unit = match.groupValues[2],
                    assumptions = listOfNotNull(
                        "Unqualified German Löffel was interpreted as an Esslöffel (15 ml)."
                            .takeIf { match.groupValues[2].isGenericSpoon() },
                    ),
                ),
            ),
        )
    }

    /**
     * A plain list in which every entry opens with its own explicit amount or count — such as
     * `2 Eier, 100 g Haferflocken und 1 Banane` or `200 g Reis mit 150 g Hähnchenbrust` — needs
     * no model to take apart.
     *
     * Requiring every segment to start with an explicit quantity keeps dishes like "Fish and Chips"
     * or "100 g Nudeln mit Sauce, 1 Apfel" safely routed to the interpretation provider.
     */
    private fun parseAmountList(text: String): ParsedFoodIntent? {
        val segments = text.split(listSeparator).map(String::trim).filter(String::isNotEmpty)
        if (segments.size < 2 || segments.any { !startsWithExplicitAmount(it) }) return null
        val items = segments.map { segment ->
            (parseExplicitAmount(segment) ?: UserQuantityResolver.parseCountIntentOrNull(segment))
                ?.items?.singleOrNull() ?: return null
        }
        return ParsedFoodIntent(originalText = text, items = items)
    }

    private fun startsWithExplicitAmount(segment: String): Boolean {
        val firstChar = segment.firstOrNull() ?: return false
        if (firstChar in '0'..'9' || firstChar == '½') return true
        val firstWord = segment.substringBefore(' ').lowercase(Locale.ROOT)
        return firstWord in listLeadingQuantifiers && segment.contains(' ')
    }

    private val listLeadingQuantifiers = setOf(
        "one", "two", "three", "four", "five", "six", "half", "a", "an",
        "ein", "eine", "einen", "zwei", "drei", "vier", "fünf", "fuenf", "sechs",
        "halb", "halbe", "halben", "halber", "halbes",
    )

    /**
     * A comma between two digits is a decimal comma and never separates foods.
     * `mit`/`with` only acts as a separator when immediately followed by a new amount, so
     * "Nudeln mit Sauce" stays intact and routes to the interpretation provider.
     */
    private val listSeparator = Regex(
        """(?iu)\s*(?:(?<!\d),|,(?!\d)|;|\+|\r?\n)\s*|\s+(?:und|and|plus)\s+|\s+(?:mit|with)\s+(?=\d|½|(?:one|two|three|four|five|six|half|ein(?:e[n]?)?|zwei|drei|vier|f(?:ü|ue)nf|sechs)\b)""",
    )

    private fun String.isGenericSpoon(): Boolean = lowercase(Locale.ROOT)
        .replace('\u00f6', 'o')
        .replace("oe", "o") in setOf("loffel", "spoon", "spoons")
}
