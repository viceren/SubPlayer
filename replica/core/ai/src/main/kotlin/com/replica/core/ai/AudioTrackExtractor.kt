package com.replica.core.ai

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import com.replica.core.common.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 从视频容器抽取音轨，转成 16-bit PCM WAV（ASR 的标准输入，SPEC 10.2）。
 *
 * 用 Android 平台 API（MediaExtractor + MediaCodec）实现，不依赖 FFmpeg native——
 * 这样纯 Kotlin 可编译、WAV 头等纯逻辑可单测，且对 mp4/mkv/webm 等容器足够。
 * 对于刻意构造的畸形文件，抽取失败时抛 [AudioExtractException]，调用方可 fallback 到云端。
 *
 * 注意：MediaCodec 解码必须在 Android 设备上跑（JVM 单测不调用 [extract]，只测纯函数）。
 */
object AudioTrackExtractor {

    class AudioExtractException(message: String, cause: Throwable? = null) : Exception(message, cause)

    /** 抽取结果。 */
    data class Result(
        val wavFile: File,
        val sampleRate: Int,
        val channelCount: Int,
        val durationUs: Long,
        val bytesWritten: Int,
    )

    /**
     * 抽取 [videoPath] 的第一条音轨，写入 [outputWavPath]（默认同目录 `<name>.wav`）。
     * 输出固定 16-bit PCM、单声道优先（若原音轨多声道则取第 0 声道），采样率保持原样。
     */
    suspend fun extract(
        videoPath: String,
        outputWavPath: String? = null,
        onProgress: ((fraction: Float) -> Unit)? = null,
    ): Result = withContext(Dispatchers.IO) {
        val source = File(videoPath)
        require(source.isFile) { "视频文件不存在：$videoPath" }
        val out = File(outputWavPath ?: File(source.parentFile, "${source.nameWithoutExtension}.wav").absolutePath)
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(videoPath)
            val trackIndex = selectAudioTrack(extractor)
            if (trackIndex < 0) throw AudioExtractException("容器中没有音轨：$videoPath")
            val format = extractor.getTrackFormat(trackIndex)
            extractor.selectTrack(trackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME)
                ?: throw AudioExtractException("音轨缺少 MIME：$videoPath")
            val sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val channelCount = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            } else {
                1
            }
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                format.getLong(MediaFormat.KEY_DURATION)
            } else {
                0L
            }

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val bufferInfo = MediaCodec.BufferInfo()
            var pcmBytes = 0
            var sawInputEOS = false
            var sawOutputEOS = false
            var lastInputPts = 0L

            FileOutputStream(out).use { output ->
                // 先写占位头，最后回填真实 data 长度
                output.write(WAV_HEADER_PLACEHOLDER)
                while (!sawOutputEOS) {
                    if (!sawInputEOS) {
                        val inputIndex = codec.dequeueInputBuffer(TIMEOUT_US)
                        if (inputIndex >= 0) {
                            val inputBuffer = codec.getInputBuffer(inputIndex)
                            val size = if (inputBuffer != null) extractor.readSampleData(inputBuffer, 0) else -1
                            if (size < 0) {
                                codec.queueInputBuffer(
                                    inputIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                                )
                                sawInputEOS = true
                            } else {
                                val pts = extractor.sampleTime
                                lastInputPts = pts
                                codec.queueInputBuffer(inputIndex, 0, size, pts, 0)
                                extractor.advance()
                            }
                        }
                    }
                    val outputIndex = codec.dequeueOutputBuffer(bufferInfo, TIMEOUT_US)
                    if (outputIndex >= 0) {
                        val chunk = codec.getOutputBuffer(outputIndex)
                        if (chunk != null && bufferInfo.size > 0) {
                            // MediaCodec 输出的 PCM 可能是 packed 16-bit；单声道化后写小端
                            val mono = toMonoPcm16(
                                chunk, bufferInfo.offset, bufferInfo.size, channelCount,
                            )
                            output.write(mono)
                            pcmBytes += mono.size
                            if (durationUs > 0 && lastInputPts > 0) {
                                onProgress?.invoke((lastInputPts.toFloat() / durationUs).coerceIn(0f, 1f))
                            }
                        }
                        codec.releaseOutputBuffer(outputIndex, false)
                        if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) sawOutputEOS = true
                    } else if (outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        // 输出格式变化：后续按不变采样率处理（configure 时已定）
                    }
                }
                output.flush()
                // 回填 WAV 头（RIFF 长度与 data 长度）
                output.channel.position(0)
                output.write(buildWavHeader(pcmBytes, sampleRate))
            }
            if (pcmBytes <= 0) throw AudioExtractException("音轨解码后没有 PCM 数据：$videoPath")
            AppLog.i(TAG, "extracted ${source.name}: $pcmBytes bytes @ $sampleRate Hz")
            Result(out, sampleRate, 1, durationUs, pcmBytes)
        } catch (e: AudioExtractException) {
            throw e
        } catch (t: Throwable) {
            throw AudioExtractException("抽取音轨失败：${t.message}", t)
        } finally {
            runCatching { codec?.stop(); codec?.release() }
            runCatching { extractor.release() }
        }
    }

    /** 选第一条可用音轨；找不到返回 -1。 */
    internal fun selectAudioTrack(extractor: MediaExtractor): Int {
        for (i in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith("audio/")) return i
        }
        return -1
    }

    /**
     * 把解码出的 PCM 块转成单声道 16-bit 小端字节。
     * 处理两种常见布局：16-bit 单声道直接用；16-bit 多声道取第 0 声道。
     * [bytes] 必须是小端序（调用方已设置 ByteBuffer.order）。
     */
    internal fun toMonoPcm16(
        bytes: ByteBuffer,
        offset: Int,
        byteCount: Int,
        channelCount: Int,
    ): ByteArray {
        val count = byteCount / 2
        if (count <= 0) return ByteArray(0)
        val frames = if (channelCount <= 1) count else count / channelCount
        val out = ByteBuffer.allocate(frames * 2).order(ByteOrder.LITTLE_ENDIAN)
        val src = bytes.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        src.limit(offset + byteCount)
        src.position(offset)
        if (channelCount <= 1) {
            repeat(frames) { out.putShort(src.short) }
        } else {
            repeat(frames) {
                out.putShort(src.short)
                repeat(channelCount - 1) { src.short } // 丢弃其余声道
            }
        }
        return out.array()
    }

    /** 生成 44 字节标准 PCM WAV 头；[pcmBytes] 为 data 段字节数。 */
    internal fun buildWavHeader(pcmBytes: Int, sampleRate: Int): ByteArray {
        val byteRate = sampleRate * 2 // 单声道 16-bit
        return ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + pcmBytes)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)             // fmt chunk size
            putShort(1.toShort())  // PCM
            putShort(1.toShort())  // 单声道
            putInt(sampleRate)
            putInt(byteRate)
            putShort(2.toShort())  // block align
            putShort(16.toShort()) // bits per sample
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(pcmBytes)
        }.array()
    }

    private val WAV_HEADER_PLACEHOLDER = buildWavHeader(0, 16_000)
    private const val TIMEOUT_US = 10_000L
    private const val TAG = "AudioTrackExtractor"
}
