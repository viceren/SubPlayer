package com.replica.core.ai

/**
 * 端侧 ASR 模型目录（复刻文档 10.1）。模型文件体积大，按需下载，禁止随包发布。
 */
data class AsrModel(
    val id: String,
    val displayName: String,
    val languages: Set<String>,
    val approximateBytes: Long,
    val quantized: Boolean = true,
    val notes: String = "",
) {

    /** 下载/落盘后的文件名。 */
    val fileName: String get() = "$id.model"
}

object AsrModelCatalog {

    val SENSE_VOICE = AsrModel(
        id = "sense-voice-zh-en-ja-ko-yue-int8",
        displayName = "SenseVoice（中英日韩粤 int8）",
        languages = setOf("zh", "en", "ja", "ko", "yue"),
        approximateBytes = 940_000_000,
        notes = "移动端首选，中英为主",
    )

    val PARAFORMER = AsrModel(
        id = "paraformer-zh-int8",
        displayName = "Paraformer（中文 int8）",
        languages = setOf("zh"),
        approximateBytes = 780_000_000,
    )

    val MOONSHINE_TINY = AsrModel(
        id = "moonshine-tiny-en-int8",
        displayName = "Moonshine tiny（英文）",
        languages = setOf("en"),
        approximateBytes = 200_000_000,
        notes = "低功耗，适合讲座/在线视频",
    )

    val REAZON_SPEECH = AsrModel(
        id = "reazonspeech-zipformer-ja-int8",
        displayName = "ReazonSpeech（日语）",
        languages = setOf("ja"),
        approximateBytes = 320_000_000,
    )

    val all: List<AsrModel> = listOf(SENSE_VOICE, PARAFORMER, MOONSHINE_TINY, REAZON_SPEECH)

    /**
     * 按首选语言挑模型：先精确匹配语言集合，再退到"含英文的通用模型"。
     * 返回 null 表示该语言没有端侧模型，应引导走云端 provider。
     */
    fun bestFor(language: String): AsrModel? {
        val normalized = language.lowercase().substringBefore('-')
        return all.firstOrNull { normalized in it.languages }
            ?: all.firstOrNull { "en" in it.languages }
    }

    fun byId(id: String): AsrModel? = all.firstOrNull { it.id == id }
}

/** 翻译引擎：端侧（ML Kit）与云端（DeepL 等）统一接口。 */
interface TranslationEngine {
    val id: String
    val onDevice: Boolean
    suspend fun translate(text: String, from: String, to: String): String
}

/** 云端转录/翻译 provider；key 一律用户自备。 */
interface AiProvider {
    val id: String
    val requiresApiKey: Boolean
    suspend fun transcribe(request: TranscriptionRequest): TranscriptionResult
    suspend fun translate(request: AiTranslationRequest): String
}

data class TranscriptionRequest(
    val audioPath: String,
    val language: String? = null,
    val prompt: String? = null,
    val temperature: Double = 0.0,
    val model: String = "whisper-1",
    val responseFormat: String = "json",
)

data class TranscriptionResult(
    val text: String,
    val segments: List<Segment> = emptyList(),
) {
    data class Segment(val startSeconds: Double, val endSeconds: Double, val text: String)
}

data class AiTranslationRequest(
    val text: String,
    val from: String? = null,
    val to: String,
    val glossary: Map<String, String> = emptyMap(),
)
