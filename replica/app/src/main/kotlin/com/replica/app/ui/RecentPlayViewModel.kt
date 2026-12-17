package com.replica.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.replica.core.common.AppLog
import com.replica.core.data.local.dao.PlaybackDao
import com.replica.core.data.local.entity.RecentPlayEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 最近播放的原始记录（纯数据，和 Room 解耦，便于 JVM 单测）。 */
data class RecentSource(
    val sourceUri: String,
    val title: String?,
    val lastPlayedAt: Long,
    val playCount: Int = 1,
)

/** 最近播放与当前本地文件表关联后的展示行。 */
data class RecentFileLink(
    val sourceUri: String,
    val title: String,
    val lastPlayedAt: Long,
    val playCount: Int,
    val file: UiVideoFile?,
) {
    val available: Boolean get() = file != null
}

/**
 * 最近播放与当前文件表的关联：按路径匹配，按最近播放时间倒序。
 * 记录存在但文件已不在 MediaStore 时仍然保留（降级为不可点），不丢历史。
 */
fun enrichRecent(rows: List<RecentSource>, files: List<UiVideoFile>): List<RecentFileLink> {
    val byPath = files.associateBy { it.path }
    return rows
        .sortedByDescending { it.lastPlayedAt }
        .map { row ->
            val file = byPath[row.sourceUri]
            RecentFileLink(
                sourceUri = row.sourceUri,
                title = file?.displayName ?: row.title ?: row.sourceUri.substringAfterLast('/'),
                lastPlayedAt = row.lastPlayedAt,
                playCount = row.playCount,
                file = file,
            )
        }
}

/**
 * 账户页「最近播放」。
 *
 * 原版 e007 的账户页有 “16 最近播放 · 0 播放列表” + 横向缩略图条（时长徽标）。
 * 这里把 Room 的 recently_played 与本地 MediaStore 的当前文件表关联。
 */
class RecentPlayViewModel(
    playbackDao: PlaybackDao,
    private val scanner: LocalMediaScanner,
) : ViewModel() {

    private val _items = MutableStateFlow<List<RecentFileLink>>(emptyList())
    val items: StateFlow<List<RecentFileLink>> = _items.asStateFlow()

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    /** Room 最近推来的行。 */
    private var latestRows: List<RecentSource> = emptyList()

    /** 最近一次扫描到的本地视频。 */
    private var cachedFiles: List<UiVideoFile> = emptyList()

    init {
        viewModelScope.launch {
            playbackDao.observeRecent(RECENT_LIMIT).collect { rows ->
                latestRows = rows.map {
                    RecentSource(it.sourceUri, it.mediaTitle, it.lastPlayedAt, it.playCount)
                }
                _items.value = enrichRecent(latestRows, cachedFiles)
            }
        }
        rescan()
    }

    /** 手动刷新：重新扫 MediaStore 视频表再关联一次（权限刚授予等场景）。 */
    fun refresh() = rescan()

    private fun rescan() {
        _refreshing.value = true
        viewModelScope.launch {
            runCatching { scanner.scanVideoFilesIn(ROOT) }
                .onFailure { AppLog.w(TAG, "刷新最近播放失败", it) }
                .onSuccess { cachedFiles = it }
            _items.value = enrichRecent(latestRows, cachedFiles)
            _refreshing.value = false
        }
    }

    private companion object {
        const val TAG = "RecentPlayViewModel"
        const val RECENT_LIMIT = 200
        const val ROOT = "/storage/emulated/0"
    }
}