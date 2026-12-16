package com.replica.core.ai

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

object AiHttpClient {

    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    /** 转录上传音频，超时要给足。 */
    fun create(): HttpClient = HttpClient(OkHttp) {
        expectSuccess = false
        install(ContentNegotiation) { json(json) }
        install(HttpTimeout) {
            requestTimeoutMillis = 300_000
            connectTimeoutMillis = 15_000
            socketTimeoutMillis = 300_000
        }
    }
}
