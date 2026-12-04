package com.nomi.app.data.remote.ai

import com.nomi.app.ai.model.AiRuntimeCredential
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Hands every caller the answer of the first identical Exa search, for comparing models.
 *
 * Several models researching the same meal at once would otherwise each pay for the same search
 * and might each see different pages, which would compare the search rather than the readers.
 * Each distinct search has its own lock, held across the request, so parallel callers wait for
 * the one search instead of starting their own while different searches still run side by side.
 * Failures are not kept, so a later caller tries again.
 */
internal class SharedExaSearch(
    private val delegate: ExaNutritionSearchGateway,
) : ExaNutritionSearchGateway {
    private data class Key(val query: String, val resultLimit: Int, val includePageText: Boolean)

    private val registry = Mutex()
    private val locks = mutableMapOf<Key, Mutex>()
    private val answers = mutableMapOf<Key, ExaSearchResponse>()

    override suspend fun search(
        query: String,
        credential: AiRuntimeCredential,
        timeoutMillis: Long,
        resultLimit: Int,
        includePageText: Boolean,
    ): ExaSearchResponse {
        val key = Key(query, resultLimit, includePageText)
        val lock = registry.withLock { locks.getOrPut(key) { Mutex() } }
        return lock.withLock {
            registry.withLock { answers[key] }
                ?: delegate.search(query, credential, timeoutMillis, resultLimit, includePageText)
                    .also { answer -> registry.withLock { answers[key] = answer } }
        }
    }
}

/**
 * Bounded in-process TTL cache + in-flight deduplicator for Exa nutrition searches.
 *
 * Avoids paying twice for identical Exa queries during retries, photo edits, concurrent queued
 * meals, or back-to-back logs sharing an ingredient. Empty results and errors are never cached.
 */
internal class CachedExaSearch(
    private val delegate: ExaNutritionSearchGateway,
    private val ttlMillis: Long = 15L * 60_000L,
    private val maxEntries: Int = 64,
    private val clock: () -> Long = System::currentTimeMillis,
) : ExaNutritionSearchGateway {
    private data class Key(val query: String, val resultLimit: Int, val includePageText: Boolean)
    private data class Entry(val response: ExaSearchResponse, val expiresAtMillis: Long)

    private val registry = Mutex()
    private val locks = mutableMapOf<Key, Mutex>()
    private val cache = LinkedHashMap<Key, Entry>(maxEntries, 0.75f, true)

    override suspend fun search(
        query: String,
        credential: AiRuntimeCredential,
        timeoutMillis: Long,
        resultLimit: Int,
        includePageText: Boolean,
    ): ExaSearchResponse {
        val normalizedQuery = query.trim().replace(Regex("\\s+"), " ")
        val key = Key(normalizedQuery, resultLimit, includePageText)
        val now = clock()
        registry.withLock {
            val cached = cache[key]
            if (cached != null) {
                if (cached.expiresAtMillis > now) return cached.response
                cache.remove(key)
            }
        }
        val lock = registry.withLock { locks.getOrPut(key) { Mutex() } }
        return try {
            lock.withLock {
                val refreshedNow = clock()
                val hit = registry.withLock {
                    cache[key]?.takeIf { it.expiresAtMillis > refreshedNow }?.response
                }
                if (hit != null) return@withLock hit
                val fetched = delegate.search(
                    query = normalizedQuery,
                    credential = credential,
                    timeoutMillis = timeoutMillis,
                    resultLimit = resultLimit,
                    includePageText = includePageText,
                )
                if (fetched.results.isNotEmpty()) {
                    registry.withLock {
                        if (cache.size >= maxEntries && key !in cache) {
                            val eldest = cache.keys.firstOrNull()
                            if (eldest != null) cache.remove(eldest)
                        }
                        cache[key] = Entry(fetched, clock() + ttlMillis)
                    }
                }
                fetched
            }
        } finally {
            registry.withLock {
                if (!lock.isLocked) locks.remove(key)
            }
        }
    }
}
