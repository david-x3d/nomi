package com.nomi.app.data.remote.openfoodfacts

import com.nomi.app.BuildConfig
import com.nomi.app.data.remote.SharedHttpClientFactory
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.plugins.HttpRequestRetry
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.ResponseException
import io.ktor.client.plugins.UserAgent
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.OkHttpClient

class OpenFoodFactsClient(
    private val httpClient: HttpClient = defaultHttpClient(okHttpClient = null),
    private val clock: () -> Long = System::currentTimeMillis,
) : AutoCloseable {

    private data class CachedLookup(val product: BarcodeProduct?, val expiresAtMillis: Long)

    private val cacheLock = Mutex()
    private val lookupCache = LinkedHashMap<String, CachedLookup>(32, 0.75f, true)

    companion object {
        private val offJson = Json { ignoreUnknownKeys = true; explicitNulls = false; isLenient = true }
        private const val POSITIVE_CACHE_TTL_MILLIS = 30L * 60_000L
        private const val NEGATIVE_CACHE_TTL_MILLIS = 5L * 60_000L
        private const val MAX_CACHE_ENTRIES = 64

        fun withSharedOkHttp(okHttpClient: OkHttpClient): OpenFoodFactsClient =
            OpenFoodFactsClient(httpClient = defaultHttpClient(okHttpClient))

        private fun defaultHttpClient(okHttpClient: OkHttpClient?): HttpClient {
            val configure: io.ktor.client.HttpClientConfig<*>.() -> Unit = {
                install(UserAgent) {
                    agent = "Nomi/${BuildConfig.VERSION_NAME} (Android; https://github.com/david-x3d/nomi)"
                }
                install(HttpTimeout) {
                    requestTimeoutMillis = 6_000
                    socketTimeoutMillis = 6_000
                    connectTimeoutMillis = 5_000
                }
                install(HttpRequestRetry) {
                    retryIf(maxRetries = 1) { _, response ->
                        response.status.value in 500..599 || response.status == HttpStatusCode.TooManyRequests
                    }
                    exponentialDelay(baseDelayMs = 400L)
                }
            }
            return if (okHttpClient != null) {
                SharedHttpClientFactory.createKtorClient(okHttpClient, offJson, configure)
            } else {
                HttpClient(OkHttp) {
                    install(ContentNegotiation) { json(offJson) }
                    install(HttpTimeout)
                    expectSuccess = true
                    configure()
                }
            }
        }
    }

    suspend fun findByBarcode(barcode: String): BarcodeProduct? {
        require(barcode.matches(Regex("[0-9]{8,14}"))) { "Invalid barcode" }
        val now = clock()
        cacheLock.withLock {
            val cached = lookupCache[barcode]
            if (cached != null && cached.expiresAtMillis > now) {
                return cached.product
            }
        }
        val response = try {
            httpClient.get("https://world.openfoodfacts.org/api/v2/product/$barcode.json") {
                parameter(
                    "fields",
                    "code,status,product_name,product_name_de,product_name_en,generic_name," +
                        "brands,image_front_small_url,serving_size,product_quantity_unit,nutriments",
                )
            }.body<OpenFoodFactsResponse>()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (notFound: ClientRequestException) {
            if (notFound.response.status != HttpStatusCode.NotFound) throw notFound
            cacheLookup(barcode, null, NEGATIVE_CACHE_TTL_MILLIS)
            return null
        }
        if (response.status != 1 || response.product == null) {
            cacheLookup(barcode, null, NEGATIVE_CACHE_TTL_MILLIS)
            return null
        }
        val product = response.product.toDomain(response.code ?: barcode)
        cacheLookup(
            barcode = barcode,
            product = product,
            ttlMillis = if (product != null) POSITIVE_CACHE_TTL_MILLIS else NEGATIVE_CACHE_TTL_MILLIS,
        )
        return product
    }

    private suspend fun cacheLookup(barcode: String, product: BarcodeProduct?, ttlMillis: Long) {
        cacheLock.withLock {
            if (lookupCache.size >= MAX_CACHE_ENTRIES && barcode !in lookupCache) {
                val eldest = lookupCache.keys.firstOrNull()
                if (eldest != null) lookupCache.remove(eldest)
            }
            lookupCache[barcode] = CachedLookup(product, clock() + ttlMillis)
        }
    }

    override fun close() = httpClient.close()
}

data class BarcodeProduct(
    val barcode: String,
    val name: String,
    val brand: String?,
    val imageUrl: String?,
    val servingSize: String?,
    /** `_100g` fields are per 100 ml when OFF identifies the product as a liquid. */
    val nutritionBasisUnit: String = "g",
    val caloriesPer100g: Double?,
    val proteinPer100g: Double?,
    val carbohydratesPer100g: Double?,
    val fatPer100g: Double?,
    val fiberPer100g: Double?,
    val sugarPer100g: Double? = null,
    val saturatedFatPer100g: Double? = null,
    /** Open Food Facts publishes sodium in grams; Nomi stores milligrams. */
    val sodiumMilligramsPer100g: Double? = null,
    val sourceName: String = "Open Food Facts",
    val sourceUrl: String,
)

@Serializable
private data class OpenFoodFactsResponse(
    val code: String? = null,
    val status: Int = 0,
    val product: OpenFoodFactsProduct? = null,
)

@Serializable
private data class OpenFoodFactsProduct(
    @SerialName("product_name") val productName: String? = null,
    @SerialName("product_name_de") val productNameDe: String? = null,
    @SerialName("product_name_en") val productNameEn: String? = null,
    @SerialName("generic_name") val genericName: String? = null,
    val brands: String? = null,
    @SerialName("image_front_small_url") val imageUrl: String? = null,
    @SerialName("serving_size") val servingSize: String? = null,
    @SerialName("product_quantity_unit") val productQuantityUnit: String? = null,
    val nutriments: Nutriments = Nutriments(),
) {
    fun toDomain(barcode: String): BarcodeProduct? {
        val prefersGerman = Locale.getDefault().language.equals("de", ignoreCase = true)
        val orderedNames = if (prefersGerman) {
            listOf(productNameDe, productName, productNameEn, genericName)
        } else {
            listOf(productName, productNameEn, productNameDe, genericName)
        }
        val name = orderedNames.firstNotNullOfOrNull { it?.trim()?.takeIf(String::isNotBlank) }.orEmpty()
        if (name.isBlank()) return null
        val calories = nutriments.caloriesPer100g.asFiniteDouble()
            ?: nutriments.energyKjPer100g.asFiniteDouble()?.div(KJ_PER_KCAL)
        val sodiumGrams = nutriments.sodiumGramsPer100g.asFiniteDouble()
            ?: nutriments.saltGramsPer100g.asFiniteDouble()?.div(SALT_PER_SODIUM)
        return BarcodeProduct(
            barcode = barcode,
            name = name,
            brand = brands?.trim()?.takeIf(String::isNotBlank),
            imageUrl = imageUrl,
            servingSize = servingSize,
            nutritionBasisUnit = if (productQuantityUnit.equals("ml", ignoreCase = true)) "ml" else "g",
            caloriesPer100g = calories,
            proteinPer100g = nutriments.proteinPer100g.asFiniteDouble(),
            carbohydratesPer100g = nutriments.carbohydratesPer100g.asFiniteDouble(),
            fatPer100g = nutriments.fatPer100g.asFiniteDouble(),
            fiberPer100g = nutriments.fiberPer100g.asFiniteDouble(),
            sugarPer100g = nutriments.sugarPer100g.asFiniteDouble(),
            saturatedFatPer100g = nutriments.saturatedFatPer100g.asFiniteDouble(),
            sodiumMilligramsPer100g = sodiumGrams?.times(1_000.0),
            sourceUrl = "https://world.openfoodfacts.org/product/$barcode",
        )
    }
}

/**
 * Open Food Facts occasionally serializes missing numerics as `""` or `"?"`. Decoding via
 * [JsonElement] prevents a single malformed optional field from crashing the entire product lookup.
 */
private fun JsonElement?.asFiniteDouble(): Double? {
    val raw = (this as? JsonPrimitive)?.contentOrNull?.trim() ?: return null
    if (raw.isEmpty()) return null
    return raw.replace(',', '.').toDoubleOrNull()?.takeIf(Double::isFinite)
}

@Serializable
private data class Nutriments(
    @SerialName("energy-kcal_100g") val caloriesPer100g: JsonElement? = null,
    // Some products carry only the kJ figure; `energy_100g` is always kJ on Open Food Facts.
    @SerialName("energy_100g") val energyKjPer100g: JsonElement? = null,
    @SerialName("proteins_100g") val proteinPer100g: JsonElement? = null,
    @SerialName("carbohydrates_100g") val carbohydratesPer100g: JsonElement? = null,
    @SerialName("fat_100g") val fatPer100g: JsonElement? = null,
    @SerialName("fiber_100g") val fiberPer100g: JsonElement? = null,
    @SerialName("sugars_100g") val sugarPer100g: JsonElement? = null,
    @SerialName("saturated-fat_100g") val saturatedFatPer100g: JsonElement? = null,
    @SerialName("sodium_100g") val sodiumGramsPer100g: JsonElement? = null,
    // Label salt is sodium * 2.5, so a product listing only salt still yields sodium.
    @SerialName("salt_100g") val saltGramsPer100g: JsonElement? = null,
)

private const val KJ_PER_KCAL = 4.184
private const val SALT_PER_SODIUM = 2.5
