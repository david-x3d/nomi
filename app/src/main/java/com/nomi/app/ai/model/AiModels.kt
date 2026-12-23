package com.nomi.app.ai.model

import kotlinx.serialization.Serializable

@Serializable
enum class AiProviderKind {
    PERPLEXITY,
    OPEN_ROUTER,
    OPEN_AI,
    /** One Exa retrieval request followed by one native Gemini structured extraction request. */
    EXA_GEMINI,
    /**
     * The same Exa retrieval, read by an OpenRouter model instead of Gemini. It runs on the
     * OpenRouter key the other OpenRouter tasks use, under a fixed price ceiling per token.
     */
    EXA_OPEN_ROUTER,
    /**
     * One Exa retrieval request followed by one direct OpenAI structured extraction request
     * (e.g. gpt-6-luna), sharing the OpenAI API key with other OpenAI tasks.
     */
    EXA_OPEN_AI,
    /**
     * Google Gemini on its own, for the tasks that read text or a photo and search nothing.
     * It runs on the same Google key as [EXA_GEMINI], so the pair needs two keys, not three.
     */
    GEMINI,
    CUSTOM_OPEN_AI_COMPATIBLE,
}

@Serializable
data class AiProviderConfig(
    val kind: AiProviderKind,
    val endpoint: String,
    val model: String,
    val temperature: Double = 0.1,
    /** `null` lets the request run as long as the provider needs, with no client-side limit. */
    val timeoutMillis: Long? = 45_000,
    val extraHeaders: Map<String, String> = emptyMap(),
    /** OpenRouter only: provider slugs to try first; the others stay available as fallbacks. */
    val openRouterProviderOrder: List<String> = emptyList(),
    /** How much the model may think first. [AiReasoningEffort.DEFAULT] sends nothing of its own. */
    val reasoningEffort: AiReasoningEffort = AiReasoningEffort.DEFAULT,
)

/**
 * The reasoning setting each AI task carries.
 *
 * [DEFAULT] leaves the request as Nomi would send it anyway, so nothing changes for a model that
 * rejects the parameter. Every other level is passed on in the provider's own vocabulary.
 */
@Serializable
enum class AiReasoningEffort(val wireValue: String?) {
    DEFAULT(null),
    OFF("none"),
    LOW("low"),
    MEDIUM("medium"),
    HIGH("high"),
    ;

    companion object {
        fun fromStored(value: String?): AiReasoningEffort =
            entries.firstOrNull { it.name.equals(value?.trim(), ignoreCase = true) } ?: DEFAULT
    }
}

/** Holds a credential without putting it in generated data-class toString/copy output. */
class AiRuntimeCredential private constructor(private val value: String) {
    fun revealForRequest(): String = value

    override fun toString(): String = "AiRuntimeCredential(••••••••)"

    companion object {
        fun from(value: String): AiRuntimeCredential {
            val normalized = value.trim()
            require(normalized.isNotBlank()) { "An API key is required" }
            return AiRuntimeCredential(normalized)
        }
    }
}

@Serializable
data class ParsedFoodIntent(
    val originalText: String,
    val language: String? = null,
    val mealReference: String? = null,
    val items: List<ParsedFoodItem>,
)

@Serializable
data class ParsedFoodItem(
    val name: String,
    val brand: String? = null,
    val quantity: Double? = null,
    val unit: String? = null,
    /** Legacy storage name for the optional resolved total mass; never the user quantity. */
    val gramsEquivalent: Double? = null,
    val resolvedVolumeMl: Double? = null,
    val preparation: String? = null,
    val assumptions: List<String> = emptyList(),
    /** Deterministic user/local quantity decision. Provider JSON is never trusted for this. */
    val quantityResolution: QuantityResolutionMetadata? = null,
) {
    val userQuantity get() = quantityResolution?.userQuantity ?: quantity
    val userUnit get() = quantityResolution?.userUnit ?: unit?.let(QuantityUnits::normalize)
    val normalizedUnit get() = unit?.let(QuantityUnits::normalize)
    val resolvedWeightGrams get() = gramsEquivalent
}

