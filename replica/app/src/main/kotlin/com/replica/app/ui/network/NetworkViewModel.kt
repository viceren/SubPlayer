package com.replica.app.ui.network

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.replica.core.common.AppDispatchers
import com.replica.core.common.AppLog
import com.replica.core.data.local.entity.NetworkConnectionEntity
import com.replica.core.data.local.entity.NetworkProtocols
import com.replica.core.network.NetworkRepository
import com.replica.core.network.model.RemoteFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 连接表单：向导界面的可编辑状态。 */
data class ConnectionForm(
    val protocol: String = NetworkProtocols.WEBDAV,
    val displayName: String = "",
    val host: String = "",
    val port: String = "",
    val username: String = "",
    val password: String = "",
    val basePath: String = "/",
    val useTls: Boolean = false,
    val anonymous: Boolean = false,
) {
    /** 默认端口：按协议给，用户可覆盖。 */
    val effectivePort: Int
        get() = port.toIntOrNull() ?: defaultPortFor(protocol, useTls)
}

/** 表单校验：返回错误文案，null 表示可以提交。 */
fun validateConnectionForm(form: ConnectionForm): String? = when {
    form.host.isBlank() -> "请填写服务器地址"
    form.host.contains(' ') -> "服务器地址不能包含空格"
    form.effectivePort <= 0 || form.effectivePort > 65535 -> "端口应在 1–65535 之间"
    form.username.isBlank() && !form.anonymous -> "请填写用户名，或勾选匿名访问"
    form.basePath.isNotBlank() && !form.basePath.startsWith("/") -> "路径应以 / 开头"
    else -> null
}

/** 按协议取默认端口（WebDAV 区分 TLS）。 */
fun defaultPortFor(protocol: String, useTls: Boolean): Int = when (protocol) {
    NetworkProtocols.WEBDAV -> if (useTls) 443 else 80
    NetworkProtocols.SMB -> 445
    NetworkProtocols.FTP -> 21
    NetworkProtocols.OPENLIST -> if (useTls) 443 else 5244
    else -> 22
}

/** 远程文件行：目录优先排序，其次按名称。 */
fun sortRemoteFiles(files: List<RemoteFile>): List<RemoteFile> =
    files.sortedWith(
        compareByDescending<RemoteFile> { it.isDirectory }
            .thenBy { it.name.lowercase() },
    )

/** 当前目录的面包屑：/a/b → [(/, 根), (/a, a), (/a/b, b)]。 */
fun breadcrumbs(path: String): List<Pair<String, String>> {
    val normalized = if (path.isBlank() || !path.startsWith("/")) "/" else path
    val segments = normalized.trim('/').split('/').filter { it.isNotEmpty() }
    val out = mutableListOf("/" to "根目录")
    var acc = ""
    segments.forEach { segment ->
        acc += "/$segment"
        out += acc to segment
    }
    return out
}

/**
 * 本地网络页 + 连接向导 + 目录浏览。
 *
 * 目录浏览状态按 (connectionId, path) 寻址，返回用面包屑而不是单纯后退，
 * 因为 WebDAV/SMB/FTP 的路径都允许直接跳级。
 */
