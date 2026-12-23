package com.nomi.app.data.remote.ai

import com.nomi.app.ai.model.AiProviderConfig
import com.nomi.app.ai.model.AiProviderKind
import com.nomi.app.ai.model.AiRuntimeCredential
import com.nomi.app.ai.usage.AiUsageResolutionKind
import com.nomi.app.ai.usage.AiUsageSample
import com.nomi.app.data.remote.SharedHttpClientFactory
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.ResponseException
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.timeout
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import com.nomi.app.ai.validation.AiValidationException
import java.net.URI
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.SerializationException
import okhttp3.OkHttpClient
import java.util.Locale
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class OpenAiCompatibleClient(
    val json: Json = Json {
        ignoreUnknownKeys = true
        // Models hand back null for an empty list and quote the odd number; neither is a reason
        // to lose the entry.
        isLenient = true
        coerceInputValues = true
        explicitNulls = false
        encodeDefaults = true
    },
    private val httpClient: HttpClient = HttpClient(OkHttp) {
        install(ContentNegotiation) { json(json) }
        install(HttpTimeout)
        expectSuccess = true
    },
    private val onUsageRecorded: ((AiUsageSample) -> Unit)? = null,
    private val retryDelay: suspend (Long) -> Unit = { delay(it) },
) : AutoCloseable {

    companion object {
        fun defaultJson(): Json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
            explicitNulls = false
            encodeDefaults = true
        }

        fun withSharedOkHttp(
            okHttpClient: OkHttpClient,
            onUsageRecorded: ((AiUsageSample) -> Unit)? = null,
        ): OpenAiCompatibleClient {
            val json = defaultJson()
            return OpenAiCompatibleClient(
                json = json,
                httpClient = SharedHttpClientFactory.createKtorClient(okHttpClient, json),
                onUsageRecorded = onUsageRecorded,
            )
        }
    }

    suspend fun completeJson(
        config: AiProviderConfig,
        credential: AiRuntimeCredential,
        systemPrompt: String,
        userPrompt: String,
        defaultReasoningEffort: String? = null,
        usagePipeline: String? = null,
    ): String = completeJson(
        config = config,
        credential = credential,
        systemPrompt = systemPrompt,
        userPrompt = userPrompt,
        openRouterLimits = null,
        defaultReasoningEffort = defaultReasoningEffort,
        usagePipeline = usagePipeline,
    )

    internal suspend fun completeJson(
        config: AiProviderConfig,
        credential: AiRuntimeCredential,
        systemPrompt: String,
        userPrompt: String,
        openRouterLimits: OpenRouterRequestLimits?,
        defaultReasoningEffort: String? = null,
        /** The task the call is billed to in "Usage & cost", when the request alone cannot tell. */
        usagePipeline: String? = null,
    ): String = completeResponse(
        usagePipeline = usagePipeline,
        config = config,
        credential = credential,
        messages = listOf(
            ChatMessage("system", JsonPrimitive(systemPrompt)),
            ChatMessage("user", JsonPrimitive(userPrompt)),
        ),
        maxTokens = 4_096,
        openRouterLimits = openRouterLimits,
        defaultReasoningEffort = defaultReasoningEffort,
    ).structuredContent()

    internal suspend fun completeStructuredJson(
        config: AiProviderConfig,
        credential: AiRuntimeCredential,
        systemPrompt: String,
        userPrompt: String,
        schemaName: String,
        schema: JsonObject,
        maxTokens: Int = 4_096,
        openRouterLimits: OpenRouterRequestLimits? = null,
        defaultReasoningEffort: String? = null,
    ): String = completeResponse(
        config = config,
        credential = credential,
        messages = listOf(
            ChatMessage("system", JsonPrimitive(systemPrompt)),
            ChatMessage("user", JsonPrimitive(userPrompt)),
        ),
        forcedResponseFormat = ResponseFormat(
            type = "json_schema",
            jsonSchema = JsonSchemaDefinition(name = schemaName, schema = schema),
        ),
        maxTokens = maxTokens,
        openRouterLimits = openRouterLimits,
        defaultReasoningEffort = defaultReasoningEffort,
    ).structuredContent()

    /**
     * Completes nutrition research only through a provider path with explicit live search.
     * Citation URLs come from provider metadata rather than model-authored JSON.
     */
    internal suspend fun completeWebSearchJson(
        config: AiProviderConfig,
        credential: AiRuntimeCredential,
        systemPrompt: String,
        userPrompt: String,
    ): WebSearchCompletion {
        if (config.kind == AiProviderKind.OPEN_ROUTER && !config.usesNativeWebSearch()) {
            return completeOpenRouterResponsesResearch(
                config = config,
                credential = credential,
                systemPrompt = systemPrompt,
                userPrompt = userPrompt,
            )
        }
        return completeResponse(
            config = config,
            credential = credential,
            messages = listOf(
                ChatMessage("system", JsonPrimitive(systemPrompt)),
                ChatMessage("user", JsonPrimitive(userPrompt)),
            ),
            requireWebSearch = true,
        ).webSearchCompletion()
    }

    suspend fun completeVisionJson(
        config: AiProviderConfig,
        credential: AiRuntimeCredential,
        prompt: String,
        base64Image: String,
        mediaType: String,
        maxTokens: Int? = null,
        systemPrompt: String? = null,
        imageDetail: String? = null,
        defaultReasoningEffort: String? = null,
        /** Further base64 images of the same media type, shown after the first. */
        moreImages: List<String> = emptyList(),
    ): String {
        val content = buildJsonArray {
            add(buildJsonObject {
                put("type", "text")
                put("text", prompt)
            })
            (listOf(base64Image) + moreImages).forEach { image ->
                add(buildJsonObject {
                    put("type", "image_url")
                    put("image_url", buildJsonObject {
                        put("url", "data:$mediaType;base64,$image")
                        if (imageDetail != null && config.kind != AiProviderKind.GEMINI) {
                            put("detail", imageDetail)
                        }
                    })
                })
            }
        }
        val messages = buildList {
            if (!systemPrompt.isNullOrBlank()) {
                add(ChatMessage("system", JsonPrimitive(systemPrompt)))
            }
            add(ChatMessage("user", content))
        }
        return complete(
            config = config,
            credential = credential,
            messages = messages,
            maxTokens = maxTokens,
            defaultReasoningEffort = defaultReasoningEffort,
        )
    }

    private suspend fun complete(
        config: AiProviderConfig,
        credential: AiRuntimeCredential,
        messages: List<ChatMessage>,
        maxTokens: Int? = null,
        defaultReasoningEffort: String? = null,
    ): String = completeResponse(
        config = config,
        credential = credential,
        messages = messages,
        maxTokens = maxTokens,
        defaultReasoningEffort = defaultReasoningEffort,
    ).structuredContent()

    private suspend fun completeResponse(
        config: AiProviderConfig,
        credential: AiRuntimeCredential,
        messages: List<ChatMessage>,
        requireWebSearch: Boolean = false,
        forcedResponseFormat: ResponseFormat? = null,
        maxTokens: Int? = null,
        openRouterLimits: OpenRouterRequestLimits? = null,
        defaultReasoningEffort: String? = null,
        usagePipeline: String? = null,
    ): ChatCompletionResponse {
        val requestBody = chatCompletionRequest(
            config = config,
            messages = messages,
            requireWebSearch = requireWebSearch,
            forcedResponseFormat = forcedResponseFormat,
            maxTokens = maxTokens,
            openRouterLimits = openRouterLimits,
            defaultReasoningEffort = defaultReasoningEffort,
        )
        val response = withTransientHttpRetry(config.kind.name) {
            httpClient.post(config.chatCompletionsUrl()) {
                contentType(ContentType.Application.Json)
                bearerAuth(credential.revealForRequest())
                config.extraHeaders.forEach { (name, value) -> header(name, value) }
                setBody(requestBody)
                timeout {
                    requestTimeoutMillis = config.effectiveTimeoutMillis()
                    socketTimeoutMillis = config.effectiveTimeoutMillis()
                }
            }.body<ChatCompletionResponse>()
        }
        val pipeline = usagePipeline ?: when {
            messages.any { it.content is JsonArray } -> "VISION"
            requireWebSearch -> "FOOD_RESEARCH"
            forcedResponseFormat != null -> "FOOD_RESEARCH"
            else -> "FOOD_INTERPRETATION"
        }
        onUsageRecorded?.invoke(
            AiUsageSample(
                pipeline = pipeline,
                resolutionKind = AiUsageResolutionKind.AI_CALL,
                providerId = config.kind.name.lowercase(Locale.ROOT),
                model = config.model,
                promptTokens = response.usage?.promptTokens ?: 0,
                completionTokens = answerTokens(
                    response.usage?.completionTokens,
                    response.usage?.completionTokensDetails?.reasoningTokens,
                ),
                thoughtsTokens = response.usage?.completionTokensDetails?.reasoningTokens ?: 0,
                cachedPromptTokens = response.usage?.promptTokensDetails?.cachedTokens ?: 0,
                webSearches = if (requireWebSearch && config.kind == AiProviderKind.OPEN_AI) 1 else 0,
                reportedCostUsd = response.usage?.cost,
            ),
        )
        return response
    }

    private suspend fun completeOpenRouterResponsesResearch(
        config: AiProviderConfig,
        credential: AiRuntimeCredential,
        systemPrompt: String,
        userPrompt: String,
    ): WebSearchCompletion {
        val endpoint = config.endpoint.trimEnd('/') + "/responses"
        val requestBody = openRouterResponsesResearchRequest(config, systemPrompt, userPrompt)
        val body = withTransientHttpRetry("OpenRouter") {
            httpClient.post(endpoint) {
                contentType(ContentType.Application.Json)
                bearerAuth(credential.revealForRequest())
                config.extraHeaders.forEach { (name, value) -> header(name, value) }
                setBody(requestBody)
                timeout {
                    requestTimeoutMillis = config.effectiveTimeoutMillis()
                    socketTimeoutMillis = config.effectiveTimeoutMillis()
                }
            }.body<JsonObject>()
        }
        val usage = body["usage"] as? JsonObject
        val outputDetails = usage?.get("output_tokens_details") as? JsonObject
        val reasoningTokens =
            (outputDetails?.get("reasoning_tokens") as? JsonPrimitive)?.content?.toIntOrNull() ?: 0
        onUsageRecorded?.invoke(
            AiUsageSample(
                pipeline = "FOOD_RESEARCH",
                resolutionKind = AiUsageResolutionKind.AI_CALL,
                providerId = config.kind.name.lowercase(Locale.ROOT),
                model = config.model,
                promptTokens = (usage?.get("input_tokens") as? JsonPrimitive)?.content?.toIntOrNull() ?: 0,
                completionTokens = answerTokens(
                    (usage?.get("output_tokens") as? JsonPrimitive)?.content?.toIntOrNull(),
                    reasoningTokens,
                ),
                thoughtsTokens = reasoningTokens,
                reportedCostUsd = (usage?.get("cost") as? JsonPrimitive)?.content?.toDoubleOrNull(),
            ),
        )
        return body.responsesWebCompletion(
            providerName = "OpenRouter",
            requiresFetchedBrandedSource = true,
        )
    }

    private suspend fun <T> withTransientHttpRetry(
        providerName: String,
        request: suspend () -> T,
    ): T {
        var lastFailure: ResponseException? = null
        repeat(OPENAI_TRANSIENT_HTTP_ATTEMPTS) { attempt ->
            try {
                return request()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: ResponseException) {
                if (failure.response.status.value !in OPENAI_TRANSIENT_STATUS_CODES) throw failure
                lastFailure = failure
                if (attempt < OPENAI_TRANSIENT_HTTP_ATTEMPTS - 1) {
                    val retryAfterMillis = failure.response.headers["Retry-After"]
                        ?.toLongOrNull()?.times(1_000)
                    retryDelay(transientRetryDelayMillis(attempt, retryAfterMillis))
                }
            }
        }
        val failure = checkNotNull(lastFailure)
        throw ProviderTemporarilyUnavailableException(
            providerName = providerName,
            statusCode = failure.response.status.value,
            cause = failure,
        )
    }

    override fun close() {
        httpClient.close()
    }
}

