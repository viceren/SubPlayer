package com.replica.app.ui.clip

import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import com.replica.core.common.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer

/**
 * 无转码视频裁剪（SPEC「剪辑导出」精简实现）：MediaExtractor 读 sample → MediaMuxer 写片段。
 * 不做重编码，速度快、画质无损；起点会回退到最近的关键帧以保证可解码。
 *
 * 注意：输出质量与可裁剪精度依赖源文件的关键帧间隔（GOP）。
 */
object ClipExporter {

    class ClipException(message: String, cause: Throwable? = null) : Exception(message, cause)

    data class ClipRequest(
        val sourcePath: String,
        val outputPath: String,
        val startMs: Long,
        val endMs: Long,
    )

    data class ClipResult(
        val outputFile: File,
        val sizeBytes: Long,
        val durationMs: Long,
    )

    suspend fun clip(request: ClipRequest): ClipResult = withContext(Dispatchers.IO) {
        val source = File(request.sourcePath)
        require(source.isFile) { "源文件不存在：${request.sourcePath}" }
        require(request.endMs > request.startMs) { "结束时间必须大于开始时间" }
        val startUs = request.startMs * 1000L
        val endUs = request.endMs * 1000L

        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            extractor.setDataSource(request.sourcePath)
            val trackCount = extractor.trackCount
            val trackFormats = mutableListOf<MediaFormat>()
            val trackIndexMap = mutableMapOf<Int, Int>() // extractor track -> muxer track
            for (i in 0 until trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (!mime.startsWith("video/") && !mime.startsWith("audio/")) continue
                extractor.selectTrack(i)
                trackFormats += format
            }
            if (trackFormats.isEmpty()) throw ClipException("容器中没有可裁剪的音视频轨")

            muxer = MediaMuxer(request.outputPath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            for (i in 0 until trackCount) {
                // 只为已 select 的轨添加；用 mime 过滤与上面保持一致
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (!mime.startsWith("video/") && !mime.startsWith("audio/")) continue
                val outIndex = muxer.addTrack(format)
                trackIndexMap[i] = outIndex
            }
            muxer.start()

            val buffer = ByteBuffer.allocateDirect(256 * 1024)
            val info = android.media.MediaCodec.BufferInfo()
            var lastPtsUs = 0L
            // 全轨统一从 startUs 前最近关键帧开始复制
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            while (true) {
                val sampleTrack = extractor.sampleTrackIndex
                if (sampleTrack < 0) break // EOS
                val pts = extractor.sampleTime
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                val outTrack = trackIndexMap[sampleTrack]
                if (outTrack != null && pts in startUs..endUs) {
                    info.set(0, size, pts - startUs, extractor.sampleFlags)
                    buffer.position(0)
                    buffer.limit(size)
                    muxer.writeSampleData(outTrack, buffer, info)
                    lastPtsUs = maxOf(lastPtsUs, pts)
                }
                extractor.advance()
            }
            muxer.stop()
            muxer.release()
            muxer = null

            val out = File(request.outputPath)
            if (!out.exists() || out.length() <= 0) throw ClipException("导出文件为空")
            AppLog.i(TAG, "clip done: ${out.length()} bytes, lastPts=${lastPtsUs / 1000}ms")
            ClipResult(out, out.length(), request.endMs - request.startMs)
        } catch (e: ClipException) {
            throw e
        } catch (t: Throwable) {
            throw ClipException("裁剪失败：${t.message}", t)
        } finally {
            runCatching { muxer?.release() }
            runCatching { extractor.release() }
        }
    }

    /** 纯函数：判断 sample 的 pts 是否落在裁剪区间内（含边界）。 */
    internal fun inRange(ptsUs: Long, startUs: Long, endUs: Long): Boolean =
        ptsUs >= startUs && ptsUs <= endUs

    /** 纯函数：把绝对 pts 转成相对于起点的 pts。 */
    internal fun relativePts(ptsUs: Long, startUs: Long): Long =
        (ptsUs - startUs).coerceAtLeast(0L)

    private const val TAG = "ClipExporter"
}
