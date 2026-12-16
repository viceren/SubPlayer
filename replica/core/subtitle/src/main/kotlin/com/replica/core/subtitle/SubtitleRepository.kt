package com.replica.core.subtitle

import com.replica.core.common.AppLog
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * 字幕仓储：并发查询已启用的源，聚合去重，单源失败不影响其他源。
 * 与 `subtitle_cache` 表配合实现"同媒体二次命中"。
 */
class SubtitleRepository(
    private val providers: List<SubtitleProvider>,
    private val apiKeyStore: ApiKeyStore,
    private val cache: SubtitleCache?,
    private val now: () -> Long = System::currentTimeMillis,
) {

    /** 本地缓存的读写抽象；实现落在 :core:data 的 DAO。 */
    interface SubtitleCache {
        suspend fun find(mediaTitle: String, language: String): CachedSubtitle?
        suspend fun put(mediaTitle: String, language: String, localPath: String, providerId: String)
    }

    data class CachedSubtitle(val localPath: String, val providerId: String)

    suspend fun search(query: SubtitleQuery): List<SubtitleResult> = coroutineScope {
        val active = providers.filter { provider ->
            if (!provider.requiresApiKey) return@filter true
            apiKeyStore.get(provider.id) != null
        }
        active
            .map { provider ->
                async {
                    runCatching { provider.search(query) }
                        .onFailure { AppLog.w(TAG, "provider=${provider.id} 检索失败", it) }
                        .getOrDefault(emptyList())
                }
            }
            .flatMap { it.await() }
            .distinctBy { it.providerId + "|" + it.providerItemId }
            .sortedWith(
                compareByDescending<SubtitleResult> { it.language == ZH }
                    .thenByDescending { it.downloadCount }
                    .thenBy { it.fromMachineTranslation },
            )
    }

    /** 先查缓存，未命中再下载；命中即回填供后续复用。 */
    suspend fun obtain(result: SubtitleResult, mediaTitle: String): SubtitleFile {
        cache?.find(mediaTitle, result.language)?.let { cached ->
            AppLog.d(TAG, "命中字幕缓存 ${cached.localPath}")
            return SubtitleFile(
                localPath = cached.localPath,
                language = result.language,
                format = result.format,
                providerId = cached.providerId,
            )
        }
        val provider = providers.firstOrNull { it.id == result.providerId }
            ?: error("未知字幕源 ${result.providerId}")
        val file = provider.download(result)
        cache?.put(mediaTitle, result.language, file.localPath, file.providerId)
        return file
    }

    private companion object {
        const val TAG = "SubtitleRepository"
    }
}

internal const val ZH = "zh"
