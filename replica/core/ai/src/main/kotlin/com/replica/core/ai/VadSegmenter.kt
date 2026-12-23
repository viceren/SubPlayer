package com.replica.core.ai

import android.content.res.AssetManager
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import com.replica.core.common.AppLog

/**
 * 精细 VAD 分句辅助（Silero VAD，MIT，随包内置 assets/silero/silero_vad.onnx）。
 *
 * 与模型自身的 endpoint 检测（默认 2.4s 尾部静音）互补：VAD 用更短的静音阈值
 * （默认 0.4s）判定「说话结束」，让实时字幕更早、更细地切句。
 *
 * 注意：VAD 的 `acceptWaveform` 要求 512 样本（32ms @16kHz）一块；调用方
 * [accept] 自动按 512 分块喂入。
 */
class VadSegmenter(
    assets: AssetManager,
    private val threshold: Float = 0.5f,
    private val minSilenceDuration: Float = 0.4f,
    private val minSpeechDuration: Float = 0.2f,
) : AutoCloseable {

    private val vad: Vad

    init {
        val config = VadModelConfig().apply {
            sampleRate = 16000
            numThreads = 1
            provider = "cpu"
            sileroVadModelConfig = SileroVadModelConfig().apply {
                model = "silero/silero_vad.onnx"
                this.threshold = threshold
                this.minSilenceDuration = minSilenceDuration
                this.minSpeechDuration = minSpeechDuration
                windowSize = 512
                maxSpeechDuration = 20f
            }
        }
        // 模型在 APK assets 里，需传 assetManager（走 newFromAsset）
        vad = Vad(assets, config)
        AppLog.i(TAG, "Silero VAD initialized (threshold=$threshold, minSilence=$minSilenceDuration)")
    }

    /** 喂入 16kHz mono 采样，返回当前是否在说话。 */
    @Synchronized
    fun accept(samples: FloatArray): Boolean {
        var offset = 0
        while (offset + WINDOW <= samples.size) {
            vad.acceptWaveform(samples.copyOfRange(offset, offset + WINDOW))
            offset += WINDOW
        }
        return vad.isSpeechDetected()
    }

    /** 当前是否检测到语音。 */
    @Synchronized
    fun isSpeechDetected(): Boolean = vad.isSpeechDetected()

    /** 清空 VAD 状态（分句后调用，避免旧语音残留）。 */
    @Synchronized
    fun reset() = vad.reset()

    @Synchronized
    override fun close() {
        vad.release()
        AppLog.i(TAG, "Silero VAD closed")
    }

    companion object {
        const val TAG = "VadSegmenter"
        const val WINDOW = 512 // 32ms @16kHz

        /** 纯函数：给定样本数，能喂给 VAD 的完整 512 样本窗口数（余数丢弃）。 */
        fun windowCount(samples: Int): Int = if (samples <= 0) 0 else samples / 512
    }
}