/**
 * The socket limit follows the request limit because a researching model can stay silent for
 * minutes; without it OkHttp's own ten-second read timeout would end the call first. A `null`
 * configured timeout means the request waits for as long as the provider takes.
 */
internal fun AiProviderConfig.effectiveTimeoutMillis(): Long =
    timeoutMillis ?: HttpTimeoutConfig.INFINITE_TIMEOUT_MS

private const val OPENAI_TRANSIENT_HTTP_ATTEMPTS = 3
private val OPENAI_TRANSIENT_STATUS_CODES = setOf(429, 500, 502, 503, 504)

@Serializable
internal data class ChatCompletionRequest(
    val model: String,
    val messages: List<ChatMessage>,
    val temperature: Double? = null,
    @SerialName("response_format") val responseFormat: ResponseFormat? = null,
    @SerialName("web_search_options") val webSearchOptions: WebSearchOptions? = null,
    @SerialName("max_tokens") val maxTokens: Int? = null,
    @SerialName("max_completion_tokens") val maxCompletionTokens: Int? = null,
    /** OpenRouter only: which endpoints may serve the request, including a price ceiling. */
    val provider: OpenRouterProviderPreferences? = null,
    /** OpenRouter only: how much the model may think before it answers. */
    val reasoning: OpenRouterReasoning? = null,
    /** Everyone else's spelling of the same setting; sent only when the user chose a level. */
    @SerialName("reasoning_effort") val reasoningEffort: String? = null,
)

