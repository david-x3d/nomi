package com.nomi.app.ui.app

import com.nomi.app.ai.model.AiProviderKind
import com.nomi.app.ai.usage.AiCostEstimator
import com.nomi.app.ai.usage.AiUsageResolutionKind
import com.nomi.app.ai.usage.AiUsageSample
import com.nomi.app.data.preferences.AppPreferences
import com.nomi.app.data.preferences.ProviderPipeline
import com.nomi.app.data.preferences.ProviderSelection
import com.nomi.app.data.preferences.legacyProvider
import com.nomi.app.data.preferences.openAiExaSelections
import com.nomi.app.data.preferences.providerSelection
import com.nomi.app.data.preferences.recommendedProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenAiExaSetupTest {
    private val searching = setOf(ProviderPipeline.FOOD_RESEARCH, ProviderPipeline.SMART_FALLBACK)

    @Test
    fun `a fallback on an exa pair searches through exa and every other one by itself`() = runBlocking {
        suspend fun route(id: String) = routeResearch(ProviderSelection(id, "m"), { "exa" }, { "direct" })

        listOf("exa-openai", "exa-gemini", "exa-openrouter").forEach { assertEquals(it, "exa", route(it)) }
        listOf("openai", "openrouter", "perplexity", "custom").forEach { assertEquals(it, "direct", route(it)) }
    }

    @Test
    fun `one tap sends only web research through exa`() {
        val selections = AppPreferences().openAiExaSelections()

        assertEquals(ProviderPipeline.entries.toSet(), selections.keys)
        selections.forEach { (pipeline, selection) ->
            assertEquals(pipeline.name, if (pipeline in searching) "exa-openai" else "openai", selection.providerId)
            assertTrue(selection.model.isNotBlank())
        }
    }

    @Test
    fun `the whole setup needs one openai key and one exa key`() {
        val selections = AppPreferences().openAiExaSelections().values

        assertEquals(1, selections.map(::secretId).distinct().size)
        assertTrue(exaSecretId() !in selections.map(::secretId))
    }

    @Test
    fun `one tap keeps a model already chosen on openai and is stable when repeated`() {
        val chosen = ProviderSelection("openai", "gpt-5.2", reasoningEffort = "LOW")
        val prefs = AppPreferences(visionProvider = chosen)

        assertEquals(chosen, prefs.openAiExaSelections()[ProviderPipeline.VISION])
        val once = prefs.openAiExaSelections()
        val again = AppPreferences(
            foodResearchProvider = once.getValue(ProviderPipeline.FOOD_RESEARCH),
            foodInterpretationProvider = once.getValue(ProviderPipeline.FOOD_INTERPRETATION),
            portionChangeProvider = once.getValue(ProviderPipeline.PORTION_CHANGE),
            visionProvider = once.getValue(ProviderPipeline.VISION),
            smartFallbackProvider = once.getValue(ProviderPipeline.SMART_FALLBACK),
        )
        assertEquals(once, again.openAiExaSelections())
    }

    @Test
    fun `defaults of existing installs stay what they were`() {
        val prefs = AppPreferences()
        ProviderPipeline.entries.forEach { assertEquals(it.recommendedProvider(), prefs.providerSelection(it)) }
    }

    @Test
    fun `onboarding offers openai and leaves the other two setups as they were`() {
        ProviderPipeline.entries.forEach { pipeline ->
            val openAi = onboardingSelection(AiProviderKind.OPEN_AI, pipeline)
            assertEquals(pipeline in searching, openAi?.usesExaSearch)
        }
        assertNull(onboardingSelection(AiProviderKind.GEMINI, ProviderPipeline.SMART_FALLBACK))
        assertEquals(
            ProviderPipeline.VISION.legacyProvider(),
            onboardingSelection(AiProviderKind.OPEN_ROUTER, ProviderPipeline.VISION),
        )
        assertEquals(AiProviderKind.OPEN_AI, ProviderSelection("exa-openai", "m").onboardingChoice())
        assertEquals(AiProviderKind.GEMINI, ProviderSelection("exa-gemini", "m").onboardingChoice())
    }

    @Test
    fun `the comparison starts on the account research uses and switching starts it over`() {
        assertEquals(ComparisonSource.OPEN_AI, ComparisonSource.forResearch(ProviderSelection("exa-openai", "m")))
        assertEquals(ComparisonSource.OPEN_ROUTER, ComparisonSource.forResearch(ProviderSelection("exa-gemini", "m")))

        val state = ModelComparisonUiState(input = "Pizza").withSource(ComparisonSource.OPEN_AI)
        assertEquals("Pizza", state.input)
        assertEquals(SUGGESTED_OPENAI_COMPARISON_MODELS, state.models)
        assertTrue(state.selected.all { it in state.models })
        assertTrue(state.models.none { "/" in it })
    }

    @Test
    fun `openai calls are costed at the published rates`() {
        fun cost(model: String, provider: String = "open_ai", cached: Int = 0, searches: Int = 0) =
            AiCostEstimator.estimate(
                AiUsageSample(
                    "VISION", AiUsageResolutionKind.AI_CALL, provider, model,
                    promptTokens = 1_000_000, completionTokens = 500_000, thoughtsTokens = 500_000,
                    cachedPromptTokens = cached, webSearches = searches,
                ),
            ).first

        assertEquals(0.60, cost("gpt-6-luna"), 1e-9)
        assertEquals(0.60, cost("openai/gpt-6-luna", "exa_open_ai"), 1e-9)
        assertEquals(0.51, cost("gpt-6-luna", cached = 1_000_000), 1e-9)
        assertEquals(6.00, cost("gpt-6.1-terra"), 1e-9)
        assertEquals(5.25, cost("gpt-5.4-mini"), 1e-9)
        assertEquals(17.50, cost("gpt-5.4"), 1e-9)
        assertEquals(12.525, cost("gpt-4o-search-preview", searches = 1), 1e-9)
        assertEquals("OpenAI", AiCostEstimator.providerLabel("exa_open_ai"))
    }
}
