package com.replica.core.ai

import java.io.File

/**
 * WAV（RIFF）PCM 读取：把 16-bit PCM WAV 解成 [-1, 1] 的 FloatArray，
 * 作为 sherpa-onnx `OfflineStream.acceptWaveform(samples, sampleRate)` 的输入。
 *
 * 与 [AudioTrackExtractor] 输出的 44 字节标准头兼容（16-bit、单声道，采样率保持原样）。
 * 也兼容多声道（取第 0 声道）与带额外 chunk 的 WAV（按 chunk 顺序扫描）。
 * 纯 Kotlin、无 Android 依赖，便于 JVM 单测。
 */
object WavPcmReader {

    data class Pcm(
        val samples: FloatArray,
        val sampleRate: Int,
        val channels: Int = 1,
        val bitsPerSample: Int = 16,
    ) {
        val durationSeconds: Double get() = if (sampleRate > 0) samples.size.toDouble() / sampleRate else 0.0
    }

    /** 读取文件；格式不支持或损坏时返回 null。 */
    fun read(file: File): Pcm? = runCatching { parse(file.readBytes()) }.getOrNull()

    /** 解析 WAV 字节；不支持的格式返回 null。 */
    fun parse(bytes: ByteArray): Pcm? {
        if (bytes.size < 44) return null
        if (!tagEquals(bytes, 0, "RIFF") || !tagEquals(bytes, 8, "WAVE")) return null

        var audioFormat = -1
        var channels = 0
        var sampleRate = 0
        var bitsPerSample = 0
        var dataOffset = -1
        var dataSize = 0
        var pos = 12
        while (pos + 8 <= bytes.size) {
            val id = String(bytes, pos, 4, Charsets.US_ASCII)
            val size = leInt(bytes, pos + 4)
            val body = pos + 8
            if (size < 0 || body > bytes.size) break
            when (id) {
                "fmt " -> {
                    if (size < 16) return null
                    audioFormat = leShort(bytes, body).toInt() and 0xFFFF
                    channels = leShort(bytes, body + 2).toInt() and 0xFFFF
                    sampleRate = leInt(bytes, body + 4)
                    bitsPerSample = leShort(bytes, body + 14).toInt() and 0xFFFF
                }
                "data" -> {
                    dataOffset = body
                    dataSize = minOf(size, bytes.size - body)
                }
            }
            // chunk 按 2 字节对齐
            pos = body + size + (size and 1)
            if (dataOffset >= 0 && audioFormat >= 0) break
        }
        if (audioFormat != 1) return null // 只支持未压缩 PCM
        if (channels < 1 || sampleRate <= 0) return null
        if (bitsPerSample != 16) return null
        if (dataOffset < 0 || dataSize <= 0) return null

        val frameBytes = channels * 2
        val frames = dataSize / frameBytes
        if (frames <= 0) return null
        val samples = FloatArray(frames)
        var p = dataOffset
        for (i in 0 until frames) {
            // 多声道取第 0 声道（与 AudioTrackExtractor 单声道化策略一致）
            val s = leShort(bytes, p)
            samples[i] = s / 32768f
            p += frameBytes
        }
        return Pcm(samples, sampleRate, channels, bitsPerSample)
    }

    private fun tagEquals(bytes: ByteArray, offset: Int, tag: String): Boolean {
        if (offset + tag.length > bytes.size) return false
        for (i in tag.indices) {
            if (bytes[offset + i] != tag[i].code.toByte()) return false
        }
        return true
    }

    private fun leShort(bytes: ByteArray, offset: Int): Short =
        ((bytes[offset].toInt() and 0xFF) or (bytes[offset + 1].toInt() shl 8)).toShort()

    private fun leInt(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 3].toInt() and 0xFF) shl 24)
}