class NetworkViewModel(
    private val repository: NetworkRepository,
    private val dispatchers: AppDispatchers,
) : ViewModel() {

    /** 表单页状态。 */
    data class FormState(
        val form: ConnectionForm = ConnectionForm(),
        val error: String? = null,
        val saving: Boolean = false,
        val saved: Boolean = false,
    )

    /** 目录浏览状态。 */
    data class BrowserState(
        val connectionId: Long = 0,
        val connectionName: String = "",
        val path: String = "/",
        val loading: Boolean = false,
        val files: List<RemoteFile> = emptyList(),
        val error: String? = null,
    ) {
        val crumbs: List<Pair<String, String>> get() = breadcrumbs(path)
        val isEmpty: Boolean get() = !loading && files.isEmpty() && error == null
    }

    private val _form = MutableStateFlow(FormState())
    val form: StateFlow<FormState> = _form.asStateFlow()

    private val _browser = MutableStateFlow(BrowserState())
    val browser: StateFlow<BrowserState> = _browser.asStateFlow()

    private val _connections = MutableStateFlow<List<NetworkConnectionEntity>>(emptyList())
    val connections: StateFlow<List<NetworkConnectionEntity>> = _connections.asStateFlow()

    init {
        viewModelScope.launch {
            repository.observeConnections().collect { rows ->
                _connections.value = rows
            }
        }
    }

    fun openCreateForm() {
        _form.value = FormState()
    }

    /**
     * 带初始值打开向导：供外部 Intent（分享/深链接）预填，
     * 也便于集成测试直接构造表单状态。null/空值不覆盖默认。
     */
    fun openCreateForm(
        displayName: String? = null,
        host: String? = null,
        port: Int? = null,
        username: String? = null,
        password: String? = null,
        basePath: String? = null,
        protocol: String? = null,
        useTls: Boolean? = null,
        anonymous: Boolean? = null,
    ) {
        val defaults = ConnectionForm()
        _form.value = FormState(
            form = ConnectionForm(
                protocol = protocol ?: defaults.protocol,
                displayName = displayName ?: defaults.displayName,
                host = host ?: defaults.host,
                port = port?.toString() ?: defaults.port,
                username = username ?: defaults.username,
                password = password ?: defaults.password,
                basePath = basePath ?: defaults.basePath,
                useTls = useTls ?: defaults.useTls,
                anonymous = anonymous ?: defaults.anonymous,
            ),
        )
    }

    fun updateProtocol(protocol: String) {
        val current = _form.value.form
        _form.value = _form.value.copy(
            form = current.copy(
                protocol = protocol,
                port = defaultPortFor(protocol, current.useTls).toString(),
            ),
            error = null,
        )
    }

    fun updateTls(enabled: Boolean) {
        val current = _form.value.form
        // 仅 WebDAV 有 TLS 概念，切 TLS 时联动默认端口
        val port = current.port.toIntOrNull()
        val shouldSync = port == null || port == defaultPortFor(current.protocol, !enabled)
        _form.value = _form.value.copy(
            form = current.copy(
                useTls = enabled,
                port = if (shouldSync) defaultPortFor(current.protocol, enabled).toString() else current.port,
            ),
            error = null,
        )
    }

    fun editForm(
        displayName: String? = null,
        host: String? = null,
        port: String? = null,
        username: String? = null,
        password: String? = null,
        basePath: String? = null,
        anonymous: Boolean? = null,
    ) {
        val f = _form.value.form
        val next = f.copy(
            displayName = displayName ?: f.displayName,
            host = host ?: f.host,
            port = port ?: f.port,
            username = username ?: f.username,
            password = password ?: f.password,
            basePath = basePath ?: f.basePath,
            anonymous = anonymous ?: f.anonymous,
        )
        _form.value = _form.value.copy(form = next, error = null)
    }

    fun submitForm() {
        val state = _form.value
        val problem = validateConnectionForm(state.form)
        if (problem != null) {
            _form.value = state.copy(error = problem)
            return
        }
        _form.value = state.copy(saving = true, error = null)
        viewModelScope.launch {
            runCatching {
                withContext(dispatchers.io) {
                    repository.save(
                        displayName = state.form.displayName,
                        protocol = state.form.protocol,
                        host = state.form.host,
                        port = state.form.effectivePort,
                        username = state.form.username,
                        password = state.form.password,
                        basePath = state.form.basePath,
                        useTls = state.form.useTls,
                        anonymous = state.form.anonymous,
                    )
                }
            }.onSuccess {
                _form.value = _form.value.copy(saving = false, saved = true)
            }.onFailure {
                AppLog.w(TAG, "保存连接失败", it)
                _form.value = _form.value.copy(saving = false, error = "保存失败：${it.message ?: "未知原因"}")
            }
        }
    }

    fun consumeSaved() {
        _form.value = _form.value.copy(saved = false)
    }

    fun deleteConnection(id: Long) {
        viewModelScope.launch {
            runCatching { withContext(dispatchers.io) { repository.delete(id) } }
                .onFailure { AppLog.w(TAG, "删除连接失败：$id", it) }
        }
    }

    /** 进入某个连接的根目录。 */
    fun openConnection(connectionId: Long, name: String, basePath: String) {
        _browser.value = BrowserState(
            connectionId = connectionId,
            connectionName = name,
            path = basePath.ifBlank { "/" },
            loading = true,
        )
        loadCurrent()
    }

    fun enterDirectory(path: String) {
        if (_browser.value.path == path) return
        _browser.value = _browser.value.copy(path = path, loading = true, error = null)
        loadCurrent()
    }

    fun refresh() = loadCurrent()

    fun dismissBrowserError() {
        _browser.value = _browser.value.copy(error = null)
    }

    fun exitBrowser() {
        _browser.value = BrowserState()
    }

    private fun loadCurrent() {
        val state = _browser.value
        viewModelScope.launch {
            runCatching {
                withContext(dispatchers.io) {
                    repository.list(state.connectionId, state.path)
                }
            }.onSuccess { files ->
                _browser.value = state.copy(loading = false, files = sortRemoteFiles(files), error = null)
            }.onFailure {
                AppLog.w(TAG, "列目录失败：${state.path}", it)
                _browser.value = state.copy(
                    loading = false,
                    files = emptyList(),
                    error = "无法读取目录：${it.message ?: "连接失败"}",
                )
            }
        }
    }

    private companion object {
        const val TAG = "NetworkViewModel"
    }
}
