package com.nomi.app.data.remote.ai

import com.nomi.app.ai.model.AiProviderConfig
import com.nomi.app.ai.model.AiProviderKind
import com.nomi.app.ai.model.AiReasoningEffort
import com.nomi.app.ai.model.AiRuntimeCredential
import com.nomi.app.ai.model.AnalyzedFoodItem
import com.nomi.app.ai.model.FoodAnalysis
import com.nomi.app.ai.model.ParsedFoodIntent
import com.nomi.app.ai.model.ParsedFoodItem
import com.nomi.app.ai.model.ResearchNutritionBasis
import com.nomi.app.ai.prompt.AiPrompts
import com.nomi.app.ai.usage.AiCostEstimator
import com.nomi.app.ai.usage.AiUsageResolutionKind
import com.nomi.app.ai.usage.AiUsageSample
import com.nomi.app.ai.validation.AiResponseValidator
import com.nomi.app.ai.validation.AiValidationException
import com.nomi.app.ai.validation.NutritionFailureReason
import com.nomi.app.ai.validation.NutritionResearchException
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies the GPT-6 Luna + Exa intelligence, speed, caching, and grounding upgrades.
 */
class Gpt6LunaAndExaUpgradeTest {
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    }
    private val jsonHeaders = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())

    @Test
    fun `gpt-6-luna on direct OpenAI uses max_completion_tokens, omits temperature, and applies low default reasoning`() {
        val config = AiProviderConfig(
            kind = AiProviderKind.OPEN_AI,
            endpoint = "https://api.openai.com/v1",
            model = "gpt-6-luna",
            timeoutMillis = 30_000,
        )

        val encoded = json.encodeToString(
            chatCompletionRequest(
                config = config,
                messages = listOf(ChatMessage("user", JsonPrimitive("Parse 200g skyr"))),
                maxTokens = 4_096,
                defaultReasoningEffort = "low",
            ),
        )

        assertFalse(config.supportsCustomTemperature())
        assertTrue(encoded, encoded.contains("\"max_completion_tokens\":4096"))
        assertFalse(encoded, encoded.contains("\"max_tokens\""))
        assertFalse(encoded, encoded.contains("\"temperature\""))
        assertTrue(encoded, encoded.contains("\"reasoning_effort\":\"low\""))
    }

    @Test
    fun `gpt-6-luna normalizes OFF reasoning effort to low instead of invalid none`() {
        val config = AiProviderConfig(
            kind = AiProviderKind.EXA_OPEN_AI,
            endpoint = "https://api.openai.com/v1",
            model = "gpt-6-luna",
            reasoningEffort = AiReasoningEffort.OFF,
            timeoutMillis = 30_000,
        )

        val encoded = json.encodeToString(
            chatCompletionRequest(
                config = config,
                messages = listOf(ChatMessage("user", JsonPrimitive("Extract"))),
                maxTokens = 8_000,
            ),
        )

        assertTrue(encoded, encoded.contains("\"reasoning_effort\":\"low\""))
        assertFalse(encoded, encoded.contains("\"reasoning_effort\":\"none\""))
    }

    @Test
    fun `OpenAiNutritionExtractor sends strict schema for gpt-6-luna and falls back cleanly on HTTP 400`() = runBlocking {
        val requests = mutableListOf<String>()
        val engine = MockEngine { request ->
            val body = (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
            requests += body
            if (requests.size == 1) {
                respond(
                    """{"error":{"message":"json_schema not supported on this proxy"}}""",
                    HttpStatusCode.BadRequest,
                    jsonHeaders,
                )
            } else {
                respond(
                    """{
                        "choices":[{"message":{"content":"{\"items\":[],\"overallConfidence\":0.9,\"error\":\"no source\"}"}}],
                        "usage":{"prompt_tokens":500,"completion_tokens":80,"total_tokens":580,"completion_tokens_details":{"reasoning_tokens":24}}
                    }""",
                    HttpStatusCode.OK,
                    jsonHeaders,
                )
            }
        }
        val samples = mutableListOf<AiUsageSample>()
        val client = OpenAiCompatibleClient(
            httpClient = mockKtor(engine),
            onUsageRecorded = { samples += it },
            retryDelay = {},
        )
        val config = AiProviderConfig(
            kind = AiProviderKind.EXA_OPEN_AI,
            endpoint = "https://api.openai.com/v1",
            model = "gpt-6-luna",
            timeoutMillis = 10_000,
        )
        val extractor = OpenAiNutritionExtractor(client)

        val result = extractor.extract(
            config = config,
            credential = AiRuntimeCredential.from("sk-test"),
            systemPrompt = "Static system prompt",
            userPrompt = "Dynamic source bundle",
        )

        assertEquals(2, requests.size)
        assertTrue(requests[0], requests[0].contains("\"type\":\"json_schema\""))
        assertTrue(requests[0], requests[0].contains("\"max_completion_tokens\":8000"))
        assertTrue(requests[0], requests[0].contains("\"reasoning_effort\":\"low\""))
        assertFalse(requests[0], requests[0].contains("\"temperature\""))
        assertFalse(requests[1], requests[1].contains("\"type\":\"json_schema\""))
        assertEquals("no source", result.error)
        assertEquals(24, samples.single().thoughtsTokens)
        // OpenAI's 80 completion tokens already contain the 24 spent thinking.
        assertEquals(56, samples.single().completionTokens)
        assertEquals("FOOD_RESEARCH", samples.single().pipeline)
    }

    @Test
    fun `OpenAiCompatibleClient retries transient 429 and 503 failures automatically`() = runBlocking {
        val attempts = AtomicInteger()
        val engine = MockEngine {
            when (attempts.incrementAndGet()) {
                1 -> respond(
                    """{"error":{"message":"rate limited"}}""",
                    HttpStatusCode.TooManyRequests,
                    headersOf(
                        HttpHeaders.ContentType to listOf(ContentType.Application.Json.toString()),
                        HttpHeaders.RetryAfter to listOf("0"),
                    ),
                )
                2 -> respond("""{"error":{"message":"overloaded"}}""", HttpStatusCode.ServiceUnavailable, jsonHeaders)
                else -> respond(
                    """{"choices":[{"message":{"content":"{\"items\":[]}"}}]}""",
                    HttpStatusCode.OK,
                    jsonHeaders,
                )
            }
        }
        val client = OpenAiCompatibleClient(httpClient = mockKtor(engine), retryDelay = {})
        val config = AiProviderConfig(
            kind = AiProviderKind.OPEN_AI,
            endpoint = "https://api.openai.com/v1",
            model = "gpt-6-luna",
            timeoutMillis = 10_000,
        )

        val response = client.completeJson(
            config = config,
            credential = AiRuntimeCredential.from("sk-test"),
            systemPrompt = "Static",
            userPrompt = "Dynamic",
        )

        assertEquals(3, attempts.get())
        assertEquals("""{"items":[]}""", response)
    }

    @Test
    fun `system prompts stay byte-identical across meals to maximize prefix cache hits`() {
        val sysParse1 = AiPrompts.parseFoodSystemPrompt()
        val sysParse2 = AiPrompts.parseFoodSystemPrompt()
        val userParse1 = AiPrompts.parseFoodUserPrompt("200g Skyr")
        val userParse2 = AiPrompts.parseFoodUserPrompt("1 Big Mac")

        assertEquals(sysParse1, sysParse2)
        assertFalse(sysParse1.contains("Skyr"))
        assertFalse(sysParse1.contains("Big Mac"))
        assertTrue(userParse1.contains("200g Skyr"))
        assertTrue(userParse2.contains("1 Big Mac"))

        val photoDe = AiPrompts.identifyFoodFromPhoto("de")
        assertTrue(photoDe.contains("brand"))
        assertTrue(photoDe.contains("preparation"))
        assertTrue(AiPrompts.readNutritionLabel().contains("kJ"))
    }

    @Test
    fun `CachedExaSearch deduplicates in-flight queries, serves TTL hits, skips empty results, and expires`() = runBlocking {
        val now = AtomicLong(1_000L)
        val calls = AtomicInteger()
        val delegate = ExaNutritionSearchGateway { query, _, _, _, _ ->
            calls.incrementAndGet()
            delay(20)
            if (query == "empty") {
                ExaSearchResponse(requestId = "empty", results = emptyList())
            } else {
                ExaSearchResponse(
                    requestId = "$query-${calls.get()}",
                    results = listOf(ExaSearchResult(title = query, url = "https://example.com/$query", highlights = listOf("100 kcal"))),
                )
            }
        }
        val cached = CachedExaSearch(delegate, ttlMillis = 5_000L, maxEntries = 8, clock = now::get)
        val cred = AiRuntimeCredential.from("exa-test")

        val parallel = List(4) {
            async { cached.search("200g   skyr", cred, 5_000, 4, false) }
        }.awaitAll()
        assertEquals(1, calls.get())
        assertEquals(List(4) { "200g skyr-1" }, parallel.map { it.requestId })

        val hit = cached.search("  200g skyr ", cred, 5_000, 4, false)
        assertEquals(1, calls.get())
        assertEquals("200g skyr-1", hit.requestId)

        cached.search("empty", cred, 5_000, 4, false)
        cached.search("empty", cred, 5_000, 4, false)
        assertEquals(3, calls.get())

        now.addAndGet(6_000L)
        val refreshed = cached.search("200g skyr", cred, 5_000, 4, false)
        assertEquals(4, calls.get())
        assertEquals("200g skyr-4", refreshed.requestId)
    }

    @Test
    fun `grounding rejects kilojoules reported as kcal while preserving alcoholic beverages`() {
        val nutellaDoc = ExaNutritionDocument(
            sourceId = "S1",
            title = "Ferrero Nutella DE",
            url = "https://www.ferrero.de/nutella",
            content = "Nährwerte pro 100 g: Energie 2252 kJ / 539 kcal, Fett 30,9 g, Kohlenhydrate 57,5 g, Eiweiß 6,3 g",
        )
        val parsed = ParsedFoodItem(name = "Nutella", brand = "Ferrero", quantity = 100.0, unit = "g", gramsEquivalent = 100.0)
        val kjMistakenAsKcal = GeminiNutritionItem(
            name = "Nutella",
            brand = "Ferrero",
            calories = 2252.0,
            proteinGrams = 6.3,
            carbohydrateGrams = 57.5,
            fatGrams = 30.9,
            sourceId = "S1",
            nutritionBasis = ResearchNutritionBasis.PER_100_G,
            sourceServingQuantity = 100.0,
            sourceServingUnit = "g",
            sourceBasisText = "Nährwerte pro 100 g",
            sourceProductName = "Ferrero Nutella",
            sourceCountry = "DE",
            isEstimate = false,
            confidence = 0.95,
        )

        val err = assertThrows(NutritionResearchException::class.java) {
            groundExtractedItem(parsed, kjMistakenAsKcal, listOf(nutellaDoc))
        }
        assertEquals(NutritionFailureReason.UNSUPPORTED_NUTRITION_VALUES, err.reason)

        assertThrows(AiValidationException::class.java) {
            AiResponseValidator.validate(
                FoodAnalysis(
                    items = listOf(
                        AnalyzedFoodItem(
                            name = "Nutella",
                            quantity = 100.0,
                            unit = "g",
                            gramsEquivalent = 100.0,
                            calories = 2252.0,
                            proteinGrams = 6.3,
                            carbohydrateGrams = 57.5,
                            fatGrams = 30.9,
                            isEstimate = false,
                        ),
                    ),
                ),
            )
        }

        val beer = AiResponseValidator.validate(
            FoodAnalysis(
                items = listOf(
                    AnalyzedFoodItem(
                        name = "Pilsner Beer",
                        quantity = 500.0,
                        unit = "ml",
                        calories = 215.0,
                        proteinGrams = 2.5,
                        carbohydrateGrams = 15.0,
                        fatGrams = 0.0,
                        isEstimate = false,
                    ),
                ),
            ),
        )
        assertEquals(215.0, beer.items.single().calories, 0.01)
    }

    @Test
    fun `grounding matches unitless markdown tables, kJ-only European labels, thousand separators, and German umlaut spellings`() {
        val markdownTableDoc = ExaNutritionDocument(
            sourceId = "S1",
            title = "Hähnchenbrust & Käse Nährwerte",
            url = "https://fddb.info/db/de/lebensmittel/haehnchenbrust",
            content = """
                | Nährwerte pro 100 g | Wert |
                | Energie | 2.252 kJ |
                | Fett (g) | 30,9 |
                | Kohlenhydrate (g) | 57,5 |
                | Eiweiß (g) | 6,3 |
                | Salz (g) | 0,125 |
            """.trimIndent(),
        )
        val parsed = ParsedFoodItem(
            name = "Haehnchenbrust Kaese",
            quantity = 100.0,
            unit = "g",
            gramsEquivalent = 100.0,
        )
        val extracted = GeminiNutritionItem(
            name = "Hähnchenbrust Käse",
            calories = 538.2,
            proteinGrams = 6.3,
            carbohydrateGrams = 57.5,
            fatGrams = 30.9,
            sourceId = "S1",
            nutritionBasis = ResearchNutritionBasis.PER_100_G,
            sourceServingQuantity = 100.0,
            sourceServingUnit = "g",
            sourceBasisText = "Nährwerte pro 100 g",
            sourceProductName = "Hähnchenbrust & Käse",
            sourceCountry = "DE",
            isEstimate = false,
            confidence = 0.9,
        )

        val grounded = groundExtractedItem(parsed, extracted, listOf(markdownTableDoc))
        assertEquals(538.2, grounded.calories, 0.01)
        assertEquals(6.3, grounded.proteinGrams, 0.01)
    }

    @Test
    fun `Exa search queries include locale nutrition terms, highlight nutrition tables, and adapt on retry`() {
        val intent = ParsedFoodIntent(
            originalText = "100 g Magerquark",
            items = listOf(ParsedFoodItem(name = "Magerquark", quantity = 100.0, unit = "g", gramsEquivalent = 100.0)),
        )
        val deQuery = nutritionSearchQuery(intent, localeCountry = "DE")
        assertTrue(deQuery, deQuery.startsWith("nutrition calories macros 100 g Magerquark"))
        assertTrue(deQuery, deQuery.contains("Nährwerte Kalorien pro 100g"))

        val retryBasisQuery = nutritionSearchQuery(
            intent,
            localeCountry = "DE",
            retryReason = NutritionFailureReason.INVALID_NUTRITION_BASIS,
        )
        assertTrue(retryBasisQuery, retryBasisQuery.contains("per 100g pro 100g Tabelle"))

        val highlightQuery = exaNutritionHighlightQuery(deQuery)
        assertTrue(highlightQuery, highlightQuery.contains("Nährwerte pro 100g"))
        assertTrue(highlightQuery, highlightQuery.contains("nutrition facts per 100g"))
    }

    @Test
    fun `Gemini 4 models receive level-based thinking config and GPT-6 + Gemini 4 models have pricing`() {
        assertEquals(
            GeminiThinkingConfig(thinkingLevel = "LOW"),
            geminiThinkingConfig("gemini-4-hydrogen", AiReasoningEffort.DEFAULT),
        )
        assertEquals(
            GeminiThinkingConfig(thinkingLevel = "MINIMAL"),
            geminiThinkingConfig("gemini-4-neon", AiReasoningEffort.OFF),
        )

        fun estimateFor(providerId: String, model: String): Double =
            AiCostEstimator.estimate(
                AiUsageSample(
                    pipeline = "FOOD_RESEARCH",
                    resolutionKind = AiUsageResolutionKind.AI_CALL,
                    providerId = providerId,
                    model = model,
                    promptTokens = 1_000,
                    completionTokens = 200,
                ),
            ).first

        assertTrue(estimateFor("openai", "gpt-6-luna") > 0.0)
        assertTrue(estimateFor("exa-openai", "gpt-6-luna") > 0.0)
        assertTrue(estimateFor("openrouter", "openai/gpt-6-luna") > 0.0)
        assertTrue(estimateFor("gemini", "gemini-4-hydrogen") > 0.0)
    }

    private fun mockKtor(engine: MockEngine) = HttpClient(engine) {
        install(ContentNegotiation) { json(json) }
        expectSuccess = true
    }
}
