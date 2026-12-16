package com.replica.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 主界面数据：真实扫描 MediaStore 视频目录，扫描不到时回落到空态。 */
class LocalFilesViewModel(
    private val scanner: LocalMediaScanner,
) : ViewModel() {

    private val _folders = MutableStateFlow<List<UiFolder>>(emptyList())
    val folders: StateFlow<List<UiFolder>> = _folders.asStateFlow()

    private val _loading = MutableStateFlow(true)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    fun refresh() {
        viewModelScope.launch {
            _loading.value = true
            _folders.value = runCatching { scanner.scanVideoFolders() }
                .onFailure { com.replica.core.common.AppLog.w(TAG, "扫描媒体目录失败", it) }
                .getOrDefault(emptyList())
            _loading.value = false
        }
    }

    private companion object {
        const val TAG = "LocalFilesViewModel"
    }
}
