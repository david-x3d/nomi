package com.nomi.app.data.remote.ai

import android.util.Base64
import com.nomi.app.ai.model.AiProviderConfig
import com.nomi.app.ai.model.AiProviderKind
import com.nomi.app.ai.model.AiRuntimeCredential
import com.nomi.app.ai.model.AnalyzedFoodItem
import com.nomi.app.ai.model.FoodAnalysis
import com.nomi.app.ai.model.FoodEditClassification
import com.nomi.app.ai.model.LeftoverResult
import com.nomi.app.ai.model.MenuScanResult
import com.nomi.app.ai.model.NutritionLabelReading
import com.nomi.app.ai.model.ParsedFoodIntent
import com.nomi.app.ai.model.PortionAdjustment
import com.nomi.app.ai.model.PortionContext
import com.nomi.app.ai.model.ServedFood
import com.nomi.app.ai.model.VisionFoodResult
import com.nomi.app.ai.model.VisionImage
import com.nomi.app.ai.prompt.AiPrompts
import com.nomi.app.ai.provider.FoodEditClassificationProvider
import com.nomi.app.ai.provider.FoodParsingProvider
import com.nomi.app.ai.provider.MenuVisionProvider
import com.nomi.app.ai.provider.NutritionEstimateProvider
import com.nomi.app.ai.provider.NutritionLabelProvider
import com.nomi.app.ai.provider.NutritionResearchProvider
import com.nomi.app.ai.provider.PlateVisionProvider
import com.nomi.app.ai.provider.PortionAdjustmentProvider
import com.nomi.app.ai.provider.VisionFoodProvider
import com.nomi.app.ai.validation.AiResponseValidator
import com.nomi.app.ai.validation.AiValidationException
import com.nomi.app.ai.validation.ServingNutritionNormalizer
import com.nomi.app.ai.validation.SourceIntegrityVerifier
import com.nomi.app.ai.validation.UserQuantityResolver
import com.nomi.app.data.preferences.CalorieEstimateBias
import com.nomi.app.domain.calculator.CalorieBiasAdjuster
import java.net.URI
import java.text.Normalizer
import com.nomi.app.domain.travel.countryNameInEnglish
import java.util.Locale
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

