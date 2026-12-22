package com.replica.app.ui.ai

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.replica.core.ai.AsrEngine
import com.replica.core.ai.AsrModel
import com.replica.core.ai.AsrModelPackManager
import com.replica.core.ai.AudioTrackExtractor
import com.replica.core.ai.OpenAiCompatibleProvider
import com.replica.core.ai.SrtWriter
import com.replica.core.ai.TranscriptionRequest
import com.replica.core.subtitle.ApiKeyStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

/**
 * AI 字幕生成：选视频 → 抽音轨（[AudioTrackExtractor]）→ 转写 → 生成 SRT 并保存到
 * app 专属目录（可直接在播放器「从本地选择字幕」挂载）。
 *
 * 转写优先级（SPEC 10.1 端侧优先）：
 * 1. 已安装可推理的端侧模型（SenseVoice / Paraformer）→ sherpa-onnx 离线转写（无网络、无 key）；
 * 2. 否则走用户自备 key 的 OpenAI 兼容 provider（云端）。
 * 端侧转写异常且已配置 key 时回退云端。
 */
class AiSubtitleViewModel(
    private val context: Context,
    private val provider: OpenAiCompatibleProvider,
    private val keyStore: ApiKeyStore,
    private val packManager: AsrModelPackManager,
    private val onDeviceAsr: OnDeviceAsr,
) : ViewModel() {

    data class UiState(
        val busy: Boolean = false,
        val stage: String = "",
        val progress: Float = 0f,
        val srtPath: String? = null,
        val message: String? = null,
        val hasKey: Boolean = false,
        /** 已安装且可端侧推理的模型显示名；null 表示未安装。 */
        val onDeviceModel: String? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        refreshStatus()
    }

    /** 重新读取 key 与端侧模型安装状态（进入页面/从模型页返回时调用）。 */
    fun refreshStatus() {
        viewModelScope.launch {
            val model = installedOnDeviceModel()
            _state.value = _state.value.copy(
                hasKey = !keyStore.get(KEY_PROVIDER).isNullOrBlank(),
                onDeviceModel = model?.displayName,
            )
        }
    }

    private fun installedOnDeviceModel(): AsrModel? = packManager.installedModels()
        .firstOrNull { it.engine == AsrEngine.SENSE_VOICE || it.engine == AsrEngine.PARAFORMER }

    /** 从给定视频生成字幕；语言传 null 交给端侧 auto / 云端 provider 自动检测。 */
    fun generate(videoPath: String, language: String? = null) {
        if (_state.value.busy) return
        _state.value = _state.value.copy(
            busy = true, stage = "准备中…", progress = 0f, srtPath = null, message = null,
        )
        viewModelScope.launch {
            try {
                val onDevice = installedOnDeviceModel()
                val key = keyStore.get(KEY_PROVIDER)
                if (onDevice == null && key.isNullOrBlank()) {
                    _state.value = _state.value.copy(
                        busy = false, stage = "",
                        message = "未配置 OpenAI API key，也未安装端侧模型；请到「端侧字幕（模型）」下载，或填写 key",
                    )
                    return@launch
                }
                val workDir = File(context.filesDir, "ai_subtitles").apply { mkdirs() }
                val wavPath = File(workDir, "audio_${System.currentTimeMillis()}.wav").absolutePath

                _state.value = _state.value.copy(stage = "正在抽取音轨…", progress = 0f)
                val extracted = AudioTrackExtractor.extract(
                    videoPath = videoPath,
                    outputWavPath = wavPath,
                    onProgress = { fraction ->
                        _state.value = _state.value.copy(progress = fraction * 0.3f)
                    },
                )

                val result = if (onDevice != null) {
                    _state.value = _state.value.copy(stage = "正在端侧转写（${onDevice.displayName}）…", progress = 0.35f)
                    try {
                        onDeviceAsr.transcribe(
                            wavFile = extracted.wavFile,
                            model = onDevice,
                            modelDir = packManager.installedDir(onDevice),
                            language = language,
                        )
                    } catch (t: Throwable) {
                        if (key.isNullOrBlank()) throw t
                        // 端侧失败但云端可用：回退云端
                        _state.value = _state.value.copy(stage = "端侧转写失败，回退云端…", progress = 0.35f)
                        provider.transcribe(
                            TranscriptionRequest(
                                audioPath = extracted.wavFile.absolutePath,
                                language = language,
                                responseFormat = "verbose_json",
                            ),
                        )
                    }
                } else {
                    _state.value = _state.value.copy(stage = "正在云端转录…", progress = 0.35f)
                    provider.transcribe(
                        TranscriptionRequest(
                            audioPath = extracted.wavFile.absolutePath,
                            language = language,
                            responseFormat = "verbose_json",
                        ),
                    )
                }
                if (result.text.isBlank() && result.segments.isEmpty()) {
                    _state.value = _state.value.copy(
                        busy = false, stage = "", message = "转录结果为空",
                    )
                    return@launch
                }

                _state.value = _state.value.copy(stage = "正在生成 SRT…", progress = 0.95f)
                val srt = SrtWriter.toSrt(
                    result.segments.ifEmpty {
                        listOf(
                            com.replica.core.ai.TranscriptionResult.Segment(
                                0.0,
                                extracted.durationUs / 1_000_000.0,
                                result.text,
                            ),
                        )
                    },
                )
                val srtFile = File(workDir, "${File(videoPath).nameWithoutExtension}.srt")
                srtFile.writeText(srt, Charsets.UTF_8)
                runCatching { File(wavPath).delete() }

                _state.value = _state.value.copy(
                    busy = false, stage = "完成", progress = 1f,
                    srtPath = srtFile.absolutePath,
                    message = "已生成字幕：${srtFile.name}（可在播放器挂载）",
                )
            } catch (t: Throwable) {
                _state.value = _state.value.copy(
                    busy = false, stage = "", message = "生成失败：${t.message ?: "未知错误"}",
                )
            }
        }
    }

    fun consumeMessage() {
        _state.value = _state.value.copy(message = null)
    }

    private companion object {
        const val KEY_PROVIDER = "openai"
    }
}
