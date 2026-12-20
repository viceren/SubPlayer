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

/**
 * 播放器内弹幕叠加层的状态：是否显示、弹幕列表、搜索/匹配。
 * 与 [DanmakuViewModel] 分离，因为播放器内只需要"当前视频的弹幕"，且生命周期跟随播放器。
 */
class DanmakuOverlayViewModel(
    private val client: DanmakuClient,
    private val dispatchers: AppDispatchers,
) : ViewModel() {

    data class UiState(
        val enabled: Boolean = false,
        val loading: Boolean = false,
        val danmaku: List<Danmaku> = emptyList(),
        val message: String? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    /** 开关弹幕显示；首次开启且无弹幕时自动按文件名搜索。 */
    fun toggle(fileName: String, durationMs: Long = 0L) {
        val current = _state.value
        if (current.enabled) {
            _state.value = current.copy(enabled = false)
            return
        }
        _state.value = current.copy(enabled = true)
        if (current.danmaku.isEmpty() && !current.loading) search(fileName, durationMs)
    }

    fun search(fileName: String, durationMs: Long = 0L) {
        if (_state.value.loading) return
        _state.value = _state.value.copy(loading = true, message = null)
        viewModelScope.launch(dispatchers.io) {
            val title = DanmakuMatcher.extractSearchTitle(fileName)
            val episodes = client.searchEpisodes(title)
            val match = DanmakuMatcher.bestMatch(episodes, fileName, durationMs / 1000)
            if (match == null) {
                _state.value = _state.value.copy(
                    loading = false,
                    message = "未匹配到弹幕（标准文件名含作品名/集数更易匹配）",
                )
                return@launch
            }
            val list = client.fetchDanmaku(match.episode.episodeId)
            _state.value = _state.value.copy(
                loading = false,
                danmaku = list,
                message = if (list.isEmpty()) "匹配到剧集但弹幕为空" else null,
            )
        }
    }

    fun consumeMessage() {
        _state.value = _state.value.copy(message = null)
    }
}
