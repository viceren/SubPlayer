package com.replica.core.ai

import io.ktor.client.HttpClient
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.request.header
import io.ktor.client.request.url
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * OpenAI 兼容的转录/翻译 provider（`/v1/audio/transcriptions` + `/v1/chat/completions`）。
 * Groq、Deepgram、Together、SiliconFlow、OpenRouter、智谱、通义等都走同一形状，
 * 只需替换 baseUrl 与默认模型名。
 *
 * 说明：多轨音频上传走 Ktor 的 `submitFormWithBinaryData`；JSON 类请求走 OkHttp，
 * 因为 Ktor 3 的请求体 DSL 在库代码里解析不稳定，OkHttp 更直接也更好测。
 */
class OpenAiCompatibleProvider(
    override val id: String,
    private val baseUrl: String,
    private val apiKeyProvider: suspend () -> String?,
    private val client: HttpClient,
    private val okHttpClient: OkHttpClient = defaultOkHttp(),
) : AiProvider {

    override val requiresApiKey: Boolean = true

    @Serializable
    private data class TranscriptionResponse(val text: String = "")

    @Serializable
    private data class VerboseResponse(val text: String = "", val segments: List<SegmentDto> = emptyList()) {
        @Serializable
        data class SegmentDto(
            val start: Double = 0.0,
            val end: Double = 0.0,
            val text: String = "",
        )
    }

    override suspend fun transcribe(request: TranscriptionRequest): TranscriptionResult {
        val key = apiKeyProvider() ?: error("provider=$id 未配置 API key")
        val file = File(request.audioPath)
        require(file.isFile) { "音频文件不存在：${request.audioPath}" }

        val response = client.submitFormWithBinaryData(
            formData = transcriptionForm(request),
        ) {
            url("$baseUrl/v1/audio/transcriptions")
            header(HttpHeaders.Authorization, "Bearer $key")
        }.bodyAsText()

        return if (request.responseFormat == "verbose_json") {
            val dto = JSON.decodeFromString(VerboseResponse.serializer(), response)
            TranscriptionResult(
                text = dto.text,
                segments = dto.segments.map { TranscriptionResult.Segment(it.start, it.end, it.text) },
            )
        } else {
            TranscriptionResult(JSON.decodeFromString(TranscriptionResponse.serializer(), response).text)
        }
    }

    override suspend fun translate(request: AiTranslationRequest): String {
        val key = apiKeyProvider() ?: error("provider=$id 未配置 API key")
        val payload = JSON.encodeToString(
            ChatRequest.serializer(),
            ChatRequest(
                model = DEFAULT_CHAT_MODEL,
                messages = listOf(
                    ChatRequest.Message("system", translatorSystemPrompt(request.glossary)),
                    ChatRequest.Message("user", request.text),
                ),
            ),
        )
        val text = postJson("$baseUrl/v1/chat/completions", key, payload)
        val parsed = JSON.decodeFromString(ChatResponse.serializer(), text)
        return parsed.choices.firstOrNull()?.message?.content?.trim().orEmpty()
    }

    private suspend fun postJson(url: String, key: String, payload: String): String =
        withContext(Dispatchers.IO) {
            val httpRequest = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $key")
                .header("Accept", "application/json")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()
            okHttpClient.newCall(httpRequest).execute().use { response ->
                if (!response.isSuccessful) error("HTTP ${response.code}: ${response.body?.string()}")
                response.body?.string().orEmpty()
            }
        }

    /** 组装 multipart 表单：抽出成独立函数，便于测试参数完整性。 */
    internal fun transcriptionForm(request: TranscriptionRequest) = formData {
        append("model", request.model)
        append("audio", File(request.audioPath).readBytes(), Headers.build {
            append(HttpHeaders.ContentDisposition, "filename=\"audio\"")
            append(HttpHeaders.ContentType, "application/octet-stream")
            append(HttpHeaders.ContentLength, File(request.audioPath).length().toString())
        })
        request.language?.let { append("language", it) }
        request.prompt?.let { append("prompt", it) }
        append("temperature", request.temperature.toString())
        append("response_format", request.responseFormat)
    }

    internal fun translatorSystemPrompt(glossary: Map<String, String>): String {
        val glossaryBlock = if (glossary.isEmpty()) {
            ""
        } else {
            "\n术语表：\n" + glossary.entries.joinToString("\n") { "${it.key} = ${it.value}" }
        }
        return "你是字幕翻译。保持时间轴与语义，只输出译文，不要解释。" + glossaryBlock
    }

    @Serializable
    private data class ChatRequest(val model: String, val messages: List<Message>) {
        @Serializable
        data class Message(val role: String, val content: String)
    }

    @Serializable
    private data class ChatResponse(val choices: List<Choice> = emptyList()) {
        @Serializable
        data class Choice(val message: Message) {
            @Serializable
            data class Message(val content: String)
        }
    }

    private companion object {
        const val DEFAULT_CHAT_MODEL = "gpt-4o-mini"

        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaTypeOrNull()

        val JSON = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

        fun defaultOkHttp(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .build()
    }
}
