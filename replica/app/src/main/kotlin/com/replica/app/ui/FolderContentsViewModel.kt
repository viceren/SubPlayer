package com.replica.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 目录内容页（点开“Camera”这类一级目录后进入）。 */
class FolderContentsViewModel(
    private val scanner: LocalMediaScanner,
) : ViewModel() {

    data class State(
        val folderName: String = "",
        val bucketKey: String = "",
        val loading: Boolean = true,
        val files: List<UiVideoFile> = emptyList(),
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    /** 标题取主界面目录行传下来的名称（原版 e002 标题即 “Camera”），bucketKey 兜底。 */
    fun open(bucketKey: String, folderName: String? = null) {
        _state.value = State(
            folderName = folderName?.takeIf { it.isNotBlank() } ?: bucketKey.substringAfterLast('/'),
            bucketKey = bucketKey,
            loading = true,
        )
        viewModelScope.launch {
            val files = runCatching { scanner.scanVideoFilesIn(bucketKey) }
                .onFailure { com.replica.core.common.AppLog.w(TAG, "列目录失败：$bucketKey", it) }
                .getOrDefault(emptyList())
            _state.value = _state.value.copy(loading = false, files = files)
        }
    }

    fun refresh() = open(_state.value.bucketKey, _state.value.folderName)

    private companion object {
        const val TAG = "FolderContentsViewModel"
    }
}
