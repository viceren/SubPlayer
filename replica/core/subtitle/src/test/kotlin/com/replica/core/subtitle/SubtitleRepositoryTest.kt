package com.replica.core.subtitle

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleRepositoryTest {

    private class FakeProvider(
        override val id: String,
        override val requiresApiKey: Boolean,
        private val results: List<SubtitleResult>,
        private val fail: Boolean = false,
    ) : SubtitleProvider {

        var searchCalls = 0

        override suspend fun search(query: SubtitleQuery): List<SubtitleResult> {
            searchCalls++
            if (fail) error("boom")
            return results
        }

        override suspend fun download(result: SubtitleResult): SubtitleFile =
            SubtitleFile("/tmp/${result.providerItemId}.srt", result.language, result.format, id)
    }

    private class FakeKeyStore(private val keys: Map<String, String>) : ApiKeyStore {
        override suspend fun get(providerId: String): String? = keys[providerId]
        override suspend fun put(providerId: String, key: String) = Unit
    }

    private class FakeCache : SubtitleRepository.SubtitleCache {
        var puts = 0
        var stored: Triple<String, String, String>? = null

        override suspend fun find(mediaTitle: String, language: String): SubtitleRepository.CachedSubtitle? =
            stored?.let { (title, lang, path) ->
                if (title == mediaTitle && lang == language) {
                    SubtitleRepository.CachedSubtitle(path, "cached-provider")
                } else {
                    null
                }
            }

        override suspend fun put(mediaTitle: String, language: String, localPath: String, providerId: String) {
            puts++
            stored = Triple(mediaTitle, language, localPath)
        }
    }

    @Test
    fun `providers needing key are skipped when unset`() = runTest {
        val free = FakeProvider("free", requiresApiKey = false, results = listOf(result("free", "zh", 1)))
        val paid = FakeProvider("paid", requiresApiKey = true, results = listOf(result("paid", "zh", 99)))

        val repo = SubtitleRepository(listOf(free, paid), FakeKeyStore(emptyMap()), null)
        val out = repo.search(SubtitleQuery(mediaTitle = "Some Movie"))

        assertEquals(1, out.size)
        assertEquals("free", out.first().providerId)
        assertEquals(0, paid.searchCalls)
    }

    @Test
    fun `providers needing key run when key present`() = runTest {
        val paid = FakeProvider("paid", requiresApiKey = true, results = listOf(result("paid", "zh", 3)))
        val repo = SubtitleRepository(listOf(paid), FakeKeyStore(mapOf("paid" to "secret")), null)

        val out = repo.search(SubtitleQuery(mediaTitle = "Some Movie"))

        assertEquals(1, out.size)
        assertEquals(1, paid.searchCalls)
    }

    @Test
    fun `one failing provider does not sink the others`() = runTest {
        val broken = FakeProvider("broken", requiresApiKey = false, results = emptyList(), fail = true)
        val good = FakeProvider("good", requiresApiKey = false, results = listOf(result("good", "zh", 5)))

        val repo = SubtitleRepository(listOf(broken, good), FakeKeyStore(emptyMap()), null)
        val out = repo.search(SubtitleQuery(mediaTitle = "Some Movie"))

        assertEquals(1, out.size)
        assertEquals("good", out.first().providerId)
    }

    @Test
    fun `duplicates are removed and zh ranks first`() = runTest {
        val a = FakeProvider("a", requiresApiKey = false, results = listOf(result("a", "x#1", 500)))
        val b = FakeProvider("b", requiresApiKey = false, results = listOf(result("b", "zh", 1), result("b", "zh", 1)))
        val repo = SubtitleRepository(listOf(a, b), FakeKeyStore(emptyMap()), null)

        val out = repo.search(SubtitleQuery(mediaTitle = "Some Movie"))

        assertEquals(2, out.size)                       // b 的两条重复被合并
        assertEquals("zh", out.first().language)        // 中文优先
    }

    @Test
    fun `cache hit avoids download and refills`() = runTest {
        val provider = FakeProvider("p", requiresApiKey = false, results = emptyList())
        val cache = FakeCache().apply {
            stored = Triple("Some Movie", "zh", "/cached/already.srt")
        }
        val repo = SubtitleRepository(listOf(provider), FakeKeyStore(emptyMap()), cache)

        val file = repo.obtain(result("p", "zh", 1), mediaTitle = "Some Movie")

        assertEquals("/cached/already.srt", file.localPath)
        assertEquals("cached-provider", file.providerId)
        assertEquals(0, cache.puts)
    }

    @Test
    fun `cache miss downloads and stores`() = runTest {
        val provider = FakeProvider("p", requiresApiKey = false, results = emptyList())
        val cache = FakeCache()
        val repo = SubtitleRepository(listOf(provider), FakeKeyStore(emptyMap()), cache)

        val file = repo.obtain(result("p", "zh", 7), mediaTitle = "Fresh Title")

        assertTrue(file.localPath.startsWith("/tmp/"))
        assertEquals(1, cache.puts)
        assertEquals("Fresh Title", cache.stored?.first)
    }

    private fun result(provider: String, language: String, itemId: Int) = SubtitleResult(
        providerId = provider,
        providerItemId = itemId.toString(),
        language = language,
        languageName = language,
        format = SubtitleFormat.SRT,
        fileName = "s$itemId.srt",
        downloadUrl = null,
    )
}