/**
 * What an OpenRouter request may cost, enforced by OpenRouter rather than trusted to the model.
 * [maxPromptPrice] and [maxCompletionPrice] are dollars per million tokens; OpenRouter routes
 * only to endpoints at or under both and refuses the request when there is none.
 */
internal data class OpenRouterRequestLimits(
    val maxPromptPrice: Double,
    val maxCompletionPrice: Double,
    val reasoningEffort: String,
)

@Serializable
internal data class OpenRouterProviderPreferences(
    @SerialName("max_price") val maxPrice: OpenRouterMaxPrice? = null,
    /** Providers to try first, in order. Left out when empty, so OpenRouter picks. */
    val order: List<String>? = null,
    val sort: String? = null,
    @SerialName("preferred_max_latency") val preferredMaxLatency: Double? = null,
    /** Skip endpoints that would ignore the JSON schema instead of honouring it. */
    @SerialName("require_parameters") val requireParameters: Boolean? = null,
)

@Serializable
internal data class OpenRouterMaxPrice(val prompt: Double, val completion: Double)

@Serializable
internal data class OpenRouterReasoning(
    val effort: String,
    /** Reasoning is still billed, but it is not sent back: Nomi reads only the answer. */
    val exclude: Boolean = true,
)

@Serializable
internal data class OpenRouterResponsesResearchRequest(
    val model: String,
    val instructions: String,
    val input: String,
    val tools: List<OpenRouterServerTool>,
    @SerialName("max_tool_calls") val maxToolCalls: Int,
    val provider: OpenRouterProviderPreferences? = null,
    val reasoning: OpenRouterResponsesReasoning? = null,
)

