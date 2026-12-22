package com.nomi.app.ai.usage

import com.nomi.app.data.local.entity.AiUsageEventEntity
import java.util.Locale

enum class AiUsageResolutionKind {
    AI_CALL,
    CACHE_HIT,
    LOCAL_PARSE,
}

enum class AiCostSource {
    REPORTED,
    ESTIMATED,
    FREE,
}

enum class AiUsageRange(val label: String, val days: Long?) {
    SEVEN_DAYS("7D", 7L),
    THIRTY_DAYS("30D", 30L),
    ALL("All", null),
}

data class AiUsageSample(
    val pipeline: String,
    val resolutionKind: AiUsageResolutionKind,
    val providerId: String,
    val model: String,
    val promptTokens: Int = 0,
    val completionTokens: Int = 0,
    val thoughtsTokens: Int = 0,
    val exaSearches: Int = 0,
    val reportedCostUsd: Double? = null,
    /** The part of [promptTokens] the provider served from its prompt cache, at a lower rate. */
    val cachedPromptTokens: Int = 0,
    /** Searches the model ran by itself, which OpenAI bills per call on top of the tokens. */
    val webSearches: Int = 0,
)

data class AiModelUsageRow(
    val providerId: String,
    val model: String,
    val calls: Int,
    val promptTokens: Long,
    val completionTokens: Long,
    val thoughtsTokens: Long,
    val exaSearches: Int,
    val costUsd: Double,
    val costShare: Float,
)

data class AiTaskUsageRow(
    val pipeline: String,
    val calls: Int,
    val totalTokens: Long,
    val costUsd: Double,
    val share: Float,
)

data class AiUsageRecentEvent(
    val id: Long,
    val pipeline: String,
    val resolutionKind: AiUsageResolutionKind,
    val providerId: String,
    val model: String,
    val promptTokens: Int,
    val completionTokens: Int,
    val thoughtsTokens: Int,
    val exaSearches: Int,
    val costUsd: Double,
    val createdAtEpochMillis: Long,
) {
    val totalTokens: Long get() = (promptTokens + completionTokens + thoughtsTokens).toLong().coerceAtLeast(0L)
}

data class AiUsageSummary(
    val totalEvents: Int = 0,
    val aiCalls: Int = 0,
    val cacheHits: Int = 0,
    val localParses: Int = 0,
    val promptTokens: Long = 0L,
    val completionTokens: Long = 0L,
    val thoughtsTokens: Long = 0L,
    val exaSearches: Int = 0,
    val exaCostUsd: Double = 0.0,
    val estimatedCostUsd: Double = 0.0,
    val hasReportedCosts: Boolean = false,
    val hasEstimatedCosts: Boolean = false,
    val byModel: List<AiModelUsageRow> = emptyList(),
    val byTask: List<AiTaskUsageRow> = emptyList(),
    val recentEvents: List<AiUsageRecentEvent> = emptyList(),
) {
    val totalTokens: Long get() = promptTokens + completionTokens + thoughtsTokens
    val freeResolutions: Int get() = cacheHits + localParses
    val freeResolutionRate: Float
        get() = if (totalEvents == 0) 0f else (freeResolutions.toFloat() / totalEvents.toFloat()).coerceIn(0f, 1f)

    /**
     * Out-of-pocket spend after applying Exa's free starter credit pool.
     * When [exaFreeTierEnabled] is on and all-time Exa usage has not exhausted [exaFreeCreditUsd],
     * Exa searches inside this range are covered at $0 out-of-pocket.
     */
    fun outOfPocketCostUsd(
        exaFreeTierEnabled: Boolean,
        exaFreeCreditUsd: Double,
        allTimeExaCostUsd: Double,
    ): Double {
        if (!exaFreeTierEnabled || exaFreeCreditUsd <= 0.0 || exaCostUsd <= 0.0) {
            return estimatedCostUsd
        }
        val excessAllTime = (allTimeExaCostUsd - exaFreeCreditUsd).coerceAtLeast(0.0)
        val billedExaInRange = minOf(exaCostUsd, excessAllTime)
        val coveredExaInRange = (exaCostUsd - billedExaInRange).coerceAtLeast(0.0)
        return (estimatedCostUsd - coveredExaInRange).coerceAtLeast(0.0)
    }

    fun exaCoveredInRangeUsd(
        exaFreeTierEnabled: Boolean,
        exaFreeCreditUsd: Double,
        allTimeExaCostUsd: Double,
    ): Double = (estimatedCostUsd - outOfPocketCostUsd(exaFreeTierEnabled, exaFreeCreditUsd, allTimeExaCostUsd))
        .coerceAtLeast(0.0)
}

