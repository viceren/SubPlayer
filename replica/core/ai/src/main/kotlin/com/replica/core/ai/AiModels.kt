package com.replica.core.ai

/** 端侧 ASR 模型包对应的 sherpa-onnx 引擎类型（决定推理配置字段）。 */
enum class AsrEngine {
    SENSE_VOICE,
    PARAFORMER,
    MOONSHINE,
    REAZON_SPEECH,
    /** 流式（实时）ASR：sherpa-onnx OnlineRecognizer / Zipformer2 CTC。 */
    STREAMING_ZIPFORMER_ZH,
}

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
    /** sherpa-onnx 官方模型包（tar.bz2）下载地址；null 表示暂无端侧模型包。 */
    val packUrl: String? = null,
    /** 模型包对应的推理引擎；null 表示暂不支持端侧推理。 */
    val engine: AsrEngine? = null,
) {

    /** 下载/落盘后的文件名。 */
    val fileName: String get() = "$id.model"
}

object AsrModelCatalog {

    val SENSE_VOICE = AsrModel(
        id = "sense-voice-zh-en-ja-ko-yue-int8",
        displayName = "SenseVoice（中英日韩粤 int8）",
        languages = setOf("zh", "en", "ja", "ko", "yue"),
        approximateBytes = 1_047_870_769,
        notes = "移动端首选，中英为主",
        packUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-2024-07-17.tar.bz2",
        engine = AsrEngine.SENSE_VOICE,
    )

    val PARAFORMER = AsrModel(
        id = "paraformer-zh-int8",
        displayName = "Paraformer（中文 int8）",
        languages = setOf("zh"),
        approximateBytes = 77_920_048,
        notes = "中文，模型包最小（约 78 MB）",
        packUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-paraformer-zh-small-2024-03-09.tar.bz2",
        engine = AsrEngine.PARAFORMER,
    )

    val MOONSHINE_TINY = AsrModel(
        id = "moonshine-tiny-en-int8",
        displayName = "Moonshine tiny（英文）",
        languages = setOf("en"),
        approximateBytes = 107_600_538,
        notes = "低功耗，适合讲座/在线视频",
        packUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-moonshine-tiny-en-int8.tar.bz2",
        engine = AsrEngine.MOONSHINE,
    )

    val REAZON_SPEECH = AsrModel(
        id = "reazonspeech-zipformer-ja-int8",
        displayName = "ReazonSpeech（日语）",
        languages = setOf("ja"),
        approximateBytes = 713_097_333,
        packUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-zipformer-ja-reazonspeech-2024-08-01.tar.bz2",
        engine = AsrEngine.REAZON_SPEECH,
    )

    /** 流式中文模型（实时字幕用）：Zipformer2 CTC int8 单文件 + tokens。 */
    val STREAMING_ZIPFORMER_ZH = AsrModel(
        id = "streaming-zipformer-zh-14m-int8",
        displayName = "中文流式识别（实时字幕）",
        languages = setOf("zh"),
        approximateBytes = 184_549_632,
        notes = "实时字幕专用，边说边出字",
        packUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-streaming-zipformer-ctc-small-2024-03-18.tar.bz2",
        engine = AsrEngine.STREAMING_ZIPFORMER_ZH,
    )

    val all: List<AsrModel> = listOf(SENSE_VOICE, PARAFORMER, MOONSHINE_TINY, REAZON_SPEECH, STREAMING_ZIPFORMER_ZH)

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
