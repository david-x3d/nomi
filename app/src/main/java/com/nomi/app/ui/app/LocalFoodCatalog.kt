package com.nomi.app.ui.app

import com.nomi.app.ai.model.AnalyzedFoodItem
import com.nomi.app.ai.model.FoodAnalysis
import com.nomi.app.ai.model.ParsedFoodIntent
import com.nomi.app.ai.model.ParsedFoodItem
import com.nomi.app.ai.model.QuantityUnits
import com.nomi.app.ai.model.ResearchNutritionBasis
import com.nomi.app.ai.parsing.FoodNameCorrection
import com.nomi.app.ai.validation.ServingNutritionNormalizer
import com.nomi.app.ai.validation.UserQuantityResolver
import com.nomi.app.data.local.entity.FoodEntity
import com.nomi.app.data.local.entity.FoodLogEntity
import com.nomi.app.data.local.entity.FoodServingEntity
import com.nomi.app.data.local.entity.NutritionValues
import com.nomi.app.data.repository.NomiRepository
import com.nomi.app.domain.usecase.FoodAnalysisCacheKey
import com.nomi.app.domain.usecase.acceptsVerifiedUpgradeFrom
import com.nomi.app.domain.usecase.isTrustedForNutritionReuse
import java.util.Locale

internal data class PartialCatalogResolution(
    val reconciledIntent: ParsedFoodIntent,
    val resolvedByIndex: Map<Int, AnalyzedFoodItem>,
    val unresolvedIndexes: List<Int>,
) {
    val isComplete: Boolean
        get() = reconciledIntent.items.isNotEmpty() && unresolvedIndexes.isEmpty()

    fun toCompleteAnalysisOrNull(): FoodAnalysis? =
        if (isComplete) {
            FoodAnalysis(
                items = reconciledIntent.items.indices.map { resolvedByIndex.getValue(it) },
                overallConfidence = 1.0,
            )
        } else {
            null
        }
}

/**
 * The foods Nomi already knows on this phone, used to answer a lookup without a provider.
 *
 * [recentFoods] is the list the library screen is already observing; it is consulted first so a
 * food eaten every week is matched in memory, and the database is only asked for the rest.
 * Supports per-item partial resolution (resolving known foods locally while researching only
 * unknown ones), verified per-piece/serving weights, and verified per-100 ml liquids.
 *
 * `tripCountry` is null at home. On a trip it keeps the two countries' versions of a product apart:
 * the same name can mean a different recipe there.
 */
