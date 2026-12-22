package com.replica.app.ui.ai

import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineMoonshineModelConfig
import com.k2fsa.sherpa.onnx.OfflineParaformerModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineSenseVoiceModelConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import com.replica.core.ai.AsrEngine
import com.replica.core.ai.AsrModel
import com.replica.core.ai.TranscriptionResult
import com.replica.core.ai.WavPcmReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 端侧 ASR 推理：sherpa-onnx `OfflineRecognizer`（离线、无网络、无 key）。
 *
 * 输入为 [AudioTrackExtractor] 抽出的 16-bit PCM WAV（任意采样率，sherpa-onnx 内部重采样）。
 * 当前支持 SenseVoice（中英日韩粤）与 Paraformer（中文）两种单文件模型；
 * 模型目录由 [com.replica.core.ai.AsrModelPackManager] 下载解压得到
 * （`model.int8.onnx` + `tokens.txt`）。
 */
class OnDeviceAsr {

    suspend fun transcribe(
        wavFile: File,
        model: AsrModel,
        modelDir: File,
        language: String? = null,
    ): TranscriptionResult = withContext(Dispatchers.IO) {
        val engine = model.engine ?: error("该模型不支持端侧推理")
        val pcm = WavPcmReader.read(wavFile)
            ?: error("音频格式不支持（需要 16-bit PCM WAV）")
        if (pcm.samples.isEmpty()) error("音频为空")

        // assetManager 必须为 null：否则走 newFromAsset，校验只认 APK assets，文件系统模型会报 tokens 不存在。
        // null 时走 newFromFile，按绝对路径加载模型与 tokens。
        val recognizer = OfflineRecognizer(null, buildConfig(engine, modelDir, language))
        try {
            val stream = recognizer.createStream()
            try {
                stream.acceptWaveform(pcm.samples, pcm.sampleRate)
                recognizer.decode(stream)
                val result = recognizer.getResult(stream)
                val text = result.text.trim()
                val segments = if (text.isEmpty()) {
                    emptyList()
                } else {
                    listOf(TranscriptionResult.Segment(0.0, pcm.durationSeconds, text))
                }
                TranscriptionResult(text = text, segments = segments)
            } finally {
                stream.release()
            }
        } finally {
            recognizer.release()
        }
    }

    private fun buildConfig(engine: AsrEngine, modelDir: File, language: String?): OfflineRecognizerConfig {
        val mc = OfflineModelConfig().apply {
            tokens = File(modelDir, "tokens.txt").absolutePath
            numThreads = 2
            provider = "cpu"
            debug = false
        }
        when (engine) {
            AsrEngine.SENSE_VOICE -> {
                mc.senseVoice = OfflineSenseVoiceModelConfig().apply {
                    model = File(modelDir, "model.int8.onnx").absolutePath
                    // auto = 自动检测；也可传 zh/en/ja/ko/yue
                    this.language = language?.takeIf { it.isNotBlank() } ?: "auto"
                    useInverseTextNormalization = true
                }
            }
            AsrEngine.PARAFORMER -> {
                mc.paraformer = OfflineParaformerModelConfig().apply {
                    model = File(modelDir, "model.int8.onnx").absolutePath
                }
            }
            AsrEngine.MOONSHINE -> {
                mc.moonshine = OfflineMoonshineModelConfig().apply {
                    preprocessor = File(modelDir, "preprocess.onnx").absolutePath
                    encoder = File(modelDir, "encode.int8.onnx").absolutePath
                    cachedDecoder = File(modelDir, "cached_decode.int8.onnx").absolutePath
                    uncachedDecoder = File(modelDir, "uncached_decode.int8.onnx").absolutePath
                }
            }
            AsrEngine.REAZON_SPEECH -> {
                mc.transducer = OfflineTransducerModelConfig().apply {
                    encoder = File(modelDir, "encoder-epoch-99-avg-1.int8.onnx").absolutePath
                    decoder = File(modelDir, "decoder-epoch-99-avg-1.int8.onnx").absolutePath
                    joiner = File(modelDir, "joiner-epoch-99-avg-1.int8.onnx").absolutePath
                }
            }
            AsrEngine.STREAMING_ZIPFORMER_ZH -> error("流式模型请用 StreamingAsrEngine，不走文件级 OnDeviceAsr")
        }
        return OfflineRecognizerConfig().apply {
            featConfig = FeatureConfig().apply {
                sampleRate = 16000
                featureDim = 80
                dither = 0.0f
            }
            modelConfig = mc
            decodingMethod = "greedy_search"
            maxActivePaths = 4
        }
    }
}
