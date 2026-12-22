package com.replica.core.ai

import org.junit.Assert.assertEquals
import org.junit.Test

class StreamingAsrEngineTest {

    @Test
    fun `pcm16ToFloat normalizes and respects frame count`() {
        val pcm = shortArrayOf(0, 16384, -16384, 32767, -32768)
        val out = pcm16ToFloat(pcm)
        assertEquals(5, out.size)
        assertEquals(0f, out[0], 1e-6f)
        assertEquals(0.5f, out[1], 1e-4f)
        assertEquals(-0.5f, out[2], 1e-4f)
        assertEquals(1f, out[3], 1e-4f)
        assertEquals(-1f, out[4], 1e-4f)

        val partial = pcm16ToFloat(pcm, 2)
        assertEquals(2, partial.size)
        assertEquals(0.5f, partial[1], 1e-4f)
    }

    @Test
    fun `streaming model declared with valid pack url`() {
        val m = AsrModelCatalog.STREAMING_ZIPFORMER_ZH
        assertEquals(AsrEngine.STREAMING_ZIPFORMER_ZH, m.engine)
        assertEquals(true, m.packUrl?.startsWith("https://"))
        assertEquals(true, m.languages.contains("zh"))
    }
}
