package com.replica.app.ui.danmu

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.replica.core.common.AppDispatchers
import com.replica.core.danmu.Danmaku
import com.replica.core.danmu.DanmakuClient
import com.replica.core.danmu.DanmakuMatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 弹幕搜索/加载：文件名 → 匹配剧集 → 拉弹幕列表。 */
class DanmakuViewModel(
    private val client: DanmakuClient,
    private val dispatchers: AppDispatchers,
) : ViewModel() {

    data class UiState(
        val loading: Boolean = false,
        val danmaku: List<Danmaku> = emptyList(),
        val message: String? = null,
        val sourceTitle: String? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    /** 按视频文件名搜索并匹配弹幕；无结果给可执行提示。 */
    fun search(fileName: String, durationMs: Long = 0L) {
        if (_state.value.loading) return
        _state.value = UiState(loading = true)
        viewModelScope.launch(dispatchers.io) {
            val searchTitle = DanmakuMatcher.extractSearchTitle(fileName)
            val episodes = client.searchEpisodes(searchTitle)
            val match = DanmakuMatcher.bestMatch(episodes, fileName, durationMs / 1000)
            if (match == null) {
                _state.value = UiState(
                    message = "未匹配到弹幕：可尝试用标准文件名（含作品名与集数），或检查网络",
                )
                return@launch
            }
            val list = client.fetchDanmaku(match.episode.episodeId)
            _state.value = UiState(
                danmaku = list,
                sourceTitle = "${match.episode.animeTitle} · ${match.episode.episodeTitle}",
                message = if (list.isEmpty()) "匹配到剧集但弹幕为空" else null,
            )
        }
    }

    fun consumeMessage() {
        _state.value = _state.value.copy(message = null)
    }
}
