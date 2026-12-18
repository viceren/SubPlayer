package com.replica.app.ui.download

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.replica.app.download.DownloadManager
import com.replica.core.data.local.dao.DownloadDao
import com.replica.core.data.local.entity.DownloadItemEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 下载中心：订阅 download_items 的实时列表（进度由 Service 写库），
 * 提供添加/重试/暂停/删除操作。
 */
class DownloadViewModel(
    private val dao: DownloadDao,
    private val manager: DownloadManager,
) : ViewModel() {

    data class UiState(
        val items: List<DownloadItemEntity> = emptyList(),
        val addVisible: Boolean = false,
        val urlInput: String = "",
        val submitting: Boolean = false,
        val message: String? = null,
    ) {
        val empty: Boolean get() = items.isEmpty()
        val activeCount: Int get() = items.count { it.status == "RUNNING" || it.status == "QUEUED" }
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            dao.observeAll().collect { rows ->
                _state.value = _state.value.copy(items = rows)
            }
        }
    }

    fun openAdd() {
        _state.value = _state.value.copy(addVisible = true, urlInput = "", message = null)
    }

    fun closeAdd() {
        _state.value = _state.value.copy(addVisible = false)
    }

    fun updateUrl(value: String) {
        _state.value = _state.value.copy(urlInput = value)
    }

    fun submit() {
        if (_state.value.submitting) return
        val url = _state.value.urlInput
        _state.value = _state.value.copy(submitting = true, message = null)
        viewModelScope.launch {
            when (val r = manager.submit(url)) {
                is DownloadManager.SubmitResult.Ok -> {
                    _state.value = _state.value.copy(
                        submitting = false, addVisible = false, urlInput = "",
                        message = "已加入下载：${r.fileName}",
                    )
                }
                is DownloadManager.SubmitResult.Rejected -> {
                    _state.value = _state.value.copy(submitting = false, message = r.reason)
                }
            }
        }
    }

    fun retry(item: DownloadItemEntity) {
        viewModelScope.launch {
            manager.retry(item)
            _state.value = _state.value.copy(message = "重新开始：${item.fileName}")
        }
    }

    fun pause(item: DownloadItemEntity) {
        viewModelScope.launch {
            manager.pause(item)
            _state.value = _state.value.copy(message = "已暂停：${item.fileName}")
        }
    }

    fun remove(item: DownloadItemEntity) {
        viewModelScope.launch {
            manager.remove(item)
            _state.value = _state.value.copy(message = "已删除：${item.fileName}")
        }
    }

    fun consumeMessage() {
        _state.value = _state.value.copy(message = null)
    }
}
