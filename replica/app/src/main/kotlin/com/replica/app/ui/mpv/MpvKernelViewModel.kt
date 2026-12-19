package com.replica.app.ui.mpv

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.replica.app.ui.LocalMediaScanner
import com.replica.app.ui.UiVideoFile
import com.replica.core.mpv.MpvInfo
import com.replica.core.mpv.MpvProbe
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 「播放内核（mpv）」页：探测真实 libmpv 是否可加载 + 列本地视频供 mpv 试播。
 */
class MpvKernelViewModel(
    private val context: Context,
    private val scanner: LocalMediaScanner,
) : ViewModel() {

    data class UiState(
        val probing: Boolean = true,
        val info: MpvInfo? = null,
        val videos: List<UiVideoFile> = emptyList(),
        val message: String? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        load()
    }

    fun refresh() {
        if (_state.value.probing) return
        load()
    }

    private fun load() {
        _state.value = _state.value.copy(probing = true, message = null)
        viewModelScope.launch {
            val info = runCatching { MpvProbe.probe(context) }
                .getOrElse { MpvInfo(false, error = it.message ?: "mpv 探测失败") }
            val videos = runCatching { scanner.scanAllVideos() }.getOrDefault(emptyList())
            _state.value = _state.value.copy(
                probing = false,
                info = info,
                videos = videos,
                message = null,
            )
        }
    }
}
