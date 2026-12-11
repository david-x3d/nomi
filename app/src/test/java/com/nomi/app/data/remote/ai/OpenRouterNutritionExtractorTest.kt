package com.nomi.app.data.remote.ai

import com.nomi.app.ai.model.AiProviderConfig
import com.nomi.app.ai.model.AiProviderKind
import com.nomi.app.ai.model.AiRuntimeCredential
import com.nomi.app.ai.model.AiReasoningEffort
import com.nomi.app.ai.parsing.LocalFoodIntentParser
import com.nomi.app.ai.validation.AiValidationException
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
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenRouterNutritionExtractorTest {
    private val responseHeaders = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
    private val config = AiProviderConfig(
        kind = AiProviderKind.EXA_OPEN_ROUTER,
        endpoint = "https://openrouter.ai/api/v1",
        model = "z-ai/glm-5.3-flash",
        timeoutMillis = 5_000,
    )

    @Test
    fun `short Luna interpretation requests prefer low latency and preserve explicit reasoning`() = runBlocking {
        val bodies = mutableListOf<String>()
        val engine = MockEngine { request ->
            bodies += (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
            val answer = """{"originalText":"green apple","items":[{"name":"green apple"}]}"""
            respond("""{"choices":[{"message":{"content":${JsonPrimitive(answer)}}}]}""", headers = responseHeaders)
        }
        client(engine).use { client ->
            val luna = config.copy(kind = AiProviderKind.OPEN_ROUTER, model = "openai/gpt-6-luna")
            val key = { AiRuntimeCredential.from("test") }
            for (choice in listOf(luna, luna.copy(reasoningEffort = AiReasoningEffort.HIGH))) {
                val provider = OpenAiCompatibleProviders(client, choice, key, choice, key, choice, key, choice, key)
                assertEquals("green apple", provider.parseFood("green apple").items.single().name)
            }
        }
        assertEquals(2, bodies.size)
        assertTrue(bodies.first().contains("\"sort\":\"latency\""))
        assertTrue(bodies.first().contains("\"effort\":\"none\""))
        assertTrue(bodies.last().contains("\"effort\":\"high\""))
    }

    @Test
    fun `Luna uses one extraction for measured or counted food and preserves the source and serving math`() = runBlocking {
        val luna = config.copy(model = "openai/gpt-6-luna")
        val key = AiRuntimeCredential.from("test")
        val label = "Oreo per 100 g: 474 kcal, protein 5 g, carbs 68 g, fat 19 g. One piece weighs 11.3 g."
        val conversion = """{"sourceUnit":"piece","sourceUnitWeightGrams":11.3,"sourceUnitVolumeMl":null,
            "sourceServingGramsEquivalent":null,"loggedServingGramsEquivalent":null,"resolvedVolumeMl":null,
            "sourcePackageQuantity":null,"sourcePackageUnit":null}"""
        var requests = 0
        val reader = extractor(MockEngine { request ->
            val body = (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
            val schema = Json.parseToJsonElement(body).jsonObject.getValue("response_format").jsonObject
                .getValue("json_schema").jsonObject.getValue("schema").jsonObject
            val props = schema.getValue("properties").jsonObject.getValue("items").jsonObject
                .getValue("items").jsonObject.getValue("properties").jsonObject
            assertFalse("sourceUnitWeightGrams" in props)
            assertTrue("sourceUnitWeightGrams" in props.getValue("conversion").jsonObject.getValue("properties").jsonObject)
            val details = if (requests++ == 0) "null" else conversion
            val result = """{"items":[{"name":"Oreo","brand":"Oreo","calories":474,"proteinGrams":5,
                "carbohydrateGrams":68,"fatGrams":19,"calorieExplanation":"Mostly carbs and fat.",
                "fiberGrams":null,"sugarGrams":null,"saturatedFatGrams":null,"sodiumMilligrams":null,
                "sourceId":"exa-1","supportingSourceIds":[],"sourceProductName":"Oreo","sourceServingQuantity":100,
                "sourceServingUnit":"g","nutritionBasis":"PER_100_G","sourceBasisText":"per 100 g","sourceCountry":null,
                "isEstimate":false,"uncertaintyPercent":null,"confidence":0.95,"assumptions":[],"conversion":$details}],
                "overallConfidence":0.95,"error":null}"""
            respond("""{"choices":[{"message":{"content":${JsonPrimitive(result)}}}]}""", headers = responseHeaders)
        })
        val url = "https://oreo.test/product"
        val provider = ExaGeminiNutritionProvider(
            exaSearch = ExaNutritionSearchGateway { _, _, _, _, _ ->
                ExaSearchResponse(results = listOf(ExaSearchResult("Oreo", url, highlights = listOf(label))))
            },
            geminiExtractor = reader,
            exaCredential = { key },
            geminiConfig = luna,
            geminiCredential = { key },
        )
        for ((text, expected) in listOf("Oreo 50g" to 237.0, "2 Oreo" to 107.124)) {
            val result = provider.researchNutrition(requireNotNull(LocalFoodIntentParser.parseOrNull(text))).items.single()
            assertEquals(expected, result.calories, 0.001)
            assertFalse(result.isEstimate)
            assertEquals(url, result.sourceUrl)
        }
        assertEquals(2, requests)
    }

    @Test
    fun `Luna favors throughput and skips reasoning unless settings request it`() = runBlocking {
        val requests = mutableListOf<String>()
        val reader = extractor(MockEngine { request ->
            requests += (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
            respond("""{"choices":[{"message":{"content":"{\"items\":[]}"}}]}""", HttpStatusCode.OK, responseHeaders)
        })
        val luna = config.copy(model = "openai/gpt-6-luna")
        for (choice in listOf(
            luna, luna.copy(reasoningEffort = AiReasoningEffort.OFF),
            luna.copy(reasoningEffort = AiReasoningEffort.HIGH, openRouterProviderOrder = listOf("openai")),
        )) {
            reader.extract(choice, AiRuntimeCredential.from("test"), "system", "meal")
        }
        requests.forEach {
            assertTrue(it, it.contains("\"max_price\":{\"prompt\":1.0,\"completion\":5.0}"))
            assertTrue(it, it.contains("\"require_parameters\":true"))
            assertTrue(it, it.contains("\"type\":\"json_schema\""))
        }
        requests.take(2).forEach {
            assertTrue(it, it.contains("\"sort\":\"throughput\""))
            assertTrue(it, it.contains("\"preferred_max_latency\":2.0"))
            assertTrue(it, it.contains("\"effort\":\"none\""))
        }
        assertTrue(requests.last().contains("\"effort\":\"high\""))
        assertTrue(requests.last().contains("\"order\":[\"openai\"]"))
        assertFalse(requests.last().contains("\"sort\""))
        assertFalse(requests.last().contains("preferred_max_latency"))
    }

    @Test
    fun `reads the extraction contract through OpenRouter under its cost limits`() = runBlocking {
        var body = ""
        val engine = MockEngine { request ->
            assertEquals("https://openrouter.ai/api/v1/chat/completions", request.url.toString())
            assertEquals("Bearer openrouter-secret", request.headers[HttpHeaders.Authorization])
            body = (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
            respond(
                """{"choices":[{"message":{"content":"{\"items\":[],\"overallConfidence\":null,\"error\":\"no source\"}"}}]}""",
                HttpStatusCode.OK,
                responseHeaders,
            )
        }

        val result = extractor(engine).extract(
            config = config,
            credential = AiRuntimeCredential.from("openrouter-secret"),
            systemPrompt = "Return JSON.",
            userPrompt = "Extract nutrition.",
        )

        assertEquals("no source", result.error)
        assertTrue(body, body.contains("\"model\":\"z-ai/glm-5.3-flash\""))
        assertTrue(body, body.contains("\"type\":\"json_schema\""))
        assertTrue(body, body.contains("\"name\":\"nomi_nutrition_extraction\""))
        assertTrue(body, body.contains("\"sourceBasisText\""))
        assertTrue(body, body.contains("\"max_price\":{\"prompt\":1.0,\"completion\":5.0}"))
        assertTrue(body, body.contains("\"require_parameters\":true"))
        assertTrue(body, body.contains("\"max_tokens\":8000"))
        assertTrue(body, body.contains("\"reasoning\":{\"effort\":\"low\""))
        // The routed endpoint may not accept a custom temperature.
        assertFalse(body, body.contains("temperature"))
        // With no preferred provider, OpenRouter picks the endpoint.
        assertFalse(body, body.contains("\"order\""))
    }

    @Test
    fun `a preferred provider is asked first and others stay as fallbacks`() = runBlocking {
        var body = ""
        val engine = MockEngine { request ->
            body = (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
            respond(
                """{"choices":[{"message":{"content":"{\"items\":[]}"}}]}""",
                HttpStatusCode.OK,
                responseHeaders,
            )
        }

        extractor(engine).extract(
            config = config.copy(openRouterProviderOrder = listOf("baseten")),
            credential = AiRuntimeCredential.from("openrouter-secret"),
            systemPrompt = "Return JSON.",
            userPrompt = "Extract nutrition.",
        )

        assertTrue(body, body.contains("\"order\":[\"baseten\"]"))
        assertTrue(body, body.contains("\"max_price\""))
        assertFalse(body, body.contains("allow_fallbacks"))
    }

    @Test
    fun `a model outside the price ceiling is refused with a sentence about the model choice`() {
        val engine = MockEngine {
            respond(
                """{"error":{"message":"No endpoints found matching your data policy and parameters","code":404}}""",
                HttpStatusCode.NotFound,
                responseHeaders,
            )
        }

        val error = assertThrows(AiValidationException::class.java) {
            runBlocking {
                extractor(engine).extract(
                    config = config.copy(model = "anthropic/claude-sonnet-5.5"),
                    credential = AiRuntimeCredential.from("openrouter-secret"),
                    systemPrompt = "Return JSON.",
                    userPrompt = "Extract nutrition.",
                )
            }
        }

        assertEquals(OPENROUTER_RESEARCH_MODEL_REFUSED, error.message)
    }

    private fun extractor(engine: MockEngine) = OpenRouterNutritionExtractor(client(engine))

    private fun client(engine: MockEngine): OpenAiCompatibleClient {
        val json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
            encodeDefaults = true
        }
        return OpenAiCompatibleClient(
            json = json,
            httpClient = HttpClient(engine) {
                install(ContentNegotiation) { json(json) }
                expectSuccess = true
            },
        )
    }
}