@Serializable
internal data class OpenRouterResponsesReasoning(val effort: String)

@Serializable
internal data class ChatMessage(
    val role: String,
    val content: JsonElement,
)

@Serializable
internal data class ResponseFormat(
    val type: String = "json_object",
    @SerialName("json_schema") val jsonSchema: JsonSchemaDefinition? = null,
)

@Serializable
internal data class JsonSchemaDefinition(
    val name: String,
    val schema: JsonObject,
    val strict: Boolean = true,
)

@Serializable
internal data class WebSearchOptions(
    @SerialName("search_context_size") val searchContextSize: String = "high",
)

@Serializable
internal data class OpenRouterServerTool(
    val type: String,
    val parameters: OpenRouterServerToolParameters,
)

@Serializable
internal data class OpenRouterServerToolParameters(
    val engine: String,
    @SerialName("max_results") val maxResults: Int? = null,
    @SerialName("max_total_results") val maxTotalResults: Int? = null,
    @SerialName("max_uses") val maxUses: Int,
    @SerialName("search_context_size") val searchContextSize: String? = null,
    @SerialName("max_content_tokens") val maxContentTokens: Int? = null,
)

internal data class WebSearchCompletion(
    val content: String,
    val evidenceUrls: Set<String>,
    val fetchedUrls: Set<String> = emptySet(),
    val requiresFetchedBrandedSource: Boolean = false,
)

@Serializable
private data class ChatCompletionResponse(
    val choices: List<ChatChoice> = emptyList(),
    val citations: List<String>? = null,
    @SerialName("search_results") val searchResults: List<SearchResult>? = null,
    val usage: ChatUsage? = null,
)

@Serializable
private data class ChatUsage(
    @SerialName("prompt_tokens") val promptTokens: Int? = null,
    @SerialName("completion_tokens") val completionTokens: Int? = null,
    @SerialName("total_tokens") val totalTokens: Int? = null,
    @SerialName("completion_tokens_details") val completionTokensDetails: CompletionTokensDetails? = null,
    @SerialName("prompt_tokens_details") val promptTokensDetails: PromptTokensDetails? = null,
    val cost: Double? = null,
)

@Serializable
private data class CompletionTokensDetails(
    @SerialName("reasoning_tokens") val reasoningTokens: Int? = null,
)

@Serializable
private data class PromptTokensDetails(
    @SerialName("cached_tokens") val cachedTokens: Int? = null,
)

/**
 * Output tokens without the thinking. OpenAI and OpenRouter count reasoning inside the
 * completion total, while usage adds the two up, so left alone every thought was billed twice.
 */
private fun answerTokens(completionTokens: Int?, reasoningTokens: Int?): Int =
    ((completionTokens ?: 0) - (reasoningTokens ?: 0)).coerceAtLeast(0)

@Serializable
private data class ChatChoice(val message: AssistantMessage)

@Serializable
private data class AssistantMessage(
    /** A string from most providers; a list of typed parts from some compatible ones. */
    val content: JsonElement? = null,
    val annotations: List<MessageAnnotation>? = null,
)

@Serializable
private data class MessageAnnotation(
    val type: String? = null,
    @SerialName("url_citation") val urlCitation: UrlCitation? = null,
)

@Serializable
private data class UrlCitation(val url: String? = null)

@Serializable
private data class SearchResult(val url: String? = null)

/**
 * OpenRouter variants can route to endpoints with different optional-parameter support.
 * Omitting legacy `json_object` mode keeps `:free`, `:online`, and chained variants eligible;
 * Nomi's JSON-only prompts and strict app-side decoding remain authoritative.
 */