/**
 * Estimates USD cost for BYO-API-key calls when the provider does not return an exact bill amount.
 * Rates are per 1,000,000 tokens (USD) based on published standard tiers.
 */
object AiCostEstimator {
    // Auto search includes up to ten results. Prefer the actual cost returned by Exa.
    const val EXA_SEARCH_DEFAULT_USD = 0.007

    /** OpenAI's fee for one search by a search-preview chat model. */
    const val OPENAI_WEB_SEARCH_USD = 0.025

    private data class ModelRate(
        val inputPerMillionUsd: Double,
        val outputPerMillionUsd: Double,
        /** What a cached prompt token costs; the full input rate where no discount is known. */
        val cachedInputPerMillionUsd: Double = inputPerMillionUsd,
    )

    fun estimate(sample: AiUsageSample): Pair<Double, AiCostSource> {
        if (sample.resolutionKind != AiUsageResolutionKind.AI_CALL) {
            return 0.0 to AiCostSource.FREE
        }
        val reported = sample.reportedCostUsd?.takeIf { it.isFinite() && it >= 0.0 }
        if (reported != null) {
            return reported to AiCostSource.REPORTED
        }
        val exaCost = sample.exaSearches.coerceAtLeast(0) * EXA_SEARCH_DEFAULT_USD
        val rate = rateFor(sample.providerId, sample.model)
        val promptTokens = sample.promptTokens.coerceAtLeast(0)
        val cachedTokens = sample.cachedPromptTokens.coerceIn(0, promptTokens)
        val inputCost = ((promptTokens - cachedTokens) / 1_000_000.0) * rate.inputPerMillionUsd +
            (cachedTokens / 1_000_000.0) * rate.cachedInputPerMillionUsd
        val webSearchCost = sample.webSearches.coerceAtLeast(0) * OPENAI_WEB_SEARCH_USD
        val outputTokens = (sample.completionTokens + sample.thoughtsTokens).coerceAtLeast(0)
        val outputCost = (outputTokens / 1_000_000.0) * rate.outputPerMillionUsd
        return (exaCost + webSearchCost + inputCost + outputCost) to AiCostSource.ESTIMATED
    }

    private fun rateFor(providerId: String, model: String): ModelRate {
        val m = model.trim().lowercase(Locale.ROOT)
        val p = providerId.trim().lowercase(Locale.ROOT)
        openAiRate(m.removePrefix("openai/"))?.let { return it }
        return when {
            "flash-lite" in m -> ModelRate(0.10, 0.40)
            "gemini-2.5-flash" in m || ("gemini-3" in m && "flash" in m) || ("gemini-4" in m && ("flash" in m || "hydrogen" in m)) -> ModelRate(0.30, 2.50)
            "gemini-2.0-flash" in m || "gemini-1.5-flash" in m -> ModelRate(0.10, 0.40)
            "gemini" in m && ("pro" in m || "neon" in m || "carbon" in m) -> ModelRate(1.25, 10.00)
            "gemini" in m -> ModelRate(0.25, 1.50)
            "sonar-pro" in m -> ModelRate(3.00, 15.00)
            "sonar" in m || "perplexity" in p -> ModelRate(1.00, 1.00)
            "claude" in m && "haiku" in m -> ModelRate(0.80, 4.00)
            "claude" in m && "sonnet" in m -> ModelRate(3.00, 15.00)
            "qwen" in m || "glm" in m || "deepseek" in m || "llama" in m -> ModelRate(0.20, 0.80)
            "exa" == p -> ModelRate(0.0, 0.0)
            else -> ModelRate(0.30, 1.20)
        }
    }

