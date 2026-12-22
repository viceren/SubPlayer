package com.replica.app.ui.asr

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.replica.core.ai.AsrModel
import com.replica.core.ai.AsrModelCatalog
import com.replica.core.ai.AsrModelPackManager
import com.replica.core.ai.AsrEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 端侧 ASR 模型管理：列表（含安装状态）、下载 tar.bz2 模型包并解压、删除。
 * 模型安装后可被「AI 字幕生成」的端侧转写（sherpa-onnx）直接使用。
 */
class AsrModelsViewModel(
    private val manager: AsrModelPackManager,
) : ViewModel() {

    data class ModelRow(
        val model: AsrModel,
        val downloaded: Boolean,
        val progress: Int = 0,
        val downloading: Boolean = false,
        /** 该模型是否已有端侧推理引擎支持（SenseVoice / Paraformer）。 */
        val supported: Boolean = model.engine == AsrEngine.SENSE_VOICE || model.engine == AsrEngine.PARAFORMER,
    )

    data class UiState(
        val rows: List<ModelRow> = emptyList(),
        val message: String? = null,
        val totalBytes: Long = 0,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        _state.value = _state.value.copy(
            rows = AsrModelCatalog.all.map { ModelRow(it, manager.isInstalled(it)) },
            totalBytes = manager.installedBytes(),
        )
    }

    fun download(model: AsrModel) {
        val url = model.packUrl
        if (url.isNullOrBlank()) {
            _state.value = _state.value.copy(message = "未配置 ${model.displayName} 的下载地址")
            return
        }
        updateRow(model.id) { it.copy(downloading = true, progress = 0) }
        viewModelScope.launch {
            val result = manager.install(
                model = model,
                url = url,
                onWifi = { true }, // UI 层可接入 ConnectivityManager 判断；这里默认允许
                onProgress = { downloaded, total ->
                    val pct = if (total > 0) ((downloaded * 100) / total).toInt() else -1
                    updateRow(model.id) { it.copy(progress = pct) }
                },
            )
            when (result) {
                is AsrModelPackManager.InstallResult.Ok -> {
                    updateRow(model.id) { it.copy(downloaded = true, downloading = false, progress = 100) }
                    _state.value = _state.value.copy(message = "已安装 ${model.displayName}（可离线转写）")
                }
                is AsrModelPackManager.InstallResult.Failure -> {
                    updateRow(model.id) { it.copy(downloading = false) }
                    _state.value = _state.value.copy(message = result.reason)
                }
                AsrModelPackManager.InstallResult.Cancelled -> {
                    updateRow(model.id) { it.copy(downloading = false) }
                    _state.value = _state.value.copy(message = "已取消下载")
                }
            }
            _state.value = _state.value.copy(totalBytes = manager.installedBytes())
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
