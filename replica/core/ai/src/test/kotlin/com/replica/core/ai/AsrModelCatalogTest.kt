package com.replica.core.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AsrModelCatalogTest {

    @Test
    fun `auto pick prefers the multi language model`() {
        // SenseVoice 覆盖中英日韩粤，是列表里第一个命中任意这些语言的模型
        assertEquals(AsrModelCatalog.SENSE_VOICE, AsrModelCatalog.bestFor("zh"))
        assertEquals(AsrModelCatalog.SENSE_VOICE, AsrModelCatalog.bestFor("en"))
        assertEquals(AsrModelCatalog.SENSE_VOICE, AsrModelCatalog.bestFor("ja"))
        assertEquals(AsrModelCatalog.SENSE_VOICE, AsrModelCatalog.bestFor("ko"))
        assertEquals(AsrModelCatalog.SENSE_VOICE, AsrModelCatalog.bestFor("yue"))
    }

    @Test
    fun `region suffix is ignored`() {
        assertEquals(AsrModelCatalog.SENSE_VOICE, AsrModelCatalog.bestFor("EN-US"))
        assertEquals(AsrModelCatalog.SENSE_VOICE, AsrModelCatalog.bestFor("zh-Hans"))
        assertEquals(AsrModelCatalog.SENSE_VOICE, AsrModelCatalog.bestFor("ZH-CN"))
    }

    @Test
    fun `unknown language falls back to an english capable model`() {
        val fallback = AsrModelCatalog.bestFor("de")
        assertEquals(AsrModelCatalog.SENSE_VOICE, fallback)
        assertTrue(fallback?.languages?.contains("en") == true)
    }

    @Test
    fun `narrow language models stay selectable explicitly`() {
        // Paraformer / ReazonSpeech 不参与自动挑选，但用户可显式指定
        assertEquals(AsrModelCatalog.PARAFORMER, AsrModelCatalog.byId(AsrModelCatalog.PARAFORMER.id))
        assertEquals(AsrModelCatalog.REAZON_SPEECH, AsrModelCatalog.byId(AsrModelCatalog.REAZON_SPEECH.id))
        assertEquals(AsrModelCatalog.MOONSHINE_TINY, AsrModelCatalog.byId(AsrModelCatalog.MOONSHINE_TINY.id))
    }

    @Test
    fun `byId resolves known and rejects unknown`() {
        assertEquals(AsrModelCatalog.SENSE_VOICE, AsrModelCatalog.byId(AsrModelCatalog.SENSE_VOICE.id))
        assertNull(AsrModelCatalog.byId("does-not-exist"))
    }

    @Test
    fun `model ids are unique`() {
        val ids = AsrModelCatalog.all.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun `every model declares a positive size and a display name`() {
        AsrModelCatalog.all.forEach { model ->
            assertTrue(model.displayName.isNotBlank())
            assertTrue(model.approximateBytes > 0)
            assertTrue(model.languages.isNotEmpty())
        }
    }
}
