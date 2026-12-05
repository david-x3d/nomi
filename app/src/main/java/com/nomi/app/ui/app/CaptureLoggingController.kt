package com.nomi.app.ui.app

import com.nomi.app.ai.model.AiProcessingStage
import com.nomi.app.ai.model.AnalyzedFoodItem
import com.nomi.app.ai.model.FoodAnalysis
import com.nomi.app.ai.model.ParsedFoodIntent
import com.nomi.app.ai.model.ParsedFoodItem
import com.nomi.app.ai.validation.ServingNutritionNormalizer
import com.nomi.app.data.preferences.AppPreferences
import com.nomi.app.data.preferences.ProviderPipeline
import com.nomi.app.data.remote.openfoodfacts.BarcodeProduct
import com.nomi.app.data.repository.NomiRepository
import com.nomi.app.domain.usecase.NutritionRoute
import com.nomi.app.ui.capture.BarcodeAmountSupport
import com.nomi.app.ui.capture.ScanAmountUiState
import com.nomi.app.ui.localization.NomiLanguage
import com.nomi.app.ui.logging.FoodLoggingUiState
import com.nomi.app.ui.logging.toPhotoMealDescription
import com.nomi.app.ui.logging.toPhotoParsedItem
import com.nomi.app.ui.today.MealCategory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Camera, label and barcode workflows share the logging request owner and draft. */
internal class CaptureLoggingController(
    private val draft: LoggingDraft,
    private val requests: LoggingRequests,
    private val repository: NomiRepository,
    private val foodCatalog: LocalFoodCatalog,
    private val providers: AiProviderAccess,
    private val debug: AiDebugRecorder,
    private val preferences: StateFlow<AppPreferences>,
    private val defaultMealCategory: () -> MealCategory,
    private val currentLanguage: () -> NomiLanguage,
    private val findBarcodeProduct: suspend (String) -> BarcodeProduct?,
    private val startCapture: () -> LoggingRequest,
    private val beginRequest: () -> LoggingRequest,
    private val interpret: suspend (String) -> ParsedFoodIntent,
    private val researchNutrition: suspend (ParsedFoodIntent, LoggingRequest) -> FoodAnalysis,
    private val saveScannedFood: (LoggingRequest, AnalyzedFoodItem, MealCategory, String) -> Unit,
) {
    private data class PendingScan(
        val request: LoggingRequest,
        val source: AnalyzedFoodItem,
        val category: MealCategory,
        val input: ScanAmountUiState,
    )

    private var pendingScan: PendingScan? = null
    private val mutableScanAmount = MutableStateFlow<ScanAmountUiState?>(null)
    val scanAmount = mutableScanAmount.asStateFlow()

    /**
     * Reads a photographed nutrition table.
     *
     * This is the only logging path that never researches anything: the values are printed on
     * the package in the user's hand, so there is nothing to look up, cross-check, or estimate.
     * That also makes it the answer for the products the web knows badly - regional, store,
     * and foreign brands - where research is slowest and least certain.
     *
     * Prefill the package serving where available and let the user confirm the amount.
     */
    fun analyzeNutritionLabel(bytes: ByteArray, mediaType: String) {
        val request = startCapture()
        val category = defaultMealCategory()
        requests.launch(request) {
            draft.mutableLoggingState.value = FoodLoggingUiState.Processing(AiProcessingStage.FINDING_NUTRITION)
            runCatching {
                val reading = providers.withProvider(ProviderPipeline.VISION) {
                    it.readNutritionLabel(bytes, mediaType)
                }
                val sourceItem = reading.toAnalyzedItem(currentLanguage())
                foodCatalog.cache(sourceItem)
                scanAmountFor(request, sourceItem, reading.servingLabel, category)
            }.onSuccess(::showScanAmount).onFailure { error ->
                if (error is CancellationException) throw error
                if (!requests.isCurrent(request)) return@onFailure
                draft.mutableLoggingState.value = FoodLoggingUiState.Error(
                    error.safeAiMessage(),
                    canRetry = false,
                )
            }
        }.invokeOnCompletion { bytes.fill(0) }
    }

    /**
     * Recognizes a photo and stops there, handing the description back for review.
     *
     * Research is the expensive half in both money and seconds, so it does not start until the
     * user has agreed the photo was read correctly. Recognition mistakes are cheap to fix as
     * words and expensive to fix as nutrition.
     */
    fun analyzePhoto(bytes: ByteArray, mediaType: String) {
        val request = startCapture()
        requests.launch(request) {
            val category = defaultMealCategory()
            runCatching {
                draft.mutableLoggingState.value = FoodLoggingUiState.Processing(AiProcessingStage.UNDERSTANDING_MEAL)
                providers.withProvider(ProviderPipeline.VISION) { it.identifyFood(bytes, mediaType) }
            }.onSuccess { vision ->
                if (!requests.isCurrent(request)) return@onSuccess
                val recognized = vision.items.map { it.toPhotoParsedItem() }
                val description = recognized.toPhotoMealDescription()
                debug.recordRoute(
                    route = NutritionRoute.PHOTO_DESCRIPTION,
                    decision = NutritionRoute.Decision.DIRECT,
                    detail = "Photo described by the vision model; no nutrition looked up yet",
                )
                draft.lastLoggingText = description
                draft.mutableLoggingState.value = FoodLoggingUiState.PhotoReview(
                    description = description,
                    recognizedDescription = description,
                    recognizedItems = recognized,
                    mealCategory = category,
                    notes = (vision.notes + vision.items.mapNotNull { item ->
                        item.weightEstimationBasis?.takeIf(String::isNotBlank)?.let { "${item.name}: $it" }
                    }).distinct(),
                )
            }.onFailure { error ->
                if (error is CancellationException) throw error
                if (!requests.isCurrent(request)) return@onFailure
                draft.mutableLoggingState.value = FoodLoggingUiState.Error(error.safeAiMessage(), canRetry = false)
            }
        }
        .invokeOnCompletion { bytes.fill(0) }
    }

    fun updatePhotoDescription(description: String) {
        val current = draft.mutableLoggingState.value as? FoodLoggingUiState.PhotoReview ?: return
        draft.mutableLoggingState.value = current.copy(description = description.take(MAX_PHOTO_DESCRIPTION_CHARS))
    }

    fun updatePhotoPlace(place: String) {
        val current = draft.mutableLoggingState.value as? FoodLoggingUiState.PhotoReview ?: return
        draft.mutableLoggingState.value = current.copy(place = place.take(MAX_PHOTO_PLACE_CHARS))
    }

    /**
     * Researches the reviewed description.
     *
     * An untouched description still carries the vision model's portion and weight estimates, so
     * those are kept. An edited one no longer describes the same foods, so it re-enters through
     * the ordinary text path and is parsed like anything the user types.
     */
    fun confirmPhotoDescription() {
        val review = draft.mutableLoggingState.value as? FoodLoggingUiState.PhotoReview ?: return
        val description = review.description.trim()
        if (description.isBlank()) return

        val request = beginRequest()
        val place = review.place.trim().takeIf(String::isNotBlank)
        draft.lastLoggingText = description
        draft.mutableLoggingState.value = FoodLoggingUiState.Processing(
            AiProcessingStage.UNDERSTANDING_MEAL,
            originalText = description,
        )
        requests.launch(request) {
            runCatching {
                val items = if (review.isEdited || review.recognizedItems.isEmpty()) {
                    interpret(description).items
                } else {
                    review.recognizedItems
                }
                val intent = ParsedFoodIntent(
                    originalText = description,
                    // A named place is the brand of everything on the plate, which is what points
                    // research at that chain's published nutrition instead of a generic recipe.
                    items = items.map { item ->
                        if (place == null) item else item.copy(brand = item.brand ?: place)
                    },
                )
                val partial = foodCatalog.resolvePartial(intent)
                val analyzed = partial.toCompleteAnalysisOrNull() ?: run {
                    draft.mutableLoggingState.value = FoodLoggingUiState.Processing(
                        AiProcessingStage.FINDING_NUTRITION,
                        originalText = description,
                        sourceUrls = listOfNotNull(preferences.value.foodResearchProvider.website()),
                    )
                    if (partial.resolvedByIndex.isEmpty()) {
                        researchNutrition(intent, request)
                    } else {
                        val missingItems = partial.unresolvedIndexes.map(partial.reconciledIntent.items::get)
                        val missingIntent = partial.reconciledIntent.copy(items = missingItems)
                        val researched = researchNutrition(missingIntent, request)
                        val researchedByIndex = partial.unresolvedIndexes.mapIndexedNotNull { pos, origIdx ->
                            researched.items.getOrNull(pos)?.let { origIdx to it }
                        }.toMap()
                        FoodAnalysis(
                            items = partial.reconciledIntent.items.indices.map { idx ->
                                partial.resolvedByIndex[idx] ?: researchedByIndex.getValue(idx)
                            },
                            overallConfidence = listOfNotNull(1.0, researched.overallConfidence).minOrNull(),
                        )
                    }
                }
                analyzed.let { analysis ->
                    // Keep the visual portion caveat even when nutrition came from an exact table.
                    analysis.copy(items = analysis.items.mapIndexed { index, item ->
                        item.copy(assumptions = (item.assumptions +
                            intent.items.getOrNull(index)?.assumptions.orEmpty()).distinct())
                    })
                }.also {
                    debug.recordRoute(
                        route = NutritionRoute.NEW_RESEARCH,
                        decision = if (partial.isComplete) {
                            NutritionRoute.Decision.LOCAL
                        } else {
                            NutritionRoute.Decision.DIRECT
                        },
                        detail = if (partial.isComplete) {
                            "Reviewed photo description resolved from local food catalog"
                        } else {
                            "Reviewed photo description researched on the web"
                        },
                    )
                }
            }.onSuccess { analysis ->
                if (!requests.isCurrent(request)) return@onSuccess
                // A photo lands on the page as the same preview a typed meal produces, so the
                // entry reads as if it had been written and "change wording" starts from something.
                val describedFoods = analysis.items.joinToString(", ", transform = AnalyzedFoodItem::name)
                draft.lastLoggingText = describedFoods
                draft.mutableLoggingState.value = FoodLoggingUiState.Preview(
                    analysis,
                    review.mealCategory,
                    originalText = describedFoods,
                )
            }.onFailure { error ->
                if (error is CancellationException) throw error
                if (!requests.isCurrent(request)) return@onFailure
                draft.mutableLoggingState.value = FoodLoggingUiState.Error(
                    error.safeAiMessage(),
                    canRetry = false,
                    originalText = description,
                )
            }
        }
    }

    fun lookupBarcode(barcode: String) {
        val request = startCapture()
        val category = defaultMealCategory()
        requests.launch(request) {
            draft.mutableLoggingState.value = FoodLoggingUiState.Processing(AiProcessingStage.FINDING_NUTRITION)
            runCatching {
                val cached = repository.foodByBarcode(barcode)
                var servingLabel: String? = null
                val analyzedItem = if (cached != null && !cached.isEstimated) {
                    cached.toAnalyzedItem("Local barcode cache")
                } else {
                    val product = try {
                        findBarcodeProduct(barcode)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        // Transient Open Food Facts error falls through to local estimate or AI research.
                        null
                    }
                    servingLabel = product?.servingSize
                    product?.toAnalyzedItemOrNull()
                        ?: cached?.toAnalyzedItem("Local barcode estimate")
                        ?: run {
                            val label = product?.name?.takeIf { it.isNotBlank() }
                                ?: "Product with barcode $barcode"
                            val basisUnit = product?.nutritionBasisUnit ?: "g"
                            researchNutrition(
                                ParsedFoodIntent(
                                    originalText = "Barcode lookup",
                                    items = listOf(
                                        ParsedFoodItem(
                                            name = label,
                                            brand = product?.brand,
                                            quantity = 100.0,
                                            unit = basisUnit,
                                            gramsEquivalent = 100.0.takeIf { basisUnit == "g" },
                                        ),
                                    ),
                                ),
                                request,
                            ).items.firstOrNull() ?: error("No nutrition found for barcode $barcode")
                        }
                }
                foodCatalog.cache(analyzedItem, barcode)
                val sourceItem = analyzedItem.asBarcodeSourceServing()
                val suggestion = BarcodeAmountSupport.initialSuggestion(servingLabel, sourceItem.unit, sourceItem.quantity)
                scanAmountFor(request, sourceItem, servingLabel, category)
            }.onSuccess(::showScanAmount).onFailure { error ->
                if (error is CancellationException) throw error
                if (!requests.isCurrent(request)) return@onFailure
                draft.mutableLoggingState.value = FoodLoggingUiState.Error(error.safeAiMessage(), canRetry = false)
            }
        }
    }

    private fun scanAmountFor(
        request: LoggingRequest,
        source: AnalyzedFoodItem,
        servingLabel: String?,
        category: MealCategory,
    ): PendingScan {
        val suggestion = BarcodeAmountSupport.initialSuggestion(servingLabel, source.unit, source.quantity)
        val quantity = checkNotNull(BarcodeAmountSupport.parseAmount(suggestion.amount))
        val (metricAmount, unit) = ServingNutritionNormalizer.metricServing(quantity, suggestion.unit)
        val amount = java.math.BigDecimal.valueOf(metricAmount).stripTrailingZeros().toPlainString()
        return PendingScan(request, source, category, ScanAmountUiState(source.name, amount, unit))
    }

    private fun showScanAmount(scan: PendingScan) {
        if (!requests.isCurrent(scan.request)) return
        pendingScan = scan
        mutableScanAmount.value = scan.input
        draft.mutableLoggingState.value = FoodLoggingUiState.Input("", scan.category)
    }

    fun updateScanAmount(amount: String) {
        val current = mutableScanAmount.value ?: return
        mutableScanAmount.value = current.copy(
            amount = BarcodeAmountSupport.sanitizeAmount(amount),
            error = null,
        )
    }

    fun confirmScanAmount() {
        val scan = pendingScan?.takeIf { requests.isCurrent(it.request) } ?: return
        val input = mutableScanAmount.value ?: return
        val quantity = input.parsedAmount ?: return
        runCatching {
            ServingNutritionNormalizer.normalizeSourceServingTo(
                sourceServingItem = scan.source,
                loggedQuantity = quantity,
                loggedUnit = input.unit,
                loggedGramsEquivalent = BarcodeAmountSupport.gramsEquivalent(quantity, input.unit),
            )
        }.onSuccess { item ->
            clearScanAmount()
            val description = BarcodeAmountSupport.description(input.amount, input.unit, item.name)
            saveScannedFood(scan.request, item, scan.category, description)
        }.onFailure { error ->
            mutableScanAmount.value = input.copy(error = error.safeAiMessage())
        }
    }

    fun clearScanAmount() {
        pendingScan = null
        mutableScanAmount.value = null
    }

}

private const val MAX_PHOTO_DESCRIPTION_CHARS = 1_000
private const val MAX_PHOTO_PLACE_CHARS = 120
