package com.nomi.app.domain.usecase

import com.nomi.app.ai.model.AnalyzedFoodItem
import com.nomi.app.ai.model.FoodAnalysis
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Test

class RecentFoodAnalysisCacheTest {
    @Test
    fun `parallel entries share one lookup while different foods run independently`() = runTest {
        val cache = RecentFoodAnalysisCache()
        val gate = CompletableDeferred<Unit>()
        var lookups = 0
        var hits = 0
        val requests = listOf("apple", "Apple", " apple ").map { name ->
            async(start = CoroutineStart.UNDISPATCHED) {
                cache.getOrResolve(key(name), onHit = { hits++ }) {
                    lookups++
                    gate.await()
                    analysis("Apple")
                }
            }
        }
        assertEquals(analysis("Pear"), cache.getOrResolve(key("pear")) { analysis("Pear") })
        gate.complete(Unit)
        assertEquals(List(3) { analysis("Apple") }, requests.awaitAll())
        assertEquals(1, lookups)
        assertEquals(2, hits)
    }

    @Test
    fun `a cancelled lookup hands off to the next entry and clearing prevents stale writes`() = runTest {
        val cache = RecentFoodAnalysisCache()
        val first = async(start = CoroutineStart.UNDISPATCHED) {
            cache.getOrResolve(key("apple")) { awaitCancellation() }
        }
        val second = async(start = CoroutineStart.UNDISPATCHED) {
            cache.getOrResolve(key("apple")) { analysis("Apple") }
        }
        first.cancelAndJoin()
        assertEquals(analysis("Apple"), second.await())
        cache.getOrResolve(key("pear")) {
            cache.clear()
            analysis("Pear")
        }
        assertNull(cache.get(key("pear")))
        assertNull(cache.get(key("apple")))
    }

    @Test
    fun `exact normalized input and configuration gets an immutable copy`() {
        var now = 1_000L
        val cache = RecentFoodAnalysisCache(nowMillis = { now })
        val key = key(" Apple ")
        val analysis = analysis("Apple")

        cache.put(key, analysis)
        val cached = cache.get(key("apple"))!!

        assertEquals(analysis, cached)
        assertNotSame(analysis, cached)
        assertNotSame(analysis.items, cached.items)
    }

    @Test
    fun `provider locale changes and expiry miss cache`() {
        var now = 0L
        val cache = RecentFoodAnalysisCache(ttlMillis = 100L, nowMillis = { now })
        cache.put(key("apple"), analysis("Apple"))

        assertNull(cache.get(key("apple").copy(localeCountry = "US")))
        assertNull(cache.get(key("apple").copy(researchProviderIdentity = "other")))
        now = 100L
        assertNull(cache.get(key("apple")))
    }

    @Test
    fun `least recently used entry is evicted at capacity`() {
        val cache = RecentFoodAnalysisCache(maxEntries = 2)
        cache.put(key("apple"), analysis("Apple"))
        cache.put(key("pear"), analysis("Pear"))
        cache.get(key("apple"))
        cache.put(key("banana"), analysis("Banana"))

        assertNull(cache.get(key("pear")))
        assertEquals("Apple", cache.get(key("apple"))!!.items.single().name)
    }

    private fun key(input: String) = FoodAnalysisCacheKey.create(
        input = input,
        localeCountry = "DE",
        interpretationProviderIdentity = "openrouter|parser|https://openrouter.ai/api/v1|",
        researchProviderIdentity = "perplexity|sonar|https://api.perplexity.ai|",
    )

    private fun analysis(name: String) = FoodAnalysis(
        items = listOf(
            AnalyzedFoodItem(
                name = name,
                quantity = 100.0,
                unit = "g",
                gramsEquivalent = 100.0,
                calories = 52.0,
                proteinGrams = 0.3,
                carbohydrateGrams = 14.0,
                fatGrams = 0.2,
                isEstimate = false,
                assumptions = listOf("fixture"),
            ),
        ),
    )
}
