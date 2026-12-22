package com.replica.app.ui.wordbook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WordBookStoreTest {

    @Test
    fun `sanitizeWord trims whitespace and punctuation`() {
        assertEquals("hello", WordBookStore.sanitizeWord("  hello,  "))
        assertEquals("你好", WordBookStore.sanitizeWord("「你好」"))
        assertEquals("world", WordBookStore.sanitizeWord("world!?"))
    }

    @Test
    fun `sanitizeWord rejects empty newline and too long`() {
        assertNull(WordBookStore.sanitizeWord("   "))
        assertNull(WordBookStore.sanitizeWord("a\nb"))
        assertNull(WordBookStore.sanitizeWord("a".repeat(81)))
    }

    @Test
    fun `toJson preserves words`() {
        val words = listOf(SavedWord("apple", 1L), SavedWord("banana", 2L))
        val parsed = WordBookStore.parseWords(WordBookStore.toJson(words))
        assertEquals(2, parsed.size)
        assertEquals("banana", parsed[0].word) // 按 addedAt 倒序
        assertEquals(2L, parsed[0].addedAt)
        assertEquals("apple", parsed[1].word)
    }
}
