package com.replica.core.ai

import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineZipformer2CtcModelConfig
import com.replica.core.common.AppLog
import java.io.File

/** 把 16-bit PCM（小端 ShortArray，单声道）归一化为 [-1, 1] FloatArray。 */
fun pcm16ToFloat(samples: ShortArray, frames: Int = samples.size): FloatArray {
    val count = minOf(frames, samples.size).coerceAtLeast(0)
    val out = FloatArray(count)
    for (i in 0 until count) out[i] = samples[i] / 32768f
    return out
}

/**
 * 流式 ASR 引擎（实时字幕用）：sherpa-onnx `OnlineRecognizer`（Zipformer2 CTC）。
 *
 * 与文件级 [com.replica.app.ui.ai.OnDeviceAsr] 不同，这里按 16kHz PCM 音频块
 * `acceptWaveform` 逐段喂入，`decode` 后可 `getResult` 拿到当前部分转写文本，
 * `isEndpoint` 检测静音分段。麦克风采集由上层前台服务负责，本类只做识别。
 *
 * 所有 native 调用集中在此，且 assetManager 传 null（走 newFromFile 读文件系统模型）。
 */
class StreamingAsrEngine(
    private val modelDir: File,
) : AutoCloseable {

    private var recognizer: OnlineRecognizer? = null
    private var stream: com.k2fsa.sherpa.onnx.OnlineStream? = null
    /**
     * 喂入样本缓冲：模型 metadata 要求每次 decode 至少 45 帧（10ms/帧 = 450ms = 7200 样本 @16kHz），
     * 按此对齐后再交给 native（实测较小块会触发 features.cc `0 + 45 > N` 并退出）。
     */
    private var pending = FloatArray(0)

    /** 初始化引擎（创建 recognizer + stream）。重复调用幂等。 */
    @Synchronized
    fun start() {
        if (recognizer != null) return
        val config = buildConfig(modelDir)
        recognizer = try {
            OnlineRecognizer(null, config)
        } catch (t: Throwable) {
            // native 校验失败时不打印完整 config 很难定位（logcat 常被系统日志淹没）
            AppLog.e(TAG, "create OnlineRecognizer failed. config=${config}\nfiles=${modelDir.listFiles()?.map { "${it.name}:${it.length()}" }}", t)
            throw t
        }
        stream = recognizer!!.createStream("")
        AppLog.i(TAG, "streaming ASR started: ${modelDir.absolutePath}")
    }

    /** 喂入 16kHz mono Float 采样块。返回是否触发了端点（一句话结束）。 */
    @Synchronized
    fun accept(samples: FloatArray, sampleRate: Int): Boolean {
        val r = recognizer ?: return false
        val s = stream ?: return false
        if (sampleRate != 16000) return false
        pending += samples
        val chunkSamples = 8000 // 500ms @16kHz；45 帧需约 450ms 采样（实测 7200 只得 44 帧）
        if (pending.size < chunkSamples) return false
        val feedLen = (pending.size / chunkSamples) * chunkSamples
        val feed = pending.copyOfRange(0, feedLen)
        pending = pending.copyOfRange(feedLen, pending.size)
        s.acceptWaveform(feed, sampleRate)
        r.decode(s)
        return r.isEndpoint(s)
    }

    /** 当前部分转写文本（可能包含尚未稳定的尾部）。 */
    @Synchronized
    fun currentText(): String = recognizer?.let { r ->
        stream?.let { s -> r.getResult(s).text.trim() }
    } ?: ""

    /** 一句话结束：取结果并重置流，供下一段识别。 */
    @Synchronized
    fun resetOnEndpoint(): String {
        val r = recognizer ?: return ""
        val s = stream ?: return ""
        val text = r.getResult(s).text.trim()
        r.reset(s)
        return text
    }

    @Synchronized
    override fun close() {
        stream?.release()
        stream = null
        recognizer?.release()
        recognizer = null
        AppLog.i(TAG, "streaming ASR closed")
    }

    private fun buildConfig(dir: File): OnlineRecognizerConfig {
        val model = OnlineModelConfig().apply {
            tokens = File(dir, "tokens.txt").absolutePath
            numThreads = 2 // 必须 >=1，否则 sherpa-onnx 校验失败（newFromFile 抛 Invalid OnlineRecognizerConfig）
            zipformer2Ctc = OnlineZipformer2CtcModelConfig().apply {
                model = File(dir, "ctc-epoch-30-avg-3-chunk-16-left-128.int8.onnx").absolutePath
            }
        }
        return OnlineRecognizerConfig().apply {
            featConfig = FeatureConfig().apply {
                sampleRate = 16000
                featureDim = 80
                dither = 0.0f
            }
            modelConfig = model
            enableEndpoint = true
            decodingMethod = "greedy_search"
            maxActivePaths = 4
        }
    }

    private companion object {
        const val TAG = "StreamingAsrEngine"
    }
}