    /**
     * OpenAI's published standard rates, input / output / cached input, as of December 2026.
     * The most specific name comes first: "gpt-5.4-mini" must not be billed as "gpt-5.4".
     */
    private val openAiRates: List<Pair<String, ModelRate>> = listOf(
        "gpt-6-luna" to ModelRate(0.10, 0.50, 0.01),
        "gpt-6.1-terra" to ModelRate(1.00, 5.00, 0.05),
        "gpt-6-sol" to ModelRate(2.00, 10.00, 0.20),
        "gpt-6-astra" to ModelRate(10.00, 50.00, 1.00),
        "gpt-5.6-luna" to ModelRate(0.20, 1.20, 0.02),
        "gpt-5.6-terra" to ModelRate(2.00, 12.00, 0.20),
        "gpt-5.6" to ModelRate(5.00, 30.00, 0.50),
        "gpt-5.5-pro" to ModelRate(30.00, 180.00),
        "gpt-5.5" to ModelRate(5.00, 30.00, 0.50),
        "gpt-5.4-pro" to ModelRate(30.00, 180.00),
        "gpt-5.4-mini" to ModelRate(0.75, 4.50, 0.075),
        "gpt-5.4-nano" to ModelRate(0.20, 1.25, 0.02),
        "gpt-5.4" to ModelRate(2.50, 15.00, 0.25),
        "gpt-5.3" to ModelRate(1.75, 14.00, 0.175),
        "gpt-5.2-pro" to ModelRate(21.00, 168.00),
        "gpt-5.2" to ModelRate(1.75, 14.00, 0.175),
        "gpt-5.1" to ModelRate(1.25, 10.00, 0.125),
        "gpt-5-mini" to ModelRate(0.25, 2.00, 0.025),
        "gpt-5-nano" to ModelRate(0.05, 0.40, 0.005),
        "gpt-5" to ModelRate(1.25, 10.00, 0.125),
        "gpt-4.1-mini" to ModelRate(0.40, 1.60, 0.10),
        "gpt-4.1-nano" to ModelRate(0.10, 0.40, 0.025),
        "gpt-4.1" to ModelRate(2.00, 8.00, 0.50),
        "gpt-4o-mini" to ModelRate(0.15, 0.60, 0.075),
        "gpt-4o" to ModelRate(2.50, 10.00, 1.25),
    )

    private fun openAiRate(model: String): ModelRate? {
        openAiRates.firstOrNull { (name, _) -> model.startsWith(name) }?.let { return it.second }
        // A release newer than this table is billed by its tier, which keeps its price closely.
        return when {
            !model.startsWith("gpt-") -> null
            "luna" in model || "nano" in model -> ModelRate(0.10, 0.50, 0.01)
            "mini" in model -> ModelRate(0.75, 4.50, 0.075)
            "terra" in model -> ModelRate(1.00, 5.00, 0.05)
            "astra" in model -> ModelRate(8.00, 40.00, 0.40)
            else -> ModelRate(2.00, 10.00, 0.10)
        }
    }

    /** The provider's own name for a stored provider id, "open_ai" being Nomi's spelling. */
    fun providerLabel(providerId: String): String = when (providerId.lowercase(Locale.ROOT)) {
        "open_ai", "exa_open_ai" -> "OpenAI"
        "open_router", "exa_open_router" -> "OpenRouter"
        "exa_gemini", "gemini" -> "Gemini"
        else -> providerId.replaceFirstChar { it.titlecase(Locale.ROOT) }
    }