class OpenAiCompatibleProviders(
    private val client: OpenAiCompatibleClient,
    private val parsingConfig: AiProviderConfig,
    private val parsingCredential: () -> AiRuntimeCredential,
    private val nutritionConfig: AiProviderConfig,
    private val nutritionCredential: () -> AiRuntimeCredential,
    private val portionConfig: AiProviderConfig,
    private val portionCredential: () -> AiRuntimeCredential,
    private val visionConfig: AiProviderConfig,
    private val visionCredential: () -> AiRuntimeCredential,
    private val localeCountryProvider: () -> String? = { Locale.getDefault().country },
    private val tripCountry: String? = null,
    private val calorieBiasProvider: () -> CalorieEstimateBias = { CalorieEstimateBias.NONE },
    private val nutritionDebugSink: suspend (NutritionScalingDebugTrace) -> Unit = {},
) : FoodParsingProvider,
    NutritionResearchProvider,
    NutritionEstimateProvider,
    PortionAdjustmentProvider,
    FoodEditClassificationProvider,
    NutritionLabelProvider,
    VisionFoodProvider,
    PlateVisionProvider,
    MenuVisionProvider {

    /** A trip decides the market a food is looked up in; otherwise the phone's region does. */
    private fun currentCountry(): String? = tripCountry ?: localeCountryProvider()

    override suspend fun parseFood(text: String): ParsedFoodIntent {
        require(text.isNotBlank()) { "Enter what you ate first" }
        val providerIntent: ParsedFoodIntent = retryingUnreadableAnswer {
            client.json.decodeFromString(
                client.completeJson(
                    config = parsingConfig,
                    credential = parsingCredential(),
                    systemPrompt = AiPrompts.parseFoodSystemPrompt(),
                    userPrompt = AiPrompts.parseFoodUserPrompt(text),
                    defaultReasoningEffort = if (parsingConfig.isOpenRouterLuna()) "none" else "low",
                ),
            )
        }
        AiResponseValidator.validate(providerIntent)
        return AiResponseValidator.validate(
            UserQuantityResolver.reconcileParsedIntent(text, providerIntent, currentCountry()),
        )
    }

    /** Research only. The application policy decides when to use another provider or estimate. */
    override suspend fun researchNutrition(intent: ParsedFoodIntent): FoodAnalysis =
        researchSourcedNutrition(intent)

    internal suspend fun researchSourcedNutrition(
        intent: ParsedFoodIntent,
        onPagesConsulted: suspend (List<String>) -> Unit = {},
    ): FoodAnalysis {
        val localeCountry = currentCountry()
        val reconciled = AiResponseValidator.validate(
            UserQuantityResolver.reconcileIntent(intent, localeCountry),
        )
        return researchNutritionFromSources(reconciled, localeCountry, onPagesConsulted)
    }

    private suspend fun researchNutritionFromSources(
        reconciledIntent: ParsedFoodIntent,
        localeCountry: String?,
        onPagesConsulted: suspend (List<String>) -> Unit = {},
    ): FoodAnalysis {
        suspend fun research(userPrompt: String): FoodAnalysis = retryingUnreadableAnswer {
            val completion = client.completeWebSearchJson(
                config = nutritionConfig,
                credential = nutritionCredential(),
                systemPrompt = AiPrompts.researchNutritionSystemPrompt(),
                userPrompt = userPrompt,
            )
            // Reported before the answer is judged, so a rejected result still leaves a record
            // of where the search had been.
            onPagesConsulted((completion.evidenceUrls + completion.fetchedUrls).toList())
            throwIfResearchRefusal(client.json, completion.content)
            val analysis: FoodAnalysis = client.json.decodeFromString(completion.content)
            val groundedAnalysis = groundWithWebSearchEvidence(
                analysis = analysis,
                evidenceUrls = completion.evidenceUrls,
                fetchedUrls = completion.fetchedUrls,
                requiresFetchedBrandedSource = completion.requiresFetchedBrandedSource,
            )
            UserQuantityResolver.reconcileAnalysis(
                reconciledIntent,
                withCalorieBias(groundedAnalysis),
            )
        }

        var reconciledAnalysis = research(
            AiPrompts.researchNutritionUserPrompt(reconciledIntent, client.json, localeCountry),
        )
        val unresolvedAmounts = unresolvedWebAmountItemIndexes(reconciledAnalysis)
        if (unresolvedAmounts.isNotEmpty()) {
            val amountResolution = research(
                AiPrompts.researchNutritionAmountResolutionUserPrompt(
                    intent = reconciledIntent,
                    json = client.json,
                    localeCountry = localeCountry,
                    unresolvedItemIndexes = unresolvedAmounts,
                ),
            )
            reconciledAnalysis = mergeWebAmountResolution(
                primary = reconciledAnalysis,
                amountResolution = amountResolution,
                unresolvedItemIndexes = unresolvedAmounts.toSet(),
            )
        }
        val normalized = ServingNutritionNormalizer.normalize(reconciledIntent, reconciledAnalysis)
        runCatching {
            nutritionDebugSink(
                nutritionScalingDebugTrace(
                    provider = nutritionConfig.kind.name,
                    model = nutritionConfig.model,
                    intent = reconciledIntent,
                    raw = reconciledAnalysis,
                    normalized = normalized,
                    source = "web-research",
                ),
            )
        }
        return SourceIntegrityVerifier.resolve(rejectPlaceholderNutrition(normalized))
    }

    /** A labeled estimate, used only after the application has exhausted research routes. */
    override suspend fun estimateNutrition(intent: ParsedFoodIntent): FoodAnalysis =
        estimateNutritionWithSources(intent)

    internal suspend fun estimateNutritionWithSources(
        intent: ParsedFoodIntent,
        consultedUrls: List<String> = emptyList(),
    ): FoodAnalysis {
        val localeCountry = currentCountry()
        val reconciledIntent = AiResponseValidator.validate(
            UserQuantityResolver.reconcileIntent(intent, localeCountry),
        )
        return estimateReconciledNutrition(reconciledIntent, localeCountry, consultedUrls)
    }

    /**
     * One plain completion, no search, no citation requirement. The serving arithmetic and the
     * plausibility checks still run, so an estimate cannot smuggle in impossible numbers - it
     * just no longer has to prove where it came from.
     */
    private suspend fun estimateReconciledNutrition(
        reconciledIntent: ParsedFoodIntent,
        localeCountry: String?,
        consultedUrls: List<String> = emptyList(),
    ): FoodAnalysis {
        val analysis: FoodAnalysis = retryingUnreadableAnswer {
            client.json.decodeFromString(
                client.completeJson(
                    config = nutritionConfig.copy(kind = when (nutritionConfig.kind) {
                        AiProviderKind.EXA_GEMINI -> AiProviderKind.GEMINI
                        AiProviderKind.EXA_OPEN_ROUTER -> AiProviderKind.OPEN_ROUTER
                        AiProviderKind.EXA_OPEN_AI -> AiProviderKind.OPEN_AI
                        else -> nutritionConfig.kind
                    }),
                    credential = nutritionCredential(),
                    systemPrompt = AiPrompts.estimateNutritionSystemPrompt(),
                    userPrompt = AiPrompts.estimateNutritionUserPrompt(reconciledIntent, client.json, localeCountry),
                    openRouterLimits = if (nutritionConfig.kind == AiProviderKind.EXA_OPEN_ROUTER) {
                        OpenRouterRequestLimits(
                            maxPromptPrice = OPENROUTER_RESEARCH_MAX_PROMPT_PRICE,
                            maxCompletionPrice = OPENROUTER_RESEARCH_MAX_COMPLETION_PRICE,
                            reasoningEffort = "low",
                        )
                    } else null,
                    defaultReasoningEffort = "low",
                    usagePipeline = "FOOD_RESEARCH",
                ),
            )
        }
        // sourceUrl stays null on purpose: no single page published these numbers, and filling
        // it would let SourceIntegrityVerifier read the estimate as a cited result. The pages
        // the search had already reached ride along as supporting citations, capped at the
        // validator's limit, so the entry can say what it looked at without claiming a source.
        val labeled = analysis.copy(
            items = analysis.items.map { item ->
                item.copy(
                    isEstimate = true,
                    sourceUrl = null,
                    supportingSourceUrls = consultedUrls.distinct().take(MAX_CONSULTED_URLS),
                    sourceDomain = null,
                )
            },
        )
        val reconciled = UserQuantityResolver.reconcileAnalysis(
            reconciledIntent,
            withCalorieBias(labeled),
        )
        val normalized = ServingNutritionNormalizer.normalize(reconciledIntent, reconciled)
        runCatching {
            nutritionDebugSink(
                nutritionScalingDebugTrace(
                    provider = nutritionConfig.kind.name,
                    model = nutritionConfig.model,
                    intent = reconciledIntent,
                    raw = reconciled,
                    normalized = normalized,
                    source = "estimate",
                ),
            )
        }
        return SourceIntegrityVerifier.resolve(rejectPlaceholderNutrition(normalized))
    }

    /**
     * Applied to the source-serving values, before the normalizer scales them to the logged
     * amount. Biasing afterwards would leave the stored per-100 basis disagreeing with the
     * stored total, and the save-time validation would reject the entry.
     */
    private fun withCalorieBias(analysis: FoodAnalysis): FoodAnalysis =
        CalorieBiasAdjuster.apply(analysis, calorieBiasProvider())

    override suspend fun interpretAdjustment(
        current: PortionContext,
        userCorrection: String,
    ): PortionAdjustment {
        require(userCorrection.isNotBlank()) { "Describe what should change" }
        val adjustment: PortionAdjustment = retryingUnreadableAnswer {
            client.json.decodeFromString(
                client.completeJson(
                    config = portionConfig,
                    credential = portionCredential(),
                    systemPrompt = AiPrompts.adjustPortionSystemPrompt(),
                    userPrompt = AiPrompts.adjustPortionUserPrompt(current, userCorrection, client.json),
                    usagePipeline = "PORTION_CHANGE",
                    defaultReasoningEffort = "low",
                ),
            )
        }
        return AiResponseValidator.validate(current, adjustment)
    }

    /**
     * Runs on the cheap portion model rather than the research model, which is the point: this
     * call exists to decide whether the expensive one is needed at all.
     */
    override suspend fun classifyEdit(
        current: PortionContext,
        userEdit: String,
    ): FoodEditClassification {
        require(userEdit.isNotBlank()) { "Describe what should change" }
        val classification: FoodEditClassification = retryingUnreadableAnswer {
            client.json.decodeFromString(
                client.completeJson(
                    config = portionConfig,
                    credential = portionCredential(),
                    systemPrompt = AiPrompts.classifyFoodEditSystemPrompt(),
                    userPrompt = AiPrompts.classifyFoodEditUserPrompt(current, userEdit, client.json),
                    defaultReasoningEffort = "low",
                ),
            )
        }
        return AiResponseValidator.validate(classification)
    }

    override suspend fun readNutritionLabel(
        imageBytes: ByteArray,
        mediaType: String,
    ): NutritionLabelReading {
        require(imageBytes.isNotEmpty()) { "The selected image is empty" }
        val reading: NutritionLabelReading = retryingUnreadableAnswer {
            val raw = client.completeVisionJson(
                config = visionConfig,
                credential = visionCredential(),
                systemPrompt = AiPrompts.readNutritionLabel(),
                prompt = "Read the printed nutrition table in this image and return strict JSON.",
                base64Image = Base64.encodeToString(imageBytes, Base64.NO_WRAP),
                mediaType = mediaType,
                imageDetail = "high",
                defaultReasoningEffort = "low",
            )
            throwIfLabelUnreadable(client.json, raw)
            client.json.decodeFromString(raw)
        }
        return AiResponseValidator.validate(reading)
    }

    override suspend fun identifyFood(imageBytes: ByteArray, mediaType: String): VisionFoodResult =
        identifyPlate(VisionImage(imageBytes, mediaType))

    override suspend fun measureLeftovers(
        after: VisionImage,
        before: VisionImage?,
        served: List<ServedFood>,
        references: List<String>,
    ): LeftoverResult {
        require(served.isNotEmpty()) { "The plate has no foods to compare" }
        val images = listOfNotNull(before, after)
        val result: LeftoverResult = retryingUnreadableAnswer {
            client.json.decodeFromString(
                client.completeVisionJson(
                    config = visionConfig,
                    credential = visionCredential(),
                    systemPrompt = AiPrompts.measureLeftovers(hasBefore = before != null, references = references),
                    prompt = client.json.encodeToString(served),
                    base64Image = images.first().base64(),
                    moreImages = images.drop(1).map { it.base64() },
                    mediaType = after.mediaType,
                    imageDetail = "auto",
                    defaultReasoningEffort = "low",
                ),
            )
        }
        return AiResponseValidator.validate(result, served)
    }

    private fun VisionImage.base64(): String {
        require(bytes.isNotEmpty()) { "The selected image is empty" }
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    override suspend fun identifyPlate(
        plate: VisionImage,
        side: VisionImage?,
        references: List<String>,
    ): VisionFoodResult {
        val languageCode = Locale.getDefault().language.takeIf(String::isNotBlank)
        val visionResult: VisionFoodResult = retryingUnreadableAnswer {
            client.json.decodeFromString(
                client.completeVisionJson(
                    config = visionConfig,
                    credential = visionCredential(),
                    systemPrompt = AiPrompts.identifyFoodFromPhoto(
                        languageCode = languageCode,
                        travelCountry = tripCountry?.let(::countryNameInEnglish),
                        hasSidePhoto = side != null,
                        references = references,
                    ),
                    prompt = "Identify every food, drink, sauce, and visible portion in this meal photo and return strict JSON.",
                    base64Image = plate.base64(),
                    moreImages = listOfNotNull(side?.base64()),
                    mediaType = plate.mediaType,
                    imageDetail = "auto",
                    defaultReasoningEffort = "low",
                ),
            )
        }
        return AiResponseValidator.validate(visionResult)
    }

    override suspend fun scanMenu(imageBytes: ByteArray, mediaType: String): MenuScanResult {
        require(imageBytes.isNotEmpty()) { "The selected image is empty" }
        val result: MenuScanResult = retryingUnreadableAnswer {
            client.json.decodeFromString(
                client.completeVisionJson(
                    config = visionConfig,
                    credential = visionCredential(),
                    systemPrompt = AiPrompts.readRestaurantMenu(tripCountry?.let(::countryNameInEnglish)),
                    prompt = "Transcribe every orderable food and drink on this restaurant menu page into strict JSON.",
                    base64Image = Base64.encodeToString(imageBytes, Base64.NO_WRAP),
                    mediaType = mediaType,
                    maxTokens = 8_192,
                    imageDetail = "high",
                    defaultReasoningEffort = "low",
                ),
            )
        }
        return AiResponseValidator.validate(result)
    }
}

@Serializable
data class NutritionScalingDebugTrace(
    val provider: String,
    val model: String,
    val source: String,
    val originalInput: String,
    val items: List<NutritionScalingDebugItem>,
)

@Serializable
data class NutritionScalingDebugItem(
    val requestedAmount: String,
    val researchBasis: String,
    val rawValues: String,
    val normalizedPer100: String,
    val scalingFactor: Double?,
    val finalPortionValues: String,
)

private fun nutritionScalingDebugTrace(
    provider: String,
    model: String,
    intent: ParsedFoodIntent,
    raw: FoodAnalysis,
    normalized: FoodAnalysis,
    source: String,
) = NutritionScalingDebugTrace(
    provider = provider,
    model = model,
    source = source,
    originalInput = intent.originalText,
    items = normalized.items.mapIndexed { index, item ->
        val rawItem = raw.items[index]
        val validation = item.servingValidation
        NutritionScalingDebugItem(
            requestedAmount = "${item.quantity} ${item.unit}",
            researchBasis = "${rawItem.nutritionBasis ?: "legacy-source-serving"}; " +
                "${rawItem.sourceServingQuantity} ${rawItem.sourceServingUnit}; " +
                "text=${rawItem.sourceBasisText}",
            rawValues = rawItem.debugNutritionValues(),
            normalizedPer100 = validation?.debugPer100Values().orEmpty(),
            scalingFactor = validation?.scaleFactor,
            finalPortionValues = item.debugNutritionValues(),
        )
    },
)

private fun AnalyzedFoodItem.debugNutritionValues(): String =
    "kcal=$calories, protein=$proteinGrams, carbs=$carbohydrateGrams, fat=$fatGrams, " +
        "fiber=$fiberGrams, sugar=$sugarGrams, saturatedFat=$saturatedFatGrams, " +
        "sodiumMg=$sodiumMilligrams"

private fun com.nomi.app.ai.model.ServingSizeValidation.debugPer100Values(): String =
    "kcal=$caloriesPer100, protein=$proteinGramsPer100, carbs=$carbohydrateGramsPer100, " +
        "fat=$fatGramsPer100, fiber=$fiberGramsPer100, sugar=$sugarGramsPer100, " +
        "saturatedFat=$saturatedFatGramsPer100, sodiumMg=$sodiumMilligramsPer100"

/**
 * Finds results that cannot yet bridge a source mass serving and a logged piece/portion (or the
 * reverse). The normalizer remains strict; this only decides when a second, targeted web search
 * can provide the missing product-specific weight.
 */
internal fun unresolvedWebAmountItemIndexes(analysis: FoodAnalysis): List<Int> =
    analysis.items.mapIndexedNotNull { index, item ->
        val sourceUnit = item.sourceServingUnit ?: return@mapIndexedNotNull null
        val sourceIsMass = isResearchMassUnit(sourceUnit)
        val loggedIsMass = isResearchMassUnit(item.unit)
        val needsLoggedMass = sourceIsMass && !loggedIsMass && item.gramsEquivalent == null
        val needsSourceMass = !sourceIsMass && loggedIsMass &&
            item.sourceServingGramsEquivalent == null
        val sourceIsVolume = sourceUnit.lowercase(Locale.ROOT) in setOf("ml", "l", "cl")
        val loggedIsCount = com.nomi.app.ai.model.QuantityUnits.isCount(item.unit)
        val needsLoggedVolume = sourceIsVolume && loggedIsCount && item.resolvedVolumeMl == null
        index.takeIf { needsLoggedMass || needsSourceMass || needsLoggedVolume }
    }

/**
 * Keeps the first pass's nutrition table and source identity, importing only missing conversion
 * evidence from the targeted pass. This prevents a package-weight lookup from silently replacing
 * already researched nutrient values.
 */
internal fun mergeWebAmountResolution(
    primary: FoodAnalysis,
    amountResolution: FoodAnalysis,
    unresolvedItemIndexes: Set<Int>,
): FoodAnalysis {
    if (primary.items.size != amountResolution.items.size) {
        throw AiValidationException(
            "Amount-resolution research returned a different number of foods.",
        )
    }
    return primary.copy(
        items = primary.items.mapIndexed { index, item ->
            if (index !in unresolvedItemIndexes) return@mapIndexed item
            val resolved = amountResolution.items[index]
            val addedEvidence = buildList {
                resolved.sourceUrl?.let(::add)
                addAll(resolved.supportingSourceUrls)
            }
            item.copy(
                gramsEquivalent = item.gramsEquivalent
                    ?: resolved.gramsEquivalent.takeIfPositive(),
                resolvedVolumeMl = item.resolvedVolumeMl ?: resolved.resolvedVolumeMl.takeIfPositive(),
                resolutionSource = item.resolutionSource ?: resolved.resolutionSource,
                sourceServingGramsEquivalent = item.sourceServingGramsEquivalent
                    ?: resolved.sourceServingGramsEquivalent.takeIfPositive(),
                sourcePackageQuantity = item.sourcePackageQuantity
                    ?: resolved.sourcePackageQuantity.takeIfPositive(),
                sourcePackageUnit = item.sourcePackageUnit
                    ?: resolved.sourcePackageUnit?.takeIf(String::isNotBlank),
                supportingSourceUrls = (item.supportingSourceUrls + addedEvidence)
                    .filterNot { it == item.sourceUrl }
                    .distinct()
                    .take(5),
                isEstimate = item.isEstimate || resolved.isEstimate,
                confidence = listOfNotNull(item.confidence, resolved.confidence).minOrNull(),
                assumptions = (item.assumptions + resolved.assumptions).distinct(),
            )
        },
    )
}

private fun Double?.takeIfPositive(): Double? = this?.takeIf { it.isFinite() && it > 0.0 }

private fun isResearchMassUnit(rawUnit: String): Boolean {
    val unit = rawUnit.trim().lowercase(Locale.ROOT).removeSuffix(".")
    return unit in setOf(
        "mg", "milligram", "milligrams", "milligramm",
        "g", "gram", "grams", "gramm",
        "kg", "kilogram", "kilograms", "kilogramm",
        "oz", "ounce", "ounces", "lb", "lbs", "pound", "pounds",
    )
}

internal fun groundWithWebSearchEvidence(
    analysis: FoodAnalysis,
    evidenceUrls: Set<String>,
    fetchedUrls: Set<String> = emptySet(),
    requiresFetchedBrandedSource: Boolean = false,
): FoodAnalysis {
    val citationsBySite = linkedMapOf<String, String>()
    evidenceUrls.forEach { rawUrl ->
        val url = canonicalWebUrlOrNull(rawUrl) ?: return@forEach
        val site = canonicalResearchSite(url) ?: return@forEach
        citationsBySite.putIfAbsent(site, url)
    }
    if (citationsBySite.isEmpty()) {
        // Nothing to attribute the values to, so they are kept as a plainly labeled estimate.
        return analysis.copy(items = analysis.items.map { it.copy(isEstimate = true) })
    }
    val fetchedSites = fetchedUrls.mapNotNull(::canonicalResearchSite).toSet()
    val fetchedOfficialSourceIsCanonical = analysis.items.singleOrNull()?.hasFetchedOfficialBrandSource(
        citationsBySite = citationsBySite,
        fetchedUrls = fetchedUrls,
    ) == true
    val singleSiteOnly = citationsBySite.size < 2 && !fetchedOfficialSourceIsCanonical
    return analysis.copy(
        items = analysis.items.map { item ->
            val claimedSite = canonicalClaimedResearchSite(item.sourceDomain)
            val officialBrandEntry = item.brand?.let { brand ->
                citationsBySite.entries.firstOrNull { (site, _) ->
                    site in fetchedSites && site.looksLikeOfficialBrandDomain(brand)
                }
            }
            val primaryEntry = officialBrandEntry ?: citationsBySite.entries.firstOrNull { (site, _) ->
                site == claimedSite
            } ?: citationsBySite.entries.first()
            val primaryUrl = primaryEntry.value
            val supportingUrls = citationsBySite.entries.asSequence()
                .filter { (site, _) -> site != primaryEntry.key }
                .map { (_, url) -> url }
                .take(5)
                .toList()
            val primarySourceName = runCatching {
                URI(primaryUrl).host?.removePrefix("www.")
            }.getOrNull()?.takeIf(String::isNotBlank)
            // A branded product whose own page was never opened is one site's claim about
            // another site's product, which is exactly what "estimated" means here.
            val unfetchedBrandedSource = requiresFetchedBrandedSource &&
                !item.brand.isNullOrBlank() && primaryEntry.key !in fetchedSites
            item.copy(
                sourceName = if (officialBrandEntry != null && claimedSite != primaryEntry.key) {
                    primarySourceName
                } else {
                    item.sourceName?.takeIf(String::isNotBlank) ?: primarySourceName
                },
                sourceUrl = primaryUrl,
                sourceDomain = primaryEntry.key,
                supportingSourceUrls = supportingUrls,
                isEstimate = item.isEstimate || singleSiteOnly || unfetchedBrandedSource,
            )
        },
    )
}

private fun AnalyzedFoodItem.hasFetchedOfficialBrandSource(
    citationsBySite: Map<String, String>,
    fetchedUrls: Set<String>,
): Boolean {
    val claimedBrand = brand?.trim()?.takeIf(String::isNotBlank) ?: return false
    val fetchedSites = fetchedUrls.mapNotNull(::canonicalResearchSite).toSet()
    return !sourceProductName.isNullOrBlank() &&
        !isEstimate &&
        citationsBySite.keys.any { site ->
            site in fetchedSites && site.looksLikeOfficialBrandDomain(claimedBrand)
        }
}

private fun String.looksLikeOfficialBrandDomain(brand: String): Boolean {
    val domainKey = foldForDomainMatch(substringBeforeLast('.'))
        .replace(Regex("[^a-z0-9]"), "")
    val ignored = setOf("brand", "company", "group", "foods", "food", "gmbh", "ltd", "inc")
    return Regex("[a-z0-9]+")
        .findAll(foldForDomainMatch(brand))
        .map { it.value }
        .filter { it.length >= 4 && it !in ignored }
        .any(domainKey::contains)
}

private fun foldForDomainMatch(value: String): String {
    val germanAscii = value.lowercase(Locale.ROOT)
        .replace("ä", "ae")
        .replace("ö", "oe")
        .replace("ü", "ue")
        .replace("ß", "ss")
    return Normalizer.normalize(germanAscii, Normalizer.Form.NFKD)
        .replace(Regex("\\p{M}+"), "")
}
private fun canonicalClaimedResearchSite(value: String?): String? {
    val host = value?.trim()?.lowercase(Locale.ROOT)?.removePrefix("www.")
        ?.takeIf(String::isNotBlank) ?: return null
    return runCatching { URI("https://$host").host }
        .getOrNull()
        ?.lowercase(Locale.ROOT)
        ?.removePrefix("www.")
        ?.takeIf(String::isNotBlank)
}

private fun canonicalResearchSite(url: String): String? = runCatching {
    URI(url).host?.lowercase(Locale.ROOT)?.removePrefix("www.")
}.getOrNull()?.takeIf(String::isNotBlank)

@Serializable
private data class ResearchRefusal(val error: String? = null)

/**
 * An unreadable label is the correct answer for a bad photo, so it is reported as such instead
 * of being retried against a second provider: another model cannot read a blurred table either.
 */
internal fun throwIfLabelUnreadable(json: Json, content: String) {
    val refusal = runCatching { json.decodeFromString<ResearchRefusal>(content) }.getOrNull()
    val reason = refusal?.error?.trim()?.takeIf(String::isNotEmpty) ?: return
    throw AiValidationException(
        "The nutrition table couldn't be read: ${reason.take(200)}. " +
            "Photograph the table straight on, filling the frame, with the values in focus.",
    )
}

/** Turns the prompt's {"error": ...} escape hatch into a retryable failure. */
internal fun throwIfResearchRefusal(json: Json, content: String) {
    val refusal = runCatching { json.decodeFromString<ResearchRefusal>(content) }.getOrNull()
    val reason = refusal?.error?.trim()?.takeIf(String::isNotEmpty) ?: return
    throw AiValidationException(
        "Live web research could not verify nutrition data: ${reason.take(200)}. " +
            "Retry, or describe the food more precisely, for example a specific cut or brand.",
    )
}

/**
 * A researched food with zero calories and zero macros is a placeholder for "nothing found",
 * not data, unless the item is plausibly calorie-free. Failing here sends the request to the
 * fallback provider for a fresh web search instead of saving a fabricated 0 kcal entry.
 */
internal fun rejectPlaceholderNutrition(analysis: FoodAnalysis): FoodAnalysis {
    analysis.items.forEach { item ->
        val allZero = item.calories == 0.0 && item.proteinGrams == 0.0 &&
            item.carbohydrateGrams == 0.0 && item.fatGrams == 0.0
        if (allZero && !isPlausiblyCalorieFree(item)) {
            throw AiValidationException(
                "Live web research returned no usable nutrition data for '${item.name}'. " +
                    "Try again or rephrase the food.",
            )
        }
    }
    return analysis
}

/** Matches AiResponseValidator's ceiling on supporting citations. */
private const val MAX_CONSULTED_URLS = 5

private val CALORIE_FREE_HINTS = listOf(
    "wasser", "water", "mineral", "sprudel", "kaffee", "coffee", "espresso", "tee", "tea",
    "zero", "light", "diet", "diat",
)

private fun isPlausiblyCalorieFree(item: AnalyzedFoodItem): Boolean {
    val normalized = listOfNotNull(item.name, item.brand, item.sourceProductName)
        .joinToString(" ")
        .lowercase(Locale.ROOT)
        .replace('ä', 'a')
        .replace('ö', 'o')
        .replace('ü', 'u')
        .replace("ß", "ss")
    return CALORIE_FREE_HINTS.any(normalized::contains)
}
