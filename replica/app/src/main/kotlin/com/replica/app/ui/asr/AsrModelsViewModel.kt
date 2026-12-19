package com.replica.app.ui.asr

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.replica.core.ai.AsrModel
import com.replica.core.ai.AsrModelCatalog
import com.replica.core.ai.AsrModelManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 端侧 ASR 模型管理：列表（含下载状态）、下载（带进度）、删除。
 * 推理层（sherpa-onnx native）是独立里程碑，这里只管模型文件生命周期。
 */
class AsrModelsViewModel(
    private val manager: AsrModelManager,
) : ViewModel() {

    data class ModelRow(
        val model: AsrModel,
        val downloaded: Boolean,
        val progress: Int = 0,
        val downloading: Boolean = false,
    )

    data class UiState(
        val rows: List<ModelRow> = emptyList(),
        val message: String? = null,
        val totalBytes: Long = 0,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    /** 模型下载地址由调用方提供（随版本发布，不硬编码在 UI）。 */
    var urlFor: (AsrModel) -> String = { "" }

    init {
        refresh()
    }

    fun refresh() {
        _state.value = _state.value.copy(
            rows = AsrModelCatalog.all.map { ModelRow(it, manager.isDownloaded(it)) },
            totalBytes = manager.downloadedBytes(),
        )
    }

    fun download(model: AsrModel) {
        val url = urlFor(model)
        if (url.isBlank()) {
            _state.value = _state.value.copy(message = "未配置 ${model.displayName} 的下载地址")
            return
        }
        updateRow(model.id) { it.copy(downloading = true, progress = 0) }
        viewModelScope.launch {
            val result = manager.download(
                AsrModelManager.DownloadRequest(model, url),
                onWifi = { true }, // UI 层可接入 ConnectivityManager 判断；这里默认允许
                onProgress = { downloaded, total ->
                    val pct = if (total > 0) ((downloaded * 100) / total).toInt() else -1
                    updateRow(model.id) { it.copy(progress = pct) }
                },
            )
            when (result) {
                is AsrModelManager.DownloadResult.Ok -> {
                    updateRow(model.id) { it.copy(downloaded = true, downloading = false, progress = 100) }
                    _state.value = _state.value.copy(message = "已下载 ${model.displayName}")
                }
                is AsrModelManager.DownloadResult.Failure -> {
                    updateRow(model.id) { it.copy(downloading = false) }
                    _state.value = _state.value.copy(message = result.reason)
                }
                AsrModelManager.DownloadResult.Cancelled -> {
                    updateRow(model.id) { it.copy(downloading = false) }
                    _state.value = _state.value.copy(message = "已取消下载")
                }
            }
            _state.value = _state.value.copy(totalBytes = manager.downloadedBytes())
        }
    }

    fun cancel(model: AsrModel) {
        manager.cancel(model.id)
    }

    fun delete(model: AsrModel) {
        val ok = manager.delete(model)
        refresh()
        _state.value = _state.value.copy(message = if (ok) "已删除 ${model.displayName}" else "删除失败")
    }

    fun consumeMessage() {
        _state.value = _state.value.copy(message = null)
    }

    private fun updateRow(modelId: String, transform: (ModelRow) -> ModelRow) {
        _state.value = _state.value.copy(
            rows = _state.value.rows.map { if (it.model.id == modelId) transform(it) else it },
        )
    }
}
