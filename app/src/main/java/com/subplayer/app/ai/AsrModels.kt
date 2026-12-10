package com.subplayer.app.ai

import android.content.Context
import java.io.File

/**
 * Offline ASR models for the AI subtitle pipeline (sherpa-onnx).
 *
 * The native runtime is bundled (libsherpa-onnx / libonnxruntime); only the `.onnx`
 * weights are downloaded at first use, which is why the app stays ~84MB instead of ~330MB.
 */
data class AsrModelFile(
  val name: String,
  val exactSize: Long,
  val sha256: String,
)

data class AsrModel(
  val id: String,
  val displayName: String,
  val hint: String,
  val dirName: String,
  /** HuggingFace repo that hosts the weights. */
  val repo: String,
  val revision: String,
  val files: List<AsrModelFile>,
  /** Model family, decides which sherpa config to build. */
  val family: Family,
) {
  enum class Family { SENSE_VOICE, WHISPER }

  val approxSizeMB: Int get() = (files.sumOf { it.exactSize } / (1024 * 1024)).toInt()
}

val SENSE_VOICE_MODEL = AsrModel(
  id = "sense-voice",
  displayName = "SenseVoice-Small",
  hint = "中/英/日/韩/粤，自带标点（推荐）",
  dirName = "sense-voice",
  repo = "csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-2024-07-17",
  revision = "2365baeacb507f821a0c8120fcee3d484dba7a07",
  files = listOf(
    AsrModelFile(
      name = "model.int8.onnx",
      exactSize = 239_233_841L,
      sha256 = "c71f0ce00bec95b07744e116345e33d8cbbe08cef896382cf907bf4b51a2cd51",
    ),
    AsrModelFile(
      name = "tokens.txt",
      exactSize = 315_894L,
      sha256 = "f449eb28dc567533d7fa59be34e2abca8784f771850c78a47fb731a31429a1dc",
    ),
  ),
  family = AsrModel.Family.SENSE_VOICE,
)

val WHISPER_TINY_MODEL = AsrModel(
  id = "whisper-tiny",
  displayName = "Whisper-Tiny",
  hint = "约 100MB，多语言，适合轻量设备",
  dirName = "whisper-tiny",
  repo = "csukuangfj/sherpa-onnx-whisper-tiny",
  revision = "main",
  files = listOf(
    AsrModelFile("tiny-encoder.int8.onnx", 12_937_772L, ""),
    AsrModelFile("tiny-decoder.int8.onnx", 89_855_401L, ""),
    AsrModelFile("tiny-tokens.txt", 816_730L, ""),
  ),
  family = AsrModel.Family.WHISPER,
)

/** Models the app offers, cheapest first. */
val AVAILABLE_ASR_MODELS = listOf(SENSE_VOICE_MODEL, WHISPER_TINY_MODEL)

/**
 * Owns the on-disk model directory and the download bookkeeping.
 *
 * Download itself is delegated to [ModelDownloader] so this class stays testable.
 */
class AsrModelStore(private val context: Context) {

  fun dirFor(model: AsrModel): File =
    File(File(context.filesDir, "sherpa_models"), model.dirName).apply { mkdirs() }

  fun fileFor(model: AsrModel, fileName: String): File = File(dirFor(model), fileName)

  /** True when every file exists at its expected size. */
  fun isReady(model: AsrModel): Boolean = model.files.all { spec ->
    val file = fileFor(model, spec.name)
    file.isFile && file.length() == spec.exactSize
  }

  fun missingFiles(model: AsrModel): List<AsrModelFile> = model.files.filter { spec ->
    val file = fileFor(model, spec.name)
    !file.isFile || file.length() != spec.exactSize
  }

  fun downloadedBytes(model: AsrModel): Long =
    model.files.sumOf { spec -> fileFor(model, spec.name).let { if (it.isFile) it.length() else 0L } }

  fun totalBytes(model: AsrModel): Long = model.files.sumOf { it.exactSize }

  /** HuggingFace download URL for one file of [model]. */
  fun urlFor(model: AsrModel, fileName: String): String =
    "https://huggingface.co/${model.repo}/resolve/${model.revision}/$fileName"

  fun clear(model: AsrModel) {
    dirFor(model).listFiles()?.forEach { it.delete() }
  }
}
