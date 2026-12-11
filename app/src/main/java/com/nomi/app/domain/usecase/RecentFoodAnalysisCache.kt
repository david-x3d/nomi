package com.nomi.app.domain.usecase

import com.nomi.app.ai.model.FoodAnalysis
import java.util.Locale
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal const val FOOD_RESEARCH_CACHE_TTL_MILLIS = 21L * 24L * 60L * 60L * 1_000L
/** Bump whenever the serialized nutrition-basis contract changes. */
internal const val FOOD_RESEARCH_CACHE_SCHEMA_VERSION = 3

internal fun FoodAnalysis.canPersistForResearchReuse(): Boolean =
    items.isNotEmpty() && items.all { item -> !item.isEstimate && !item.sourceUrl.isNullOrBlank() }

internal fun foodResearchExpiry(storedAtEpochMillis: Long): Long =
    storedAtEpochMillis + FOOD_RESEARCH_CACHE_TTL_MILLIS

data class FoodAnalysisCacheKey(
    val normalizedInput: String,
    val localeCountry: String,
    val interpretationProviderIdentity: String,
    val researchProviderIdentity: String,
) {
    /** Stable Room primary key; the separators cannot occur in normalized UI/provider fields. */
    fun storageKey(): String = listOf(
        "nutrition-v$FOOD_RESEARCH_CACHE_SCHEMA_VERSION",
        normalizedInput,
        localeCountry,
        interpretationProviderIdentity,
        researchProviderIdentity,
    ).joinToString("\u001f")

    companion object {
        fun create(
            input: String,
            localeCountry: String?,
            interpretationProviderIdentity: String,
            researchProviderIdentity: String,
        ) = FoodAnalysisCacheKey(
            normalizedInput = input.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " "),
            localeCountry = localeCountry.orEmpty().trim().uppercase(Locale.ROOT),
            interpretationProviderIdentity = interpretationProviderIdentity,
            researchProviderIdentity = researchProviderIdentity,
        )
    }
}

/** Small session cache for exact retries/repeated foods. It never persists provider results. */
class RecentFoodAnalysisCache(
    private val maxEntries: Int = 8,
    private val ttlMillis: Long = 5 * 60 * 1_000L,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) {
    private data class Entry(val analysis: FoodAnalysis, val storedAtMillis: Long)
    private class Lookup {
        val mutex = Mutex()
        var users = 0
    }

    private val lookups = mutableMapOf<FoodAnalysisCacheKey, Lookup>()

    private val entries = object : LinkedHashMap<FoodAnalysisCacheKey, Entry>(maxEntries, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<FoodAnalysisCacheKey, Entry>?): Boolean =
            size > maxEntries
    }

    init {
        require(maxEntries > 0) { "Cache capacity must be positive" }
        require(ttlMillis > 0) { "Cache TTL must be positive" }
    }

    @Synchronized
    fun get(key: FoodAnalysisCacheKey): FoodAnalysis? {
        val entry = entries[key] ?: return null
        if (nowMillis() - entry.storedAtMillis >= ttlMillis) {
            entries.remove(key)
            return null
        }
        return entry.analysis.immutableCopy()
    }

    @Synchronized
    fun put(key: FoodAnalysisCacheKey, analysis: FoodAnalysis) {
        entries[key] = Entry(analysis.immutableCopy(), nowMillis())
    }

    /**
     * Share research across simultaneous phone, queue and watch entries. Each caller still
     * saves its own log. If a lookup fails or is cancelled, the next waiter can try again.
     */
    internal suspend fun getOrResolve(
        key: FoodAnalysisCacheKey,
        onHit: (FoodAnalysis) -> Unit = {},
        resolve: suspend () -> FoodAnalysis,
    ): FoodAnalysis {
        val lookup = synchronized(this) {
            lookups.getOrPut(key) { Lookup() }.also { it.users++ }
        }
        try {
            return lookup.mutex.withLock {
                get(key)?.let { return@withLock it.also(onHit) }
                resolve().also { result ->
                    synchronized(this) {
                        // A settings change or restore can clear the cache while we are online.
                        if (lookups[key] === lookup) put(key, result)
                    }
                }
            }
        } finally {
            synchronized(this) {
                if (--lookup.users == 0 && lookups[key] === lookup) lookups.remove(key)
            }
        }
    }

    @Synchronized
    fun clear() {
        entries.clear()
        lookups.clear()
    }
}

private fun FoodAnalysis.immutableCopy(): FoodAnalysis = copy(
    items = items.map { item ->
        item.copy(
            assumptions = item.assumptions.toList(),
            supportingSourceUrls = item.supportingSourceUrls.toList(),
            servingValidation = item.servingValidation?.copy(),
            quantityResolution = item.quantityResolution?.copy(),
        )
    },
)
