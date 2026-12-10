package com.subplayer.app.ai

import android.content.Context
import android.net.Uri
import android.util.Log
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.HomophoneReplacerConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineSenseVoiceModelConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Offline speech-to-subtitle engine: sherpa-onnx ASR over audio extracted by
 * [LibavAudioExtractor]. Independent implementation of the pipeline described in the
 * NeoPlayer report §11.2, written against the open sherpa-onnx Kotlin/Java API.
 *
 * Pipeline: open audio → chunk (CHUNK_MS with OVERLAP_MS overlap) → recognise each chunk
 * → merge into cues → serialise as SRT.
 */
class OfflineSubtitleEngine(
  private val context: Context,
  private val store: AsrModelStore = AsrModelStore(context),
) {
  companion object {
    private const val TAG = "OfflineSubs"
    const val SAMPLE_RATE = 16_000
    private const val CHUNK_MS = 10_000L
    private const val OVERLAP_MS = 1_500L
    /** Chunks shorter than this are skipped (too little context for the model). */
    private const val MIN_CHUNK_MS = 900L
  }

  data class Cue(val startMs: Long, val endMs: Long, val text: String)

  /**
   * Transcribe [uri] into subtitle cues. [onProgress] receives 0f..1f.
   * Requires the model to be downloaded already (see [AsrModelStore.isReady]).
   */
  suspend fun transcribe(
    uri: Uri,
    model: AsrModel,
    onProgress: (Float) -> Unit = {},
  ): Result<List<Cue>> = withContext(Dispatchers.IO) {
    runCatching {
      if (!store.isReady(model)) error("模型未下载完成：${model.displayName}")
      if (!LibavAudioExtractor.isAvailable()) error(LibavAudioExtractor.unavailableMessage())

      val extractor = LibavAudioExtractor(context)
      val recognizer = createRecognizer(model)
      try {
        if (!extractor.open(uri, null)) error("无法读取音频轨")

        // Pick the best audio track: highest sample rate, then longest duration.
        val tracks = extractor.tracks()
        val best = tracks.maxWithOrNull(
          compareBy({ it.sampleRate }, { it.durationMs }),
        ) ?: error("没有可用音轨")
        extractor.selectTrack(best.index)

        val durationMs = best.durationMs.takeIf { it > 0 } ?: error("无法获取音频时长")

        val cues = mutableListOf<Cue>()
        var from = 0L
        while (from < durationMs) {
          val to = (from + CHUNK_MS).coerceAtMost(durationMs)
          if (to - from >= MIN_CHUNK_MS) {
            val samples = extractor.readWindow(from, to)
            if (samples != null && samples.isNotEmpty()) {
              val text = recognise(recognizer, samples)
              if (text.isNotBlank()) {
                val end = minOf(to, from + estimateDurationMs(text))
                cues += Cue(from, end, text.trim())
              }
            }
          }
          onProgress((to.toFloat() / durationMs).coerceIn(0f, 1f))
          from += (CHUNK_MS - OVERLAP_MS)
        }
        cues
      } finally {
        runCatching { recognizer.release() }
        runCatching { extractor.close() }
      }
    }
  }

  private fun createRecognizer(model: AsrModel): OfflineRecognizer {
    val dir = store.dirFor(model)
    val threads = if (Runtime.getRuntime().availableProcessors() >= 6) 2 else 1
    val tokensPath = File(dir, "tokens.txt").absolutePath

    // OfflineModelConfig takes 25 positional args (17 model slots + trailing options);
    // unused model slots are null and the Java constructor normalises them internally.
    val modelConfig = when (model.family) {
      AsrModel.Family.SENSE_VOICE -> OfflineModelConfig(
        null, null, null, null, null, null,
        OfflineSenseVoiceModelConfig(File(dir, "model.int8.onnx").absolutePath, "auto", true, null),
        null, null, null, null, null, null, null, null, null, null,
        "", threads, false, "cpu", "sense_voice", tokensPath, "", "",
      )
      AsrModel.Family.WHISPER -> OfflineModelConfig(
        null, null,
        OfflineWhisperModelConfig(
          File(dir, "tiny-encoder.int8.onnx").absolutePath,
          File(dir, "tiny-decoder.int8.onnx").absolutePath,
          "auto",
          "transcribe",
          -1,
          true,
          false,
        ),
        null, null, null, null, null, null, null, null, null, null, null, null, null, null,
        "", threads, false, "cpu", "whisper", tokensPath, "", "",
      )
    }

    val config = OfflineRecognizerConfig(
      FeatureConfig(SAMPLE_RATE, 80, 0f),
      modelConfig,
      HomophoneReplacerConfig(),
      "greedy_search",
      0,
      "",
      0f,
      "",
      "",
      0f,
    )
    Log.d(TAG, "creating recognizer for ${model.id} threads=$threads")
    return OfflineRecognizer(null, config)
  }

  private fun recognise(recognizer: OfflineRecognizer, samples: FloatArray): String {
    if (samples.size < SAMPLE_RATE / 10) return ""
    val stream = recognizer.createStream()
    return try {
      stream.acceptWaveform(samples, SAMPLE_RATE)
      recognizer.decode(stream)
      recognizer.getResult(stream).text.orEmpty()
        .replace(Regex("<\\|[a-z]{2,3}\\|>"), "")
        .trim()
    } catch (t: Throwable) {
      Log.e(TAG, "recognise failed", t)
      ""
    } finally {
      runCatching { stream.release() }
    }
  }

  /** Rough speaking pace: ~6 CJK chars or ~2.5 latin words per second. */
  private fun estimateDurationMs(text: String): Long {
    val cjk = text.count { it.code in 0x4E00..0x9FFF }
    val words = text.split(Regex("\\s+")).count { it.isNotBlank() }
    val seconds = if (cjk >= words) cjk / 6.0 else words / 2.5
    return (seconds * 1000).toLong().coerceIn(800L, CHUNK_MS)
  }

  /** Serialise cues as SRT; the player can attach the file as an external subtitle. */
  fun toSrt(cues: List<Cue>): String = buildString {
    cues.forEachIndexed { index, cue ->
      append(index + 1).append('\n')
      append(formatTime(cue.startMs)).append(" --> ").append(formatTime(cue.endMs)).append('\n')
      append(cue.text).append('\n')
      append('\n')
    }
  }

  fun writeSrt(cues: List<Cue>, fileName: String): File {
    val out = File(context.cacheDir, fileName)
    out.writeText(toSrt(cues), Charsets.UTF_8)
    return out
  }

  fun formatTime(ms: Long): String {
    val total = ms.coerceAtLeast(0)
    val h = total / 3_600_000
    val m = (total % 3_600_000) / 60_000
    val s = (total % 60_000) / 1000
    val milli = total % 1000
    return "%02d:%02d:%02d,%03d".format(h, m, s, milli)
  }
}