    fun summarize(events: List<AiUsageEventEntity>): AiUsageSummary {
        if (events.isEmpty()) return AiUsageSummary()
        var aiCalls = 0
        var cacheHits = 0
        var localParses = 0
        var promptTokens = 0L
        var completionTokens = 0L
        var thoughtsTokens = 0L
        var exaSearches = 0
        var exaCostUsd = 0.0
        var totalCost = 0.0
        var hasReported = false
        var hasEstimated = false

        val aiEvents = mutableListOf<AiUsageEventEntity>()
        for (event in events) {
            when (event.resolutionKind) {
                AiUsageResolutionKind.CACHE_HIT.name -> cacheHits++
                AiUsageResolutionKind.LOCAL_PARSE.name -> localParses++
                else -> {
                    aiCalls++
                    aiEvents += event
                }
            }
            promptTokens += event.promptTokens.coerceAtLeast(0)
            completionTokens += event.completionTokens.coerceAtLeast(0)
            thoughtsTokens += event.thoughtsTokens.coerceAtLeast(0)
            exaSearches += event.exaSearches.coerceAtLeast(0)
            if (event.providerId.equals("exa", ignoreCase = true) || event.exaSearches > 0) {
                exaCostUsd += event.estimatedCostUsd.coerceAtLeast(0.0)
            }
            totalCost += event.estimatedCostUsd.coerceAtLeast(0.0)
            when (event.costSource) {
                AiCostSource.REPORTED.name -> hasReported = true
                AiCostSource.ESTIMATED.name -> hasEstimated = true
            }
        }

        val byModel = aiEvents
            .groupBy { it.providerId to it.model }
            .map { (key, group) ->
                val cost = group.sumOf { it.estimatedCostUsd.coerceAtLeast(0.0) }
                AiModelUsageRow(
                    providerId = key.first,
                    model = key.second,
                    calls = group.size,
                    promptTokens = group.sumOf { it.promptTokens.toLong().coerceAtLeast(0L) },
                    completionTokens = group.sumOf { it.completionTokens.toLong().coerceAtLeast(0L) },
                    thoughtsTokens = group.sumOf { it.thoughtsTokens.toLong().coerceAtLeast(0L) },
                    exaSearches = group.sumOf { it.exaSearches.coerceAtLeast(0) },
                    costUsd = cost,
                    costShare = if (totalCost > 0.0) (cost / totalCost).toFloat().coerceIn(0f, 1f) else {
                        if (aiCalls > 0) (group.size.toFloat() / aiCalls.toFloat()).coerceIn(0f, 1f) else 0f
                    },
                )
            }
            .sortedWith(compareByDescending<AiModelUsageRow> { it.costUsd }.thenByDescending { it.calls })

        val byTask = aiEvents
            .groupBy { it.pipeline }
            .map { (pipeline, group) ->
                val cost = group.sumOf { it.estimatedCostUsd.coerceAtLeast(0.0) }
                val tokens = group.sumOf {
                    (it.promptTokens + it.completionTokens + it.thoughtsTokens).toLong().coerceAtLeast(0L)
                }
                AiTaskUsageRow(
                    pipeline = pipeline,
                    calls = group.size,
                    totalTokens = tokens,
                    costUsd = cost,
                    share = if (aiCalls > 0) (group.size.toFloat() / aiCalls.toFloat()).coerceIn(0f, 1f) else 0f,
                )
            }
            .sortedWith(compareByDescending<AiTaskUsageRow> { it.costUsd }.thenByDescending { it.calls })

        val recentEvents = events
            .sortedWith(compareByDescending<AiUsageEventEntity> { it.createdAtEpochMillis }.thenByDescending { it.id })
            .take(30)
            .map { event ->
                val kind = when (event.resolutionKind) {
                    AiUsageResolutionKind.CACHE_HIT.name -> AiUsageResolutionKind.CACHE_HIT
                    AiUsageResolutionKind.LOCAL_PARSE.name -> AiUsageResolutionKind.LOCAL_PARSE
                    else -> AiUsageResolutionKind.AI_CALL
                }
                AiUsageRecentEvent(
                    id = event.id,
                    pipeline = event.pipeline,
                    resolutionKind = kind,
                    providerId = event.providerId,
                    model = event.model,
                    promptTokens = event.promptTokens.coerceAtLeast(0),
                    completionTokens = event.completionTokens.coerceAtLeast(0),
                    thoughtsTokens = event.thoughtsTokens.coerceAtLeast(0),
                    exaSearches = event.exaSearches.coerceAtLeast(0),
                    costUsd = event.estimatedCostUsd.coerceAtLeast(0.0),
                    createdAtEpochMillis = event.createdAtEpochMillis,
                )
            }

        return AiUsageSummary(
            totalEvents = events.size,
            aiCalls = aiCalls,
            cacheHits = cacheHits,
            localParses = localParses,
            promptTokens = promptTokens,
            completionTokens = completionTokens,
            thoughtsTokens = thoughtsTokens,
            exaSearches = exaSearches,
            exaCostUsd = exaCostUsd,
            estimatedCostUsd = totalCost,
            hasReportedCosts = hasReported,
            hasEstimatedCosts = hasEstimated,
            byModel = byModel,
            byTask = byTask,
            recentEvents = recentEvents,
        )
    }

    fun formatUsd(amount: Double): String = when {
        amount <= 0.0 -> "$0.00"
        amount < 0.01 -> String.format(Locale.US, "$%.4f", amount)
        amount < 1.0 -> String.format(Locale.US, "$%.3f", amount)
        else -> String.format(Locale.US, "$%.2f", amount)
    }

    fun formatCompactTokens(tokens: Long): String = when {
        tokens >= 1_000_000L -> String.format(Locale.US, "%.1fM", tokens / 1_000_000.0)
        tokens >= 1_000L -> String.format(Locale.US, "%.1fK", tokens / 1_000.0)
        else -> tokens.toString()
    }
}
