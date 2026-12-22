package com.nomi.app.ui.app

import com.nomi.app.ai.model.FoodAnalysis
import com.nomi.app.ai.model.MenuDish
import com.nomi.app.ai.model.ParsedFoodIntent
import com.nomi.app.ai.parsing.LocalFoodIntentParser
import com.nomi.app.ai.usage.AiUsageRecorder
import com.nomi.app.ai.validation.UserQuantityResolver
import com.nomi.app.data.repository.NomiRepository
import com.nomi.app.domain.usecase.FoodAnalysisCacheKey
import com.nomi.app.domain.usecase.NutritionRoute
import com.nomi.app.domain.usecase.RecentFoodAnalysisCache
import kotlinx.coroutines.CancellationException

internal class FoodInterpretationException(cause: Exception) : Exception(cause)

/** The cache order and research persistence live in one place, separate from UI transitions. */
internal class FoodResearchResolver(
    private val repository: NomiRepository,
    private val catalog: LocalFoodCatalog,
    private val recent: RecentFoodAnalysisCache,
    private val debug: AiDebugRecorder,
    private val interpret: suspend (String) -> ParsedFoodIntent,
    private val usage: AiUsageRecorder? = null,
) {
    /**
     * Attempts to resolve a text entry strictly from on-device caches (5-minute cache, 21-day
     * research cache, or local intent parser + local per-100g food catalog) with zero network.
     */
    suspend fun resolveLocalOnly(
        text: String,
        key: FoodAnalysisCacheKey,
        tripCountry: String?,
    ): FoodAnalysis? {
        recent.get(key)?.let { return cached("5-minute exact-input cache", it) }
        repository.cachedFoodResearch(key)?.let { return cached("21-day validated research cache", it) }
        val localIntent = LocalFoodIntentParser.parseOrNull(text)
            ?.let(catalog::withKnownSpellings) ?: return null
        return catalog.cachedAnalysis(localIntent, tripCountry)?.let {
            usage?.recordLocalParse("FOOD_INTERPRETATION", "local-intent-parser")
            cached("per-100-g local food cache", it)
        }
    }
    suspend fun resolve(
        text: String,
        menuDishes: List<MenuDish>?,
        key: FoodAnalysisCacheKey,
        tripCountry: String?,
        onResearch: () -> Unit,
        research: suspend (ParsedFoodIntent) -> FoodAnalysis,
    ): FoodAnalysis {
        // A scanned menu can supply a portion that isn't in the text. Never share it with
        // plain text entries, even if the dish names match exactly.
        if (menuDishes != null) return resolveMeal(text, menuDishes, key, tripCountry, onResearch, research)
        return recent.getOrResolve(key, onHit = { cached("5-minute exact-input cache", it) }) {
            repository.cachedFoodResearch(key)?.let {
                debug.recordRoute(
                    route = NutritionRoute.NEW_RESEARCH,
                    decision = NutritionRoute.Decision.LOCAL,
                    detail = "Validated 21-day food research cache hit",
                )
                return@getOrResolve cached("21-day validated research cache", it)
            }
            resolveMeal(text, null, key, tripCountry, onResearch, research)
        }
    }

    private suspend fun resolveMeal(
        text: String,
        menuDishes: List<MenuDish>?,
        key: FoodAnalysisCacheKey,
        tripCountry: String?,
        onResearch: () -> Unit,
        research: suspend (ParsedFoodIntent) -> FoodAnalysis,
    ): FoodAnalysis {
        val intent = try {
            val parsed = interpret(text)
            menuDishes?.let { UserQuantityResolver.applyMenuQuantities(it, parsed) } ?: parsed
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            throw FoodInterpretationException(error)
        }
        val partial = catalog.resolvePartial(intent, tripCountry)
        partial.toCompleteAnalysisOrNull()?.let { return cached("per-100-g local food cache", it) }
        onResearch()
        val analysis = if (partial.resolvedByIndex.isEmpty()) {
            research(intent)
        } else {
            // Partial local cache hit: reuse known foods immediately and research ONLY missing items.
            usage?.recordCacheHit("FOOD_RESEARCH", "partial local food cache")
            val missingItems = partial.unresolvedIndexes.map(partial.reconciledIntent.items::get)
            val missingIntent = partial.reconciledIntent.copy(items = missingItems)
            val researched = research(missingIntent)
            val researchedByIndex = partial.unresolvedIndexes.mapIndexedNotNull { pos, originalIndex ->
                researched.items.getOrNull(pos)?.let { originalIndex to it }
            }.toMap()
            val merged = partial.reconciledIntent.items.indices.map { idx ->
                partial.resolvedByIndex[idx] ?: researchedByIndex.getValue(idx)
            }
            FoodAnalysis(
                items = merged,
                overallConfidence = listOfNotNull(1.0, researched.overallConfidence).minOrNull(),
            )
        }
        if (menuDishes == null) repository.cacheFoodResearch(key, analysis)
        analysis.items.forEachIndexed { index, item ->
            if (index in partial.resolvedByIndex) return@forEachIndexed
            try {
                catalog.cache(item, tripCountry)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Catalog reuse is optional; the validated analysis can still be logged.
            }
        }
        debug.recordRoute(
            route = NutritionRoute.NEW_RESEARCH,
            decision = NutritionRoute.Decision.DIRECT,
            detail = if (partial.resolvedByIndex.isEmpty()) {
                "New food entry researched before saving"
            } else {
                "Partial local cache hit (${partial.resolvedByIndex.size}/${partial.reconciledIntent.items.size}); researched remaining items"
            },
        )
        return analysis
    }

    private fun cached(source: String, analysis: FoodAnalysis): FoodAnalysis {
        debug.recordCachedNutritionTrace(source, analysis)
        usage?.recordCacheHit("FOOD_RESEARCH", source)
        return analysis
    }
}