@Serializable
data class FoodAnalysis(
    val items: List<AnalyzedFoodItem>,
    val overallConfidence: Double? = null,
)

@Serializable
enum class NutritionVerificationStatus {
    VERIFIED,
    ESTIMATED,
    UNKNOWN,
}

/** Machine-readable basis for provider nutrition values; the logged amount is always separate. */
@Serializable
enum class ResearchNutritionBasis {
    PER_100_G,
    PER_100_ML,
    SOURCE_SERVING,
}

@Serializable
data class AnalyzedFoodItem(
    val name: String,
    val brand: String? = null,
    val quantity: Double,
    val unit: String,
    /** Legacy storage name for the optional resolved total mass; never the user quantity. */
    val gramsEquivalent: Double? = null,
    val resolvedVolumeMl: Double? = null,
    val calories: Double,
    val proteinGrams: Double,
    val carbohydrateGrams: Double,
    val fatGrams: Double,
    /** A short user-facing summary of the main calorie drivers, not hidden chain-of-thought. */
    val calorieExplanation: String? = null,
    val fiberGrams: Double? = null,
    /**
     * Micronutrients stay nullable all the way through: a source that does not print sugar is
     * telling us it is unknown, which is a different fact from zero and must not be summed as
     * though the food contained none.
     */
    val sugarGrams: Double? = null,
    val saturatedFatGrams: Double? = null,
    val sodiumMilligrams: Double? = null,
    val sourceName: String? = null,
    val sourceUrl: String? = null,
    /** Additional provider-cited pages used to cross-check this item's nutrition. */
    val supportingSourceUrls: List<String> = emptyList(),
    /** The amount whose nutrition is reported by the cited source, before app-side scaling. */
    val sourceServingQuantity: Double? = null,
    val sourceServingUnit: String? = null,
    val sourceServingGramsEquivalent: Double? = null,
    /** Explicit provider contract; legacy cached/provider responses may leave this null. */
    val nutritionBasis: ResearchNutritionBasis? = null,
    /** Exact source text naming the basis, e.g. "Nährwerte pro 100 g". */
    val sourceBasisText: String? = null,
    /** Exact product text returned by the cited source, never a guessed substitute. */
    val sourceProductName: String? = null,
    /** Cited host reported by the provider; Nomi verifies it against [sourceUrl]. */
    val sourceDomain: String? = null,
    /** VERIFIED is allowed only after Nomi's product/source integrity checks pass. */
    val verificationStatus: NutritionVerificationStatus = NutritionVerificationStatus.UNKNOWN,
    val sourceCountry: String? = null,
    val isEstimate: Boolean,
    /**
     * Half-width of the plausible range around these values, in percent. "500 to 700 kcal" for a
     * 600 kcal answer is 17. Only meaningful while [isEstimate] is true, and only used to decide
     * where inside that range the user's calorie bias setting lands.
     */
    val uncertaintyPercent: Double? = null,
    /** Optional retail pack declared by the source; never used as the logged amount. */
    val sourcePackageQuantity: Double? = null,
    val sourcePackageUnit: String? = null,
    val confidence: Double? = null,
    val assumptions: List<String> = emptyList(),
    /** Set only by Nomi's deterministic normalizer. AI output cannot bypass save validation. */
    val servingValidation: ServingSizeValidation? = null,
    val requiresServingValidation: Boolean = false,
    /** Copied from the reconciled parsed intent, never accepted from provider output. */
    val quantityResolution: QuantityResolutionMetadata? = null,
    /** Product data for ONE unit named by sourceUnit, independent of the nutrition-table basis. */
    val sourceUnit: String? = null,
    val sourceUnitWeightGrams: Double? = null,
    val sourceUnitVolumeMl: Double? = null,
    /** Evidence URL/description for the conversion; estimates are explicitly labelled. */
    val resolutionSource: String? = null,
) {
    val userQuantity get() = quantityResolution?.userQuantity ?: quantity
    val userUnit get() = quantityResolution?.userUnit ?: QuantityUnits.normalize(unit)
    val normalizedUnit get() = QuantityUnits.normalize(unit)
    val resolvedWeightGrams get() = gramsEquivalent
    val isEstimated get() = isEstimate
}

