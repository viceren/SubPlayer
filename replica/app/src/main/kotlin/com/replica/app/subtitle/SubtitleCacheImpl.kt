package com.replica.app.subtitle

import com.replica.core.data.local.dao.SubtitleDao
import com.replica.core.data.local.entity.SubtitleCacheEntity
import com.replica.core.subtitle.SubtitleRepository

/**
 * 把 `subtitle_cache` 表接到字幕仓储。
 */
class SubtitleCacheImpl(
    private val dao: SubtitleDao,
    private val now: () -> Long = System::currentTimeMillis,
) : SubtitleRepository.SubtitleCache {

    override suspend fun find(
        mediaTitle: String,
        language: String,
    ): SubtitleRepository.CachedSubtitle? {
        val entity = dao.findCachedSubtitle(mediaTitle, language) ?: return null
        return SubtitleRepository.CachedSubtitle(entity.localPath, entity.providerId)
    }

    override suspend fun put(
        mediaTitle: String,
        language: String,
        localPath: String,
        providerId: String,
    ) {
        dao.insertCachedSubtitle(
            SubtitleCacheEntity(
                providerId = providerId,
                providerItemId = "$providerId|$localPath",
                mediaTitle = mediaTitle,
                language = language,
                fileName = localPath.substringAfterLast('/'),
                localPath = localPath,
                downloadedAt = now(),
            ),
        )
    }
}
