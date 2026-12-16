package com.replica.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.replica.core.data.local.entity.DownloadItemEntity
import com.replica.core.data.local.entity.DownloadStatus
import com.replica.core.mpv.MPVLib
import org.koin.androidx.compose.koinViewModel

/**
 * 主界面：媒体库入口 + 下载队列。播放器界面在原生库接入后再展开（见路线图 P0 骨架）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(viewModel: HomeViewModel = koinViewModel()) {
    val downloads by viewModel.downloads.collectAsState(initial = emptyList())
    val nativeReady = viewModel.nativeReady

    Scaffold(
        topBar = { TopAppBar(title = { Text("SubPlayer Replica") }) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = if (nativeReady) "播放内核：已就绪" else "播放内核：未接入 libmpv（原生里程碑 P0 之后）",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text("下载队列（${downloads.size}）", style = MaterialTheme.typography.titleMedium)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(downloads, key = { it.id }) { item -> DownloadRow(item) }
            }
        }
    }
}

@Composable
private fun DownloadRow(item: DownloadItemEntity) {
    Card {
        Column(Modifier.padding(12.dp)) {
            Text(item.title, style = MaterialTheme.typography.bodyLarge)
            val statusText = when (item.status) {
                DownloadStatus.COMPLETED -> "已完成"
                DownloadStatus.FAILED -> "失败：" + (item.failureReason ?: "未知")
                DownloadStatus.RUNNING -> item.progress.toString() + "%"
                else -> "等待中"
            }
            Text(statusText, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** 供预览/测试的最小 ViewModel：只暴露下载队列与原生状态。 */
class HomeViewModel(
    private val dao: com.replica.core.data.local.dao.DownloadDao,
) : androidx.lifecycle.ViewModel() {

    val downloads = dao.observeAll()

    val nativeReady: Boolean
        get() = MPVLib.available

    fun tryLoadNative(): Boolean = MPVLib.loadNative()
}
