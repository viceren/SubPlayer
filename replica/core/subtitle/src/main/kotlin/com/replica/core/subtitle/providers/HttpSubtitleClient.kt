package com.replica.core.subtitle.providers

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

/**
 * 四家 provider 共用的 HTTP 客户端配置：超时、JSON 忽略未知键。
 */
object HttpSubtitleClient {

    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun create(): HttpClient = HttpClient(OkHttp) {
        expectSuccess = false
        install(ContentNegotiation) { json(json) }
        install(HttpTimeout) {
            requestTimeoutMillis = 20_000
            connectTimeoutMillis = 10_000
            socketTimeoutMillis = 20_000
        }
    }

    /** 测试注入用：允许自定义 engine 的构造。 */
    fun create(block: HttpClientConfig<*>.() -> Unit): HttpClient = HttpClient(OkHttp, block)
}

/** provider 未配置 key 时抛出，UI 应提示去设置里填。 */
class MissingApiKeyException(providerId: String) :
    IllegalStateException("provider=$providerId 未配置 API key，请在字幕设置里填写")