@Serializable
data class ServingSizeValidation(
    val dimension: String,
    val sourceQuantity: Double,
    val sourceUnit: String,
    val sourceBaseAmount: Double,
    val loggedQuantity: Double,
    val loggedUnit: String,
    val loggedBaseAmount: Double,
    val scaleFactor: Double,
    val caloriesPer100: Double,
    val proteinGramsPer100: Double,
    val carbohydrateGramsPer100: Double,
    val fatGramsPer100: Double,
    val fiberGramsPer100: Double? = null,
    val sugarGramsPer100: Double? = null,
    val saturatedFatGramsPer100: Double? = null,
    val sodiumMilligramsPer100: Double? = null,
)

@Serializable
enum class QuantityOrigin {
    USER_EXPLICIT,
    /** Explicit serving text read from a menu and resolved by app-side Kotlin logic. */
    MENU_EXPLICIT,
    GERMAN_LOCAL_DEFAULT,
    SOURCE_OR_INFERRED,
}

@Serializable
enum class QuantitySemantic {
    DIRECT_AMOUNT,
    PACKAGE_PERCENT,
    PACKAGE_FRACTION,
    LOCAL_CAN_DEFAULT,
}

/**
 * Structured quantity metadata for precise arithmetic and humane presentation.
 *
 * [canonicalQuantity] is the amount nutrition must be calculated for. Package semantics are
 * retained separately so the UI can say `⅔ bag · ≈133 g`, never `0.7 bag`.
 */
@Serializable
data class QuantityResolutionMetadata(
    val origin: QuantityOrigin,
    val semantic: QuantitySemantic,
    val canonicalQuantity: Double,
    val canonicalUnit: String,
    /** Exact amount/unit as typed, retained when canonicalization changes the display unit. */
    val enteredQuantity: Double? = null,
    val enteredUnit: String? = null,
    val packageQuantity: Double? = null,
    val packageUnit: String? = null,
    val fractionNumerator: Int? = null,
    val fractionDenominator: Int? = null,
    val percentage: Double? = null,
    val isApproximate: Boolean = false,
    val sourcePackageQuantity: Double? = null,
    val sourcePackageUnit: String? = null,
    val sourcePackageConflict: Boolean = false,
    val resolvedWeightGrams: Double? = null,
    val resolvedVolumeMl: Double? = null,
    val resolutionSource: String? = null,
    val isEstimated: Boolean = false,
) {
    // Named semantic accessors reuse the existing fields instead of a second quantity system.
    val userQuantity get() = enteredQuantity ?: canonicalQuantity
    val userUnit get() = QuantityUnits.normalize(enteredUnit ?: canonicalUnit)
    val normalizedUnit get() = QuantityUnits.normalize(canonicalUnit)
}

@Serializable
data class VisionFoodResult(
    val items: List<VisionFoodItem>,
    val notes: List<String> = emptyList(),
    /** The one amount the photo cannot settle, if any. The app decides whether to ask it. */
    val question: PhotoAmountQuestion? = null,
)

/** A question whose every answer is an amount of one listed food, so it needs no second lookup. */
@Serializable
data class PhotoAmountQuestion(
    /** Zero-based position in [VisionFoodResult.items]. */
    val item: Int,
    val text: String,
    val options: List<PhotoAmountOption>,
)

