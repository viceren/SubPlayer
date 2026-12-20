package com.replica.core.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** AudioTrackExtractor 的纯逻辑单测（不依赖 Android 设备）。 */
class AudioTrackExtractorTest {

    @Test
    fun `wav header has correct riff size and fields`() {
        val header = AudioTrackExtractor.buildWavHeader(pcmBytes = 1000, sampleRate = 16000)
        assertEquals(44, header.size)
        val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals("RIFF", String(bb.array(), 0, 4, Charsets.US_ASCII))
        assertEquals(36 + 1000, bb.getInt(4))
        assertEquals("WAVE", String(bb.array(), 8, 4, Charsets.US_ASCII))
        assertEquals("fmt ", String(bb.array(), 12, 4, Charsets.US_ASCII))
        assertEquals(16, bb.getInt(16))            // fmt chunk size
        assertEquals(1, bb.getShort(20).toInt())   // PCM
        assertEquals(1, bb.getShort(22).toInt())   // mono
        assertEquals(16000, bb.getInt(24))
        assertEquals(32000, bb.getInt(28))         // byte rate = 16000 * 2
        assertEquals(2, bb.getShort(32).toInt())   // block align
        assertEquals(16, bb.getShort(34).toInt())  // bits per sample
        assertEquals("data", String(bb.array(), 36, 4, Charsets.US_ASCII))
        assertEquals(1000, bb.getInt(40))
    }

    @Test
    fun `mono pcm16 passes samples through unchanged`() {
        val src = ByteBuffer.allocateDirect(8).order(ByteOrder.LITTLE_ENDIAN)
        shortArrayOf(100, -200, 300, -400).forEach { src.putShort(it) }
        val out = AudioTrackExtractor.toMonoPcm16(src, offset = 0, byteCount = 8, channelCount = 1)
        assertEquals(8, out.size)
        val result = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(100.toShort(), result.short)
        assertEquals((-200).toShort(), result.short)
        assertEquals(300.toShort(), result.short)
        assertEquals((-400).toShort(), result.short)
    }

    @Test
    fun `stereo pcm16 keeps only first channel`() {
        val src = ByteBuffer.allocateDirect(16).order(ByteOrder.LITTLE_ENDIAN)
        // 4 帧立体声：左声道 L0..L3，右声道 R0..R3
        shortArrayOf(11, 101, 22, 102, 33, 103, 44, 104).forEach { src.putShort(it) }
        val out = AudioTrackExtractor.toMonoPcm16(src, offset = 0, byteCount = 16, channelCount = 2)
        assertEquals(8, out.size)
        val result = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(11.toShort(), result.short)
        assertEquals(22.toShort(), result.short)
        assertEquals(33.toShort(), result.short)
        assertEquals(44.toShort(), result.short)
    }

    @Test
    fun `empty and tiny chunks return empty arrays`() {
        val src = ByteBuffer.allocateDirect(2).order(ByteOrder.LITTLE_ENDIAN)
        src.putShort(7)
        assertTrue(AudioTrackExtractor.toMonoPcm16(src, offset = 0, byteCount = 0, channelCount = 1).isEmpty())
        // 单声道但 size 为奇数（1 字节）也视为无完整采样
        assertTrue(AudioTrackExtractor.toMonoPcm16(src, offset = 0, byteCount = 1, channelCount = 1).isEmpty())
    }
}
