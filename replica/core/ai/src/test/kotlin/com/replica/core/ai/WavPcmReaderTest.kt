package com.replica.core.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class WavPcmReaderTest {

    private fun wavBytes(samples: ShortArray, sampleRate: Int = 16000, channels: Int = 1, bits: Int = 16): ByteArray {
        val data = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        samples.forEach { data.putShort(it) }
        val pcm = data.array()
        val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray())
        h.putInt(36 + pcm.size)
        h.put("WAVE".toByteArray())
        h.put("fmt ".toByteArray())
        h.putInt(16)
        h.putShort(1)
        h.putShort(channels.toShort())
        h.putInt(sampleRate)
        h.putInt(sampleRate * channels * 2)
        h.putShort((channels * 2).toShort())
        h.putShort(bits.toShort())
        h.put("data".toByteArray())
        h.putInt(pcm.size)
        return h.array() + pcm
    }

    @Test
    fun `parses 16 bit mono pcm`() {
        val pcm = WavPcmReader.parse(wavBytes(shortArrayOf(0, 16384, -16384, 32767), 16000))
        assertNotNull(pcm)
        assertEquals(16000, pcm!!.sampleRate)
        assertEquals(1, pcm.channels)
        assertEquals(4, pcm.samples.size)
        assertEquals(0f, pcm.samples[0], 1e-6f)
        assertEquals(0.5f, pcm.samples[1], 1e-4f)
        assertEquals(-0.5f, pcm.samples[2], 1e-4f)
        assertEquals(1f, pcm.samples[3], 1e-4f)
        assertEquals(0.00025, pcm.durationSeconds, 1e-9)
    }

    @Test
    fun `stereo takes first channel`() {
        // 交错 L,R,L,R → 取 L
        val pcm = WavPcmReader.parse(wavBytes(shortArrayOf(1000, 9000, 2000, 8000), 8000, channels = 2))
        assertNotNull(pcm)
        assertEquals(2, pcm!!.samples.size)
        assertEquals(1000 / 32768f, pcm.samples[0], 1e-6f)
        assertEquals(2000 / 32768f, pcm.samples[1], 1e-6f)
    }

    @Test
    fun `rejects non wav and unsupported formats`() {
        assertNull(WavPcmReader.parse(ByteArray(100)))
        assertNull(WavPcmReader.parse(ByteArray(10)))
        // 8-bit PCM 不支持
        assertNull(WavPcmReader.parse(wavBytes(shortArrayOf(0, 1), 16000, bits = 8)))
        // 截断的 data 也不崩溃（只取可用部分或 null）
        val valid = wavBytes(shortArrayOf(1, 2, 3), 16000)
        assertNotNull(WavPcmReader.parse(valid))
        assertTrue(WavPcmReader.parse(valid.copyOf(valid.size - 4)) != null)
    }

    @Test
    fun `ignores extra chunks before data`() {
        // 在 fmt 与 data 之间插入 LIST chunk
        val base = wavBytes(shortArrayOf(100, 200), 16000)
        val extra = ByteArray(12)
        val list = ByteBuffer.wrap(extra).order(ByteOrder.LITTLE_ENDIAN)
        list.put("LIST".toByteArray()); list.putInt(4); list.putInt(0)
        val withList = base.copyOfRange(0, 36) + extra + base.copyOfRange(36, base.size)
        // 修正 RIFF 长度
        val size = ByteBuffer.wrap(withList).order(ByteOrder.LITTLE_ENDIAN).apply { putInt(4, withList.size - 8) }
        val pcm = WavPcmReader.parse(withList)
        assertNotNull(pcm)
        assertEquals(2, pcm!!.samples.size)
    }
}