@Serializable
data class PhotoAmountOption(
    val label: String,
    /** Total grams of the food if this answer is right; 0 when it was not there at all. */
    val grams: Double,
)

/** One picture for the vision model, already re-encoded and free of metadata. */
class VisionImage(val bytes: ByteArray, val mediaType: String = "image/jpeg")

/** What was on the plate, in the unit its leftovers should be measured in. */
@Serializable
data class ServedFood(val index: Int, val name: String, val servedAmount: Double, val unit: String)

@Serializable
data class LeftoverResult(val items: List<LeftoverItem>)

@Serializable
data class LeftoverItem(
    val index: Int,
    /** In the unit the food was served in; null when the photo cannot tell. */
    val leftoverAmount: Double? = null,
)

/** Structured text read from one photographed restaurant-menu page. */
@Serializable
data class MenuScanResult(
    val restaurantName: String? = null,
    val items: List<MenuDish>,
    val notes: List<String> = emptyList(),
)

@Serializable
data class MenuDish(
    /** Printed ordering number/code, for example "23" or "B4". */
    val number: String? = null,
    val name: String,
    val description: String? = null,
    val category: String? = null,
    /** Price is retained as printed because OCR must not silently convert currencies. */
    val price: String? = null,
    /** Exact printed whole-serving text, for example "0.33 l" or "3 Kugeln / 165 g". */
    val quantityText: String? = null,
)

/**
 * A nutrition table read straight off a package.
 *
 * This is the one path where nothing is researched and nothing is estimated: the values are
 * printed on the thing the user is holding. [basisQuantity] and [basisUnit] name the column
 * they were read from, so Nomi's normalizer scales them the same way it scales any source
 * serving. A label that cannot be read fully returns null fields rather than guesses.
 */
@Serializable
data class NutritionLabelReading(
    val productName: String? = null,
    val brand: String? = null,
    val basisQuantity: Double,
    val basisUnit: String,
    val calories: Double,
    val proteinGrams: Double,
    val carbohydrateGrams: Double,
    val fatGrams: Double,
    val fiberGrams: Double? = null,
    val sugarGrams: Double? = null,
    val saturatedFatGrams: Double? = null,
    val sodiumMilligrams: Double? = null,
    /** Net content printed on the package, informational only. */
    val packageQuantity: Double? = null,
    val packageUnit: String? = null,
    /** Serving size as the label words it, used to pre-fill the amount. */
    val servingLabel: String? = null,
    val confidence: Double? = null,
    val notes: List<String> = emptyList(),
)

@Serializable
data class VisionFoodItem(
    val name: String,
    val brand: String? = null,
    val preparation: String? = null,
    val visibleIngredients: List<String> = emptyList(),
    val estimatedQuantity: Double? = null,
    val unit: String? = null,
    val estimatedGrams: Double? = null,
    /** Visible scale cues and assumptions behind the estimated total weight. */
    val weightEstimationBasis: String? = null,
    val confidence: Double? = null,
)

@Serializable
data class PortionContext(
    val name: String,
    val currentQuantity: Double,
    val currentUnit: String,
    val currentGrams: Double? = null,
    val calories: Double,
    val proteinGrams: Double,
    val carbohydrateGrams: Double,
    val fatGrams: Double,
)

@Serializable
data class PortionAdjustment(
    val newQuantity: Double,
    val newUnit: String,
    val multiplier: Double,
    val newGrams: Double? = null,
    val interpretation: String,
    val requiresConfirmation: Boolean = false,
)


enum class AiProcessingStage {
    UNDERSTANDING_MEAL,
    FINDING_NUTRITION,
    CHECKING_PORTIONS,
    PUTTING_IT_TOGETHER,
}

sealed interface AiCallResult<out T> {
    data class Success<T>(val value: T, val durationMillis: Long) : AiCallResult<T>
    data class Failure(val userMessage: String, val retryable: Boolean) : AiCallResult<Nothing>
}