internal fun AiProviderConfig.supportsJsonObjectResponseFormat(): Boolean {
    return when (kind) {
        AiProviderKind.PERPLEXITY,
        AiProviderKind.OPEN_ROUTER,
        // Gemini reaches Nomi through the same JSON-only prompts OpenRouter's Gemini models
        // already answer correctly, so the optional mode is left out there too.
        AiProviderKind.GEMINI,
        -> false
        else -> true
    }
}

/**
 * Where a completion is posted.
 *
 * Google serves its OpenAI-compatible surface under `/openai` of the API root. The root is what
 * is stored and shown, because it is the address Google documents and the one the Exa + Gemini
 * research already uses; the extra segment is this client's business.
 */
internal fun AiProviderConfig.chatCompletionsUrl(): String {
    val root = endpoint.trimEnd('/')
    val base = if (kind == AiProviderKind.GEMINI) "$root/openai" else root
    return "$base/chat/completions"
}

/**
 * Whether this model does its own web search as part of answering.
 *
 * Sonar and OpenRouter's `:online` variants search natively through chat completions. They are
 * not Responses-API models and reject the `openrouter:web_search` / `openrouter:web_fetch`
 * server tools outright with HTTP 400, so routing them down the server-tool path fails every
 * request. They already return `citations` and `search_results`, which is the same provider
 * metadata Nomi grounds its sources on, so the ordinary chat path serves them correctly.
 */
internal fun AiProviderConfig.usesNativeWebSearch(): Boolean {
    if (kind != AiProviderKind.OPEN_ROUTER) return false
    val slug = model.trim().lowercase(Locale.ROOT)
    return slug.startsWith("perplexity/") ||
        slug.contains("sonar") ||
        // OpenRouter's ":online" suffix bolts its own search onto any model, again over chat
        // completions rather than server tools.
        slug.contains(":online")
}

/**
 * OpenRouter variants can also differ in sampling-parameter support, so let the routed endpoint
 * use its default. Direct OpenAI gpt-5, gpt-6, and o-series models likewise require their default.
 */
internal fun AiProviderConfig.supportsCustomTemperature(): Boolean {
    if (kind == AiProviderKind.OPEN_ROUTER || kind == AiProviderKind.EXA_OPEN_ROUTER) return false
    val normalized = model.trim().lowercase(Locale.ROOT).removePrefix("openai/")
    return !(normalized.startsWith("gpt-5") || normalized.startsWith("gpt-6") ||
        normalized.startsWith("o1") || normalized.startsWith("o3") || normalized.startsWith("o4"))
}

/**
 * Direct OpenAI reasoning models (gpt-5, gpt-6, o-series) expect `max_completion_tokens`
 * instead of the legacy `max_tokens` field.
 */
internal fun AiProviderConfig.usesMaxCompletionTokens(): Boolean {
    if (kind != AiProviderKind.OPEN_AI && kind != AiProviderKind.EXA_OPEN_AI) return false
    val normalized = model.trim().lowercase(Locale.ROOT).removePrefix("openai/")
    return normalized.startsWith("gpt-5") || normalized.startsWith("gpt-6") ||
        normalized.startsWith("o1") || normalized.startsWith("o3") || normalized.startsWith("o4")
}

/** Whether [model] is a known reasoning model that accepts a low-latency default reasoning effort. */
internal fun AiProviderConfig.isKnownReasoningModel(): Boolean {
    val normalized = model.trim().lowercase(Locale.ROOT).removePrefix("openai/")
    return normalized.startsWith("gpt-6") ||
        normalized.startsWith("gpt-5") ||
        normalized.startsWith("o1") ||
        normalized.startsWith("o3") ||
        normalized.startsWith("o4") ||
        normalized.startsWith("google/gemini-2.5") ||
        normalized.startsWith("google/gemini-3") ||
        normalized.startsWith("google/gemini-4") ||
        normalized.startsWith("gemini-2.5") ||
        normalized.startsWith("gemini-3") ||
        normalized.startsWith("gemini-4")
}

internal fun AiProviderConfig.isOpenRouterLuna(): Boolean =
    (kind == AiProviderKind.OPEN_ROUTER || kind == AiProviderKind.EXA_OPEN_ROUTER) &&
        model.trim().equals("openai/gpt-6-luna", ignoreCase = true)

// Luna supports none on OpenRouter. Keep the existing compatibility floor for other routes.
private fun AiProviderConfig.normalizeReasoningWireValue(wire: String?): String? {
    if (wire == null || isOpenRouterLuna()) return wire
    val normalized = model.trim().lowercase(Locale.ROOT).removePrefix("openai/")
    val rejectsNone = normalized.startsWith("gpt-6") ||
        normalized.startsWith("o1") ||
        normalized.startsWith("o3") ||
        normalized.startsWith("o4")
    return if (wire == "none" && rejectsNone) "low" else wire
}

