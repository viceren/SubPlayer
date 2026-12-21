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

    /** 首页 FAB“播放全部”：取全部本地视频（按目录名升序），交给播放器从第一个开始。 */
    fun playAll(onReady: (List<UiVideoFile>) -> Unit) {
        viewModelScope.launch {
            val files = runCatching { scanner.scanVideoFilesIn(ROOT) }
                .onFailure { com.replica.core.common.AppLog.w(TAG, "播放全部：扫描失败", it) }
                .getOrDefault(emptyList())
            if (files.isNotEmpty()) onReady(files)
        }
    }

    private companion object {
        const val TAG = "LocalFilesViewModel"
        const val ROOT = "/storage/emulated/0"
    }
}

/** 纯函数：按关键字过滤目录（名称或路径包含，忽略大小写）；空关键字返回全部。 */
internal fun filterFolders(folders: List<UiFolder>, query: String): List<UiFolder> {
    val q = query.trim()
    if (q.isEmpty()) return folders
    return folders.filter {
        it.name.contains(q, ignoreCase = true) || it.path.contains(q, ignoreCase = true)
    }
}
