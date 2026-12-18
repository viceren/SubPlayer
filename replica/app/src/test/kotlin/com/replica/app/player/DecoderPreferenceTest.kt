package com.replica.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 解码档位的纯逻辑：三档循环、持久化键恢复、候选筛选/重排。 */
class DecoderPreferenceTest {

    @Test
    fun `cycles auto to hardware to software and back`() {
        assertEquals(DecoderPreference.HARDWARE, DecoderPreference.AUTO.next())
        assertEquals(DecoderPreference.SOFTWARE, DecoderPreference.HARDWARE.next())
        assertEquals(DecoderPreference.AUTO, DecoderPreference.SOFTWARE.next())
    }

    @Test
    fun `labels are chinese and distinct`() {
        assertEquals("自动", DecoderPreference.AUTO.label)
        assertEquals("硬件优先", DecoderPreference.HARDWARE.label)
        assertEquals("软件优先", DecoderPreference.SOFTWARE.label)
        assertEquals(3, DecoderPreference.entries.map { it.label }.toSet().size)
    }

    @Test
    fun `restores from persisted key and falls back to auto`() {
        assertEquals(DecoderPreference.HARDWARE, DecoderPreference.fromKey("hardware"))
        assertEquals(DecoderPreference.SOFTWARE, DecoderPreference.fromKey("software"))
        assertEquals(DecoderPreference.AUTO, DecoderPreference.fromKey("auto"))
        assertEquals(DecoderPreference.AUTO, DecoderPreference.fromKey(null))
        assertEquals(DecoderPreference.AUTO, DecoderPreference.fromKey(""))
        assertEquals(DecoderPreference.AUTO, DecoderPreference.fromKey("bogus"))
    }

    @Test
    fun `auto keeps candidate order untouched`() {
        val list = candidates()
        assertEquals(list, orderDecodersFor(DecoderPreference.AUTO, list))
    }

    @Test
    fun `hardware moves hardware decoders to the front`() {
        val ordered = orderDecodersFor(DecoderPreference.HARDWARE, candidates())
        assertEquals("c2.goldfish.h264.decoder", ordered.first().first)
        assertTrue(ordered.first().second) // hardwareAccelerated
        assertEquals(3, ordered.size)      // 保留软解兜底
    }

    @Test
    fun `software moves software-only decoders to the front`() {
        val ordered = orderDecodersFor(DecoderPreference.SOFTWARE, candidates())
        assertEquals("OMX.google.h264.decoder", ordered.first().first)
        assertTrue(ordered.first().third)
        assertEquals(3, ordered.size)
    }

    @Test
    fun `hardware falls back to full list when no hardware decoder exists`() {
        val onlySoft = candidates().filter { !it.second }
        assertEquals(onlySoft, orderDecodersFor(DecoderPreference.HARDWARE, onlySoft))
    }

    @Test
    fun `software falls back to full list when no software decoder exists`() {
        val onlyHw = candidates().filter { it.second }
        assertEquals(onlyHw, orderDecodersFor(DecoderPreference.SOFTWARE, onlyHw))
    }

    @Test
    fun `empty candidates stay empty`() {
        assertTrue(orderDecodersFor(DecoderPreference.HARDWARE, emptyList()).isEmpty())
        assertTrue(orderDecodersFor(DecoderPreference.SOFTWARE, emptyList()).isEmpty())
    }

    private fun candidates(): List<Triple<String, Boolean, Boolean>> = listOf(
        Triple("OMX.google.h264.decoder", false, true),
        Triple("c2.goldfish.h264.decoder", true, false),
        Triple("OMX.android.goldfish.h264.decoder", true, false),
    )
}