internal fun chatCompletionRequest(
    config: AiProviderConfig,
    messages: List<ChatMessage>,
    requireWebSearch: Boolean = false,
    forcedResponseFormat: ResponseFormat? = null,
    maxTokens: Int? = null,
    openRouterLimits: OpenRouterRequestLimits? = null,
    defaultReasoningEffort: String? = null,
): ChatCompletionRequest {
    val useCompletionTokens = config.usesMaxCompletionTokens()
    val effectiveOpenRouterReasoning = when (config.kind) {
        AiProviderKind.OPEN_ROUTER -> config.normalizeReasoningWireValue(
            config.chosenReasoningEffort()
                ?: openRouterLimits?.reasoningEffort
                ?: defaultReasoningEffort?.takeIf { config.isKnownReasoningModel() },
        )
        else -> null
    }
    val effectiveReasoningEffort = if (config.takesReasoningEffortField()) {
        config.normalizeReasoningWireValue(
            config.chosenReasoningEffort()
                ?: defaultReasoningEffort?.takeIf { config.isKnownReasoningModel() },
        )
    } else null

    return ChatCompletionRequest(
        model = config.model,
        messages = messages,
        temperature = config.temperature.takeIf { config.supportsCustomTemperature() },
        responseFormat = forcedResponseFormat ?: when {
            // OpenRouter search spans providers with different structured-output constraints, so
            // its research path relies on the JSON-only prompt plus Nomi's app-side validation.
            requireWebSearch && config.kind == AiProviderKind.PERPLEXITY ->
                nutritionResearchResponseFormat()
            requireWebSearch && config.kind == AiProviderKind.OPEN_ROUTER -> null
            config.supportsJsonObjectResponseFormat() -> ResponseFormat()
            else -> null
        },
        webSearchOptions = WebSearchOptions().takeIf {
            requireWebSearch && config.kind == AiProviderKind.OPEN_AI
        },
        maxTokens = maxTokens.takeUnless { useCompletionTokens },
        maxCompletionTokens = maxTokens.takeIf { useCompletionTokens },
        provider = config.openRouterProviderPreferences(openRouterLimits),
        // The level chosen in Settings wins over the low effort research asks for by itself.
        reasoning = effectiveOpenRouterReasoning?.let { OpenRouterReasoning(effort = it) },
        reasoningEffort = effectiveReasoningEffort,
    ).also {
        require(openRouterLimits == null || config.kind == AiProviderKind.OPEN_ROUTER) {
            "OpenRouter request limits only apply to OpenRouter."
        }
        // OpenAI accepts web_search_options only on its search models and 400s otherwise.
        require(
            !requireWebSearch || config.kind != AiProviderKind.OPEN_AI ||
                config.model.contains("search", ignoreCase = true),
        ) {
            "Configure Food research with Exa + OpenAI (recommended for GPT-6 Luna) or an OpenAI " +
                "web-search model such as gpt-4o-search-preview, or use Perplexity/OpenRouter."
        }
        // Gemini on its own answers from what it already knows. Research has to cite pages, which is
        // what the Exa half of Exa + Gemini is for.
        require(!requireWebSearch || config.kind != AiProviderKind.GEMINI) {
            "Configure Food research with Exa + Gemini, which searches the web. Google Gemini " +
                "on its own cannot."
        }
    }
}

internal fun openRouterResponsesResearchRequest(
    config: AiProviderConfig,
    systemPrompt: String,
    userPrompt: String,
): OpenRouterResponsesResearchRequest {
    require(config.kind == AiProviderKind.OPEN_ROUTER)
    return OpenRouterResponsesResearchRequest(
        model = config.model,
        instructions = systemPrompt,
        input = userPrompt,
        tools = openRouterResearchTools(),
        maxToolCalls = 15,
        provider = config.openRouterProviderPreferences(limits = null),
        reasoning = config.chosenReasoningEffort()?.let(::OpenRouterResponsesReasoning),
    )
}

/** The level picked in Settings in wire form, or null when the provider default applies. */
internal fun AiProviderConfig.chosenReasoningEffort(): String? = reasoningEffort.wireValue

/**
 * Whether the plain `reasoning_effort` field may be sent. OpenRouter has its own `reasoning`
 * object, and Sonar's search models reject the field; only Perplexity's deep research takes it.
 */
private fun AiProviderConfig.takesReasoningEffortField(): Boolean = when (kind) {
    AiProviderKind.OPEN_ROUTER, AiProviderKind.EXA_OPEN_ROUTER -> false
    AiProviderKind.PERPLEXITY -> model.contains("deep-research", ignoreCase = true)
    else -> true
}

