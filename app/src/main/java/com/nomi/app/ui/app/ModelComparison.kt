package com.nomi.app.ui.app

import com.nomi.app.ai.model.FoodAnalysis
import com.nomi.app.data.preferences.DEFAULT_EXA_OPENAI_MODEL
import com.nomi.app.data.preferences.DEFAULT_EXA_OPENROUTER_MODEL
import com.nomi.app.data.preferences.DEFAULT_OPENAI_FALLBACK_MODEL
import com.nomi.app.data.preferences.ProviderSelection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** At most this many models answer one comparison, so a curious tap cannot run up a bill. */
internal const val MAX_COMPARED_MODELS = 4

/**
 * The cheap OpenRouter readers worth comparing, plus Gemini 3.8 Flash as the yardstick: it is
 * the model Exa + Gemini uses, and at $0.75 / $3.75 per million tokens it is under the ceiling.
 */
internal val SUGGESTED_COMPARISON_MODELS = listOf(
    "openai/gpt-6-luna",
    DEFAULT_EXA_OPENROUTER_MODEL,
    "qwen/qwen3.8-flash",
    "google/gemini-3.8-flash",
)

/** The same idea on a direct OpenAI key: the cheap default first, then two steps up in price. */
internal val SUGGESTED_OPENAI_COMPARISON_MODELS = listOf(
    DEFAULT_EXA_OPENAI_MODEL,
    "gpt-5.4-mini",
    DEFAULT_OPENAI_FALLBACK_MODEL,
    "gpt-6.2-sol",
)

/** Whose models are compared. Both read the same Exa search; they differ in the key they bill. */
internal enum class ComparisonSource(
    val providerId: String,
    val keyOwner: String,
    val suggestedModels: List<String>,
    val modelIdExample: String,
) {
    OPEN_ROUTER("exa-openrouter", "OpenRouter", SUGGESTED_COMPARISON_MODELS, "vendor/model"),
    OPEN_AI("exa-openai", "OpenAI", SUGGESTED_OPENAI_COMPARISON_MODELS, "gpt-…"),
    ;

    companion object {
        /** Where the comparison starts: with OpenAI for someone whose research runs on it. */
        fun forResearch(research: ProviderSelection): ComparisonSource =
            if (research.providerId.contains("openai", ignoreCase = true)) OPEN_AI else OPEN_ROUTER
    }
}

/** One model's finished run: its analysis or the error it ended with, and how long it took. */
internal data class ModelRun(
    val model: String,
    val result: Result<FoodAnalysis>,
    val durationMillis: Long,
)

/**
 * Researches with every model at once and reports each as it finishes.
 *
 * One model failing is an answer about that model, not a reason to stop the others, so each run
 * catches its own error. Only cancellation - a new comparison replacing this one - ends them all.
 */
internal suspend fun compareModels(
    models: List<String>,
    research: suspend (model: String) -> FoodAnalysis,
    onRun: suspend (ModelRun) -> Unit,
    clock: () -> Long = { System.nanoTime() / 1_000_000L },
): List<ModelRun> = coroutineScope {
    models.distinct().take(MAX_COMPARED_MODELS).map { model ->
        async {
            val startedAt = clock()
            val result = try {
                Result.success(research(model))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                Result.failure(error)
            }
            ModelRun(model, result, clock() - startedAt).also { onRun(it) }
        }
    }.awaitAll()
}

internal enum class ModelComparisonStatus { RUNNING, DONE, FAILED }

/** What one model's card shows. */
internal data class ModelComparisonCard(
    val model: String,
    val status: ModelComparisonStatus,
    val analysis: FoodAnalysis? = null,
    val errorMessage: String? = null,
    val durationMillis: Long? = null,
)

internal data class ModelComparisonUiState(
    val input: String = "",
    val source: ComparisonSource = ComparisonSource.OPEN_ROUTER,
    val models: List<String> = source.suggestedModels,
    val selected: Set<String> = source.suggestedModels.take(3).toSet(),
    val customModelInput: String = "",
    val isRunning: Boolean = false,
    /** Set when the meal could not be read or a key is missing, so no model ran at all. */
    val errorMessage: String? = null,
    val cards: List<ModelComparisonCard> = emptyList(),
) {
    val canRun: Boolean
        get() = input.isNotBlank() && selected.isNotEmpty() && !isRunning

    /** Another account means other model IDs, so the lists and the old answers start over. */
    fun withSource(next: ComparisonSource): ModelComparisonUiState =
        if (next == source || isRunning) this else ModelComparisonUiState(input = input, source = next)

    fun canSelectMore(): Boolean = selected.size < MAX_COMPARED_MODELS

    fun toggled(model: String): ModelComparisonUiState = when {
        model in selected -> copy(selected = selected - model)
        canSelectMore() -> copy(selected = selected + model)
        else -> this
    }

    /** Adds a typed model ID to the list and selects it while there is room. */
    fun withCustomModel(): ModelComparisonUiState {
        val model = customModelInput.trim()
        if (model.isEmpty()) return this
        val listed = if (model in models) models else models + model
        val picked = if (model in selected || !canSelectMore()) selected else selected + model
        return copy(models = listed, selected = picked, customModelInput = "")
    }

    /** The selected models in list order, which is also the order of the cards. */
    fun selectedInOrder(): List<String> = models.filter { it in selected }.take(MAX_COMPARED_MODELS)
}