internal class LocalFoodCatalog(
    private val repository: NomiRepository,
    private val recentFoods: () -> List<FoodEntity>,
) {
    /**
     * Repairs a mistyped food against the ones already in the log.
     *
     * It runs before the cache lookup on purpose: a corrected spelling can hit the local
     * catalog exactly, so a typo in something eaten every week costs no provider request at
     * all. The correction is strict about variants - it will fix "junebrry" but never trade one
     * edition for another - and it leaves anything it is not sure about untouched for research.
     */
    fun withKnownSpellings(intent: ParsedFoodIntent): ParsedFoodIntent {
        val known = recentFoods().map(FoodEntity::canonicalName)
        if (known.isEmpty()) return intent
        return intent.copy(
            items = intent.items.map { item ->
                val corrected = FoodNameCorrection.correctedOrNull(item.name, known)
                if (corrected == null) item else item.copy(name = corrected)
            },
        )
    }

    /** Reuses exact local catalog matches when every item in the meal is already known. */
    suspend fun cachedAnalysis(intent: ParsedFoodIntent, tripCountry: String?): FoodAnalysis? =
        resolvePartial(intent, tripCountry).toCompleteAnalysisOrNull()

    /**
     * Resolves every known item from local trusted caches (mass catalog, verified serving weights,
     * and per-100 ml liquid cache) while returning only truly unknown item indices for AI research.
     */
    suspend fun resolvePartial(intent: ParsedFoodIntent, tripCountry: String?): PartialCatalogResolution {
        val reconciled = UserQuantityResolver.reconcileIntent(intent, tripCountry ?: Locale.getDefault().country)
        if (reconciled.items.isEmpty()) {
            return PartialCatalogResolution(reconciled, emptyMap(), emptyList())
        }
        val resolved = linkedMapOf<Int, AnalyzedFoodItem>()
        val unresolved = mutableListOf<Int>()
        reconciled.items.forEachIndexed { index, requested ->
            val hit = resolveItemOrNull(requested, tripCountry)
            if (hit != null) {
                resolved[index] = hit
            } else {
                unresolved += index
            }
        }
        return PartialCatalogResolution(reconciled, resolved, unresolved)
    }

    private suspend fun resolveItemOrNull(requested: ParsedFoodItem, tripCountry: String?): AnalyzedFoodItem? {
        val quantity = requested.quantity ?: return null
        val unit = requested.unit?.takeIf(String::isNotBlank) ?: return null
        val normalizedName = requested.name.trim()
            .lowercase(Locale.ROOT)
            .replace(LOCAL_CATALOG_WHITESPACE, " ")
        val normalizedBrand = requested.brand?.trim()?.lowercase(Locale.ROOT)
        val normalizedUnit = QuantityUnits.normalize(unit)

        // 1) Volume-based requests (ml, cl, dl, l, tbsp, tsp) check the verified per-100ml cache first.
        if (normalizedUnit in VOLUME_CACHE_UNITS || requested.resolvedVolumeMl != null) {
            val liquidKey = liquidCacheKey(normalizedName, normalizedBrand, tripCountry)
            val cachedLiquid = repository.cachedFoodResearch(liquidKey)?.items?.singleOrNull()
            if (cachedLiquid != null && !cachedLiquid.isEstimate) {
                val scaledLiquid = runCatching {
                    ServingNutritionNormalizer.normalizeSourceServingTo(
                        sourceServingItem = cachedLiquid.copy(
                            sourceName = cachedLiquid.sourceName ?: "Nomi local food cache",
                        ),
                        loggedQuantity = quantity,
                        loggedUnit = unit,
                        loggedGramsEquivalent = requested.gramsEquivalent,
                        loggedResolvedVolumeMl = requested.resolvedVolumeMl,
                    ).copy(quantityResolution = requested.quantityResolution)
                }.getOrNull()
                if (scaledLiquid != null) return scaledLiquid
            }
        }

        // 2) Mass & counted-serving requests check the local trusted food catalog.
        val food = recentFoods().firstOrNull {
            it.normalizedName == normalizedName &&
                it.brand?.trim()?.lowercase(Locale.ROOT) == normalizedBrand &&
                it.isFoundIn(tripCountry)
        } ?: repository.foodByIdentity(normalizedName, normalizedBrand, tripCountry) ?: return null
        if (!food.isTrustedForNutritionReuse()) return null

        var gramsEquivalent = requested.gramsEquivalent
        if (gramsEquivalent == null && QuantityUnits.isCount(unit)) {
            val serving = repository.servingForUnit(food.id, normalizedUnit)
            if (serving != null && serving.amount > 0.0 && serving.grams > 0.0) {
                gramsEquivalent = (serving.grams / serving.amount) * quantity
            }
        }

        return runCatching {
            ServingNutritionNormalizer.normalizeSourceServingTo(
                sourceServingItem = food.toAnalyzedItem("Nomi local food cache"),
                loggedQuantity = quantity,
                loggedUnit = unit,
                loggedGramsEquivalent = gramsEquivalent,
                loggedResolvedVolumeMl = requested.resolvedVolumeMl,
            ).copy(quantityResolution = requested.quantityResolution)
        }.getOrNull()
    }

    /** Files a manual entry so the same food can be picked from the library next time. */
    suspend fun cache(log: FoodLogEntity, tripCountry: String?): Long? = cache(
        AnalyzedFoodItem(
            name = log.displayNameSnapshot,
            brand = log.brandSnapshot,
            quantity = log.amount,
            unit = log.unit,
            gramsEquivalent = log.grams ?: log.amount.takeIf { log.unit.equals("g", true) },
            resolvedVolumeMl = log.resolvedVolumeMl,
            resolutionSource = log.resolutionSource,
            calories = log.nutritionSnapshot.caloriesKcal,
            proteinGrams = log.nutritionSnapshot.proteinGrams,
            carbohydrateGrams = log.nutritionSnapshot.carbohydrateGrams,
            fatGrams = log.nutritionSnapshot.fatGrams,
            fiberGrams = log.nutritionSnapshot.fiberGrams,
            sugarGrams = log.nutritionSnapshot.sugarGrams,
            saturatedFatGrams = log.nutritionSnapshot.saturatedFatGrams,
            sodiumMilligrams = log.nutritionSnapshot.sodiumMilligrams,
            sourceName = log.sourceSnapshot.displayName,
            sourceUrl = log.sourceSnapshot.url,
            isEstimate = log.isEstimated,
        ),
        tripCountry = tripCountry,
    )

    /**
     * Adds [item] to the catalogue as per-100 g values (plus any verified piece/serving weight),
     * or caches a verified per-100 ml liquid for fast reuse across arbitrary ml amounts.
     */
    suspend fun cache(item: AnalyzedFoodItem, tripCountry: String?, barcode: String? = null): Long? {
        val normalized = item.name.trim().lowercase(Locale.ROOT).replace(LOCAL_CATALOG_WHITESPACE, " ")
        val normalizedBrand = item.brand?.trim()?.lowercase(Locale.ROOT)

        // Cache verified per-100ml liquids even when they have no gram equivalent.
        val volumeMl = item.resolvedVolumeMl ?: item.quantity.takeIf { item.unit.equals("ml", true) }
        if (!item.isEstimate && !item.sourceUrl.isNullOrBlank() &&
            volumeMl != null && volumeMl.isFinite() && volumeMl > 0.0
        ) {
            val per100Factor = 100.0 / volumeMl
            val per100Liquid = item.copy(
                quantity = 100.0,
                unit = "ml",
                gramsEquivalent = null,
                resolvedVolumeMl = 100.0,
                calories = item.calories * per100Factor,
                proteinGrams = item.proteinGrams * per100Factor,
                carbohydrateGrams = item.carbohydrateGrams * per100Factor,
                fatGrams = item.fatGrams * per100Factor,
                fiberGrams = item.fiberGrams?.times(per100Factor),
                sugarGrams = item.sugarGrams?.times(per100Factor),
                saturatedFatGrams = item.saturatedFatGrams?.times(per100Factor),
                sodiumMilligrams = item.sodiumMilligrams?.times(per100Factor),
                sourceServingQuantity = 100.0,
                sourceServingUnit = "ml",
                sourceServingGramsEquivalent = null,
                nutritionBasis = ResearchNutritionBasis.PER_100_ML,
                servingValidation = null,
                requiresServingValidation = false,
                quantityResolution = null,
            )
            runCatching {
                repository.cacheFoodResearch(
                    key = liquidCacheKey(normalized, normalizedBrand, tripCountry),
                    analysis = FoodAnalysis(items = listOf(per100Liquid), overallConfidence = item.confidence),
                )
            }
        }

        val grams = item.gramsEquivalent ?: item.quantity.takeIf { item.unit.equals("g", true) } ?: return null
        if (!grams.isFinite() || grams <= 0.0) return null
        val existing = barcode?.let { repository.foodByBarcode(it) }
            ?: recentFoods().firstOrNull {
                it.normalizedName == normalized &&
                    it.brand?.trim()?.lowercase(Locale.ROOT) == normalizedBrand &&
                    it.isFoundIn(tripCountry)
            }
            ?: repository.foodByIdentity(normalized, normalizedBrand, tripCountry)
        val factor = 100.0 / grams
        val now = System.currentTimeMillis()
        val nutritionPer100 = NutritionValues(
            caloriesKcal = item.calories * factor,
            proteinGrams = item.proteinGrams * factor,
            carbohydrateGrams = item.carbohydrateGrams * factor,
            fatGrams = item.fatGrams * factor,
            fiberGrams = item.fiberGrams?.times(factor),
            sugarGrams = item.sugarGrams?.times(factor),
            saturatedFatGrams = item.saturatedFatGrams?.times(factor),
            sodiumMilligrams = item.sodiumMilligrams?.times(factor),
        )
        val foodId = if (existing != null) {
            if (existing.acceptsVerifiedUpgradeFrom(item.isEstimate)) {
                repository.updateFood(
                    existing.copy(
                        canonicalName = item.name.trim().take(300),
                        normalizedName = normalized.take(300),
                        brand = item.brand?.trim()?.take(200),
                        barcode = barcode ?: existing.barcode,
                        nutritionPer100g = nutritionPer100,
                        isEstimated = false,
                        lastVerifiedAtEpochMillis = now,
                        updatedAtEpochMillis = now,
                    ),
                )
            }
            existing.id
        } else {
            repository.addFood(
                FoodEntity(
                    canonicalName = item.name.trim().take(300),
                    normalizedName = normalized.take(300),
                    brand = item.brand?.trim()?.take(200),
                    barcode = barcode,
                    nutritionPer100g = nutritionPer100,
                    isUserCreated = item.sourceName == MANUAL_SOURCE_NAME,
                    isEstimated = item.isEstimate,
                    lastVerifiedAtEpochMillis = now.takeUnless { item.isEstimate },
                    createdAtEpochMillis = now,
                    updatedAtEpochMillis = now,
                    country = tripCountry,
                ),
            )
        }

        // Record verified per-count serving weight (e.g., 1 piece = 18.2 g) so future counted logs
        // of this exact food resolve locally with zero network requests.
        if (!item.isEstimate && QuantityUnits.isCount(item.unit) && item.quantity > 0.0) {
            val normalizedUnit = QuantityUnits.normalize(item.unit)
            val gramsPerUnit = grams / item.quantity
            if (gramsPerUnit.isFinite() && gramsPerUnit > 0.0) {
                runCatching {
                    val existingServing = repository.servingForUnit(foodId, normalizedUnit)
                    if (existingServing == null) {
                        repository.addServing(
                            FoodServingEntity(
                                foodId = foodId,
                                name = "1 $normalizedUnit",
                                normalizedName = normalizedUnit,
                                amount = 1.0,
                                unit = normalizedUnit,
                                grams = gramsPerUnit,
                                isDefault = false,
                                createdAtEpochMillis = now,
                                updatedAtEpochMillis = now,
                            ),
                        )
                    }
                }
            }
        }
        return foodId
    }

    private fun liquidCacheKey(normalizedName: String, normalizedBrand: String?, tripCountry: String?): FoodAnalysisCacheKey =
        FoodAnalysisCacheKey.create(
            input = "liquid:v1|$normalizedName|${normalizedBrand.orEmpty()}",
            localeCountry = tripCountry ?: Locale.getDefault().country,
            interpretationProviderIdentity = "local-liquid",
            researchProviderIdentity = "local-liquid",
        )
}

/** What the user typed in by hand is theirs wherever they are; everything else belongs to one country. */
private fun FoodEntity.isFoundIn(tripCountry: String?): Boolean = isUserCreated || country == tripCountry

private val LOCAL_CATALOG_WHITESPACE = Regex("\\s+")
private val VOLUME_CACHE_UNITS = setOf("ml", "cl", "dl", "l", "tbsp", "tsp", "fl oz")