/**
 * OpenRouter's routing block: the price ceiling and schema requirement when [limits] are set,
 * and the preferred provider order whenever one is chosen. For unpinned Luna requests, prefer
 * endpoints with a recent median time to first token at or below two seconds. Slower endpoints
 * remain available for fallback.
 */
private fun AiProviderConfig.openRouterProviderPreferences(
    limits: OpenRouterRequestLimits?,
): OpenRouterProviderPreferences? {
    val order = openRouterProviderOrder.takeIf { it.isNotEmpty() && kind == AiProviderKind.OPEN_ROUTER }
    val routeLuna = kind == AiProviderKind.OPEN_ROUTER && isOpenRouterLuna() && order == null
    if (limits == null && order == null && !routeLuna) return null
    return OpenRouterProviderPreferences(
        maxPrice = limits?.let { OpenRouterMaxPrice(it.maxPromptPrice, it.maxCompletionPrice) },
        order = order,
        // Extraction emits hundreds of tokens per food. Short parser responses favor a fast start.
        sort = when {
            !routeLuna -> null
            limits != null -> "throughput"
            else -> "latency"
        },
        preferredMaxLatency = 2.0.takeIf { routeLuna },
        requireParameters = limits?.let { true },
    )
}

/**
 * OpenRouter's deprecated web plugin injects one set of snippets and cannot follow a discovered
 * product URL. Server tools let the model search again and fetch the actual manufacturer page.
 */
private fun openRouterResearchTools(): List<OpenRouterServerTool> = listOf(
    OpenRouterServerTool(
        type = "openrouter:web_search",
        parameters = OpenRouterServerToolParameters(
            engine = "exa",
            maxResults = 5,
            maxTotalResults = 15,
            maxUses = 3,
            searchContextSize = "high",
        ),
    ),
    OpenRouterServerTool(
        type = "openrouter:web_fetch",
        parameters = OpenRouterServerToolParameters(
            engine = "openrouter",
            maxUses = 6,
            maxContentTokens = 50_000,
        ),
    ),
)

private fun ChatCompletionResponse.webSearchCompletion(): WebSearchCompletion {
    val evidenceUrls = buildSet {
        citations.orEmpty().forEach { addValidWebUrl(it) }
        searchResults.orEmpty().forEach { result ->
            result.url?.let { addValidWebUrl(it) }
        }
        choices.forEach { choice ->
            choice.message.annotations.orEmpty().forEach { annotation ->
                if (annotation.type == null || annotation.type == "url_citation") {
                    annotation.urlCitation?.url?.let { addValidWebUrl(it) }
                }
            }
        }
    }
    // A response without citations is not a failure: the values are kept and labeled an
    // estimate downstream rather than costing the user their entry.
    return WebSearchCompletion(
        content = structuredContent(),
        evidenceUrls = evidenceUrls,
    )
}

/** Reads OpenRouter's Responses envelope: the pages it searched and fetched, and the answer. */
private fun JsonObject.responsesWebCompletion(
    providerName: String,
    requiresFetchedBrandedSource: Boolean,
): WebSearchCompletion {
    val output = this["output"] as? JsonArray
        ?: throw IllegalStateException("$providerName returned no Responses output")
    val evidenceUrls = linkedSetOf<String>()
    val fetchedUrls = linkedSetOf<String>()
    val contentParts = mutableListOf<String>()

    output.filterIsInstance<JsonObject>().forEach { item ->
        when ((item["type"] as? JsonPrimitive)?.content) {
            "openrouter:web_search" -> {
                val sources = (item["action"] as? JsonObject)?.get("sources") as? JsonArray
                sources.orEmpty().filterIsInstance<JsonObject>().forEach { source ->
                    (source["url"] as? JsonPrimitive)?.content?.let(evidenceUrls::addValidWebUrl)
                }
            }
            "openrouter:web_fetch" -> {
                val status = (item["status"] as? JsonPrimitive)?.content
                val httpStatus = (item["httpStatus"] as? JsonPrimitive)?.content?.toIntOrNull()
                if (status == "completed" && (httpStatus == null || httpStatus in 200..299)) {
                    val url = (item["url"] as? JsonPrimitive)?.content
                    canonicalWebUrlOrNull(url)?.let { fetchedUrl ->
                        fetchedUrls += fetchedUrl
                        evidenceUrls += fetchedUrl
                    }
                }
            }
            "message" -> {
                val parts = item["content"] as? JsonArray
                parts.orEmpty().filterIsInstance<JsonObject>().forEach { part ->
                    if ((part["type"] as? JsonPrimitive)?.content == "output_text") {
                        (part["text"] as? JsonPrimitive)?.content?.let(contentParts::add)
                        val annotations = part["annotations"] as? JsonArray
                        annotations.orEmpty().filterIsInstance<JsonObject>().forEach { annotation ->
                            val nested = annotation["url_citation"] as? JsonObject
                            val url = (annotation["url"] as? JsonPrimitive)?.content
                                ?: (nested?.get("url") as? JsonPrimitive)?.content
                            url?.let(evidenceUrls::addValidWebUrl)
                        }
                    }
                }
            }
        }
    }

    val raw = contentParts.joinToString("\n").takeIf(String::isNotBlank)
        ?: throw IllegalStateException("$providerName returned no structured Responses content")
    return WebSearchCompletion(
        content = extractJsonDocument(raw),
        evidenceUrls = evidenceUrls,
        fetchedUrls = fetchedUrls,
        requiresFetchedBrandedSource = requiresFetchedBrandedSource,
    )
}

