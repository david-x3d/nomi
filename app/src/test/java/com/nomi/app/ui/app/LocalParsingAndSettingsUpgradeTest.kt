package com.nomi.app.ui.app

import com.nomi.app.ai.model.AiProviderKind
import com.nomi.app.ai.model.ParsedFoodIntent
import com.nomi.app.ai.model.ParsedFoodItem
import com.nomi.app.ai.parsing.LocalFoodIntentParser
import com.nomi.app.ai.validation.UserQuantityResolver
import com.nomi.app.data.preferences.DEFAULT_EXA_OPENAI_MODEL
import com.nomi.app.data.preferences.ProviderPipeline
import com.nomi.app.data.preferences.ProviderSelection
import com.nomi.app.data.remote.openfoodfacts.OpenFoodFactsClient
import com.nomi.app.ui.settings.AiKeySetup
import com.nomi.app.ui.settings.AiProviderSetting
import com.nomi.app.ui.settings.SettingsUiState
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalParsingAndSettingsUpgradeTest {
    @Test
    fun `LocalFoodIntentParser handles fat percentages, deciliters, mit-with lists, number words, and newlines`() {
        val milk = LocalFoodIntentParser.parseOrNull("250 ml 1,5% Milch")
        assertNotNull(milk)
        assertEquals(250.0, milk!!.items.single().quantity!!, 0.001)
        assertEquals("ml", milk.items.single().unit)
        assertEquals("1,5% Milch", milk.items.single().name)

        val dl = LocalFoodIntentParser.parseOrNull("2,5 dl Hafermilch")
        assertNotNull(dl)
        assertEquals(2.5, dl!!.items.single().quantity!!, 0.001)
        assertEquals("dl", dl.items.single().unit)

        val meal = LocalFoodIntentParser.parseOrNull("200 g Reis mit 150 g Hähnchenbrust")
        assertNotNull(meal)
        assertEquals(2, meal!!.items.size)
        assertEquals("Reis", meal.items[0].name)
        assertEquals("Hähnchenbrust", meal.items[1].name)

        // Ingredient modifier with no quantity after 'mit' stays on the AI parser path
        assertNull(LocalFoodIntentParser.parseOrNull("250 ml Kaffee mit Milch"))

        val spoken = LocalFoodIntentParser.parseOrNull("eine Banane und zwei Eier")
        assertNotNull(spoken)
        assertEquals(2, spoken!!.items.size)
        assertEquals(1.0, spoken.items[0].quantity!!, 0.001)
        assertEquals(2.0, spoken.items[1].quantity!!, 0.001)

        val multiline = LocalFoodIntentParser.parseOrNull("100 g Haferflocken\n200 ml Milch")
        assertNotNull(multiline)
        assertEquals(2, multiline!!.items.size)
    }

    @Test
    fun `UserQuantityResolver resolves quarter fractions and deciliters deterministically`() {
        val quarter = UserQuantityResolver.reconcileParsedIntent(
            "a quarter of a 400 g pizza",
            ParsedFoodIntent(
                originalText = "a quarter of a 400 g pizza",
                items = listOf(ParsedFoodItem(name = "Pizza", quantity = 1.0, unit = "serving")),
            ),
        )
        assertEquals(100.0, quarter.items.single().quantity!!, 0.001)
        assertEquals("g", quarter.items.single().unit)

        val threeQuarters = UserQuantityResolver.reconcileParsedIntent(
            "¾ von einer 400 g Pizza",
            ParsedFoodIntent(
                originalText = "¾ von einer 400 g Pizza",
                items = listOf(ParsedFoodItem(name = "Pizza", quantity = 1.0, unit = "serving")),
            ),
        )
        assertEquals(300.0, threeQuarters.items.single().quantity!!, 0.001)

        val dlResolved = UserQuantityResolver.reconcileParsedIntent(
            "2 dl Orangensaft",
            ParsedFoodIntent(
                originalText = "2 dl Orangensaft",
                items = listOf(ParsedFoodItem(name = "Orangensaft", quantity = 2.0, unit = "dl")),
            ),
        )
        assertEquals(200.0, dlResolved.items.single().quantity!!, 0.001)
        assertEquals("ml", dlResolved.items.single().unit)
    }

    @Test
    fun `EXA_OPEN_AI routes to gpt-6-luna, shares openai primary key, and presents unified two-key setup`() {
        val selection = ProviderSelection(providerId = "exa-openai", model = DEFAULT_EXA_OPENAI_MODEL)
        assertEquals("gpt-6-luna", selection.model)

        val runtime = selection.toRuntimeConfig()
        assertEquals(AiProviderKind.EXA_OPEN_AI, runtime.kind)
        val fallback = ProviderSelection(providerId = "openai", model = "gpt-6-luna")
        assertEquals(1, smartFallbackCredentialIds(fallback, selection).size)

        fun setting(kind: AiProviderKind, primary: Boolean = false, search: Boolean = false) = AiProviderSetting(
            purpose = "Task",
            provider = kind,
            model = "gpt-6-luna",
            endpoint = "https://api.openai.com/v1",
            hasApiKey = primary && search,
            hasPrimaryApiKey = primary,
            hasSearchApiKey = search,
        )

        val openAiExaState = SettingsUiState(
            aiProviders = listOf(setting(AiProviderKind.EXA_OPEN_AI, primary = true, search = false)) +
                List(3) { setting(AiProviderKind.OPEN_AI, primary = true) } +
                setting(AiProviderKind.OPEN_AI, primary = true),
        )
        assertEquals(
            AiKeySetup.ProviderWithExa(
                readerProvider = AiProviderKind.OPEN_AI,
                hasPrimaryKey = true,
                hasExaKey = false,
            ),
            openAiExaState.aiKeySetup,
        )

        val openRouterExaState = SettingsUiState(
            aiProviders = listOf(setting(AiProviderKind.EXA_OPEN_ROUTER, primary = true, search = true)) +
                List(3) { setting(AiProviderKind.OPEN_ROUTER, primary = true) } +
                setting(AiProviderKind.OPEN_ROUTER, primary = true),
        )
        assertEquals(
            AiKeySetup.ProviderWithExa(
                readerProvider = AiProviderKind.OPEN_ROUTER,
                hasPrimaryKey = true,
                hasExaKey = true,
            ),
            openRouterExaState.aiKeySetup,
        )
    }

    @Test
    fun `OpenFoodFactsClient falls back to localized names and tolerates non-numeric nutriment strings`() = runBlocking {
        val headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
        val client = OpenFoodFactsClient(
            HttpClient(
                MockEngine {
                    respond(
                        """{
                            "code":"4000000000099",
                            "status":1,
                            "product":{
                                "product_name":"",
                                "product_name_de":"Haferdrink Barista",
                                "brands":"Oatly",
                                "nutriments":{
                                    "energy-kcal_100g":"59",
                                    "proteins_100g":"",
                                    "carbohydrates_100g":6.6,
                                    "fat_100g":"?",
                                    "salt_100g":"0.10"
                                }
                            }
                        }""",
                        HttpStatusCode.OK,
                        headers,
                    )
                },
            ) {
                install(ContentNegotiation) {
                    json(Json { ignoreUnknownKeys = true; explicitNulls = false })
                }
                expectSuccess = true
            },
        )

        val product = client.findByBarcode("4000000000099")
        assertNotNull(product)
        assertEquals("Haferdrink Barista", product!!.name)
        assertEquals(59.0, product.caloriesPer100g!!, 0.001)
        assertNull(product.proteinPer100g)
        assertEquals(6.6, product.carbohydratesPer100g!!, 0.001)
        assertNull(product.fatPer100g)
        assertTrue((product.sodiumMilligramsPer100g ?: 0.0) > 39.0)
    }
}
