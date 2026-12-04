package com.nomi.app.data.remote

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Protocol

/**
 * Process-wide OkHttp foundation shared across AI, Exa, and Open Food Facts clients.
 *
 * Sharing one preconfigured [OkHttpClient] pools HTTP/2 sockets, TLS sessions, and dispatcher
 * threads across every network client instead of spinning up separate pools per service.
 */
object SharedHttpClientFactory {
    fun createOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(12, 5, TimeUnit.MINUTES))
        .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
        .connectTimeout(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    fun createKtorClient(
        okHttpClient: OkHttpClient,
        json: Json,
        configure: io.ktor.client.HttpClientConfig<*>.() -> Unit = {},
    ): HttpClient = HttpClient(OkHttp) {
        engine {
            preconfigured = okHttpClient
        }
        install(ContentNegotiation) { json(json) }
        install(HttpTimeout)
        expectSuccess = true
        configure()
    }
}