private fun MutableSet<String>.addValidWebUrl(value: String) {
    canonicalWebUrlOrNull(value)?.let { add(it) }
}

internal fun canonicalWebUrlOrNull(value: String?): String? {
    val uri = runCatching { URI(value?.trim().orEmpty()) }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase(Locale.ROOT)
    val host = uri.host?.lowercase(Locale.ROOT)
    if (scheme !in setOf("http", "https") || host.isNullOrBlank()) return null
    val path = uri.path?.takeIf(String::isNotBlank) ?: "/"
    return runCatching {
        URI(scheme, uri.userInfo, host, uri.port, path, uri.query, null)
            .toASCIIString()
            .removeSuffix("/")
    }.getOrNull()
}

/** Decodes a search-backed response envelope for provider fixture tests. */
internal fun decodeWebSearchCompletionPayload(json: Json, payload: String): WebSearchCompletion =
    json.decodeFromString<ChatCompletionResponse>(payload).webSearchCompletion()
internal fun decodeOpenRouterResponsesResearchPayload(
    json: Json,
    payload: String,
): WebSearchCompletion = json.decodeFromString<JsonObject>(payload)
    .responsesWebCompletion(providerName = "OpenRouter", requiresFetchedBrandedSource = true)

private fun ChatCompletionResponse.structuredContent(): String {
    val raw = choices.firstOrNull()?.message?.content?.answerText()?.takeIf(String::isNotBlank)
        ?: throw UnreadableProviderAnswerException("The AI provider returned no structured content")
    return extractJsonDocument(raw)
}

private fun JsonElement.answerText(): String? = when (this) {
    is JsonPrimitive -> content.takeIf { isString }
    is JsonArray -> filterIsInstance<JsonObject>()
        .filter { part ->
            val type = (part["type"] as? JsonPrimitive)?.content
            type == null || type == "text" || type == "output_text"
        }
        .mapNotNull { part -> (part["text"] as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.content }
        .joinToString("\n")
    else -> null
}

/** An answer with nothing in it to decode. The message keeps the wording failure texts match on. */
internal class UnreadableProviderAnswerException(message: String) : IllegalStateException(message)

/**
 * Asks once more when an answer could not be read.
 *
 * A model that returned cut-off JSON, an empty message or a field of the wrong shape nearly always
 * answers properly the second time, so the user is only told about it when it happens twice.
 */
internal suspend fun <T> retryingUnreadableAnswer(request: suspend () -> T): T = try {
    request()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (error: Exception) {
    if (!error.isUnreadableAnswer()) throw error
    request()
}

private fun Throwable.isUnreadableAnswer(): Boolean =
    this is SerializationException ||
        this is UnreadableProviderAnswerException ||
        (this is AiValidationException && message?.contains("no structured", ignoreCase = true) == true)

private val THINKING_BLOCK = Regex("(?is)<think(?:ing)?>.*?</think(?:ing)?>")

/** Decodes the same response envelope used by Ktor; kept internal for provider fixture tests. */
internal fun decodeChatCompletionPayload(json: Json, payload: String): String =
    json.decodeFromString<ChatCompletionResponse>(payload).structuredContent()

/**
 * Sonar can wrap prompt-requested JSON in a Markdown fence or append citations. Select the
 * first complete JSON object while respecting quoted braces, then let kotlinx.serialization
 * perform the strict schema validation.
 */
internal fun extractJsonDocument(raw: String): String {
    // Reasoning some models print ahead of the answer can hold braces of its own.
    val content = raw.replace(THINKING_BLOCK, "").trim().removePrefix("\uFEFF")
    val start = content.indexOf('{')
    if (start < 0) return content

    var depth = 0
    var inString = false
    var escaped = false
    for (index in start until content.length) {
        when (content[index]) {
            '\\' -> if (inString) escaped = !escaped
            '"' -> {
                if (!escaped) inString = !inString
                escaped = false
            }
            '{' -> if (!inString) depth += 1
            '}' -> if (!inString) {
                depth -= 1
                if (depth == 0) return content.substring(start, index + 1)
            }
            else -> if (escaped) escaped = false
        }
    }
    return content
}
