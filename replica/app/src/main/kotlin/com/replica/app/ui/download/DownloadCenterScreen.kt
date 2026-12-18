package com.replica.app.ui.download

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.replica.app.download.DownloadLogic
import com.replica.app.ui.components.NeoDimens
import com.replica.app.ui.components.NeoEmptyState
import com.replica.app.ui.components.NeoIconButton
import com.replica.app.ui.formatBytes
import com.replica.app.ui.theme.neoColors
import com.replica.core.data.local.entity.DownloadItemEntity
import com.replica.core.data.local.entity.DownloadStatus

/**
 * 下载中心：任务列表（实时进度）+ 添加直链 + 暂停/重试/删除。
 * 视觉沿用 NeoPlayer 固定浅色：近白背景、深蓝标题、圆角图标块。
 */
@Composable
fun DownloadCenterScreen(
    state: DownloadViewModel.UiState,
    onBack: () -> Unit,
    onOpenAdd: () -> Unit,
    onCloseAdd: () -> Unit,
    onUrlChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onRetry: (DownloadItemEntity) -> Unit,
    onPause: (DownloadItemEntity) -> Unit,
    onRemove: (DownloadItemEntity) -> Unit,
    onConsumeMessage: () -> Unit,
) {
    val palette = neoColors()

    if (state.addVisible) {
        AddDownloadDialog(
            url = state.urlInput,
            submitting = state.submitting,
            message = state.message,
            onUrlChange = onUrlChange,
            onSubmit = onSubmit,
            onDismiss = { onCloseAdd(); onConsumeMessage() },
        )
    }

    Box(modifier = Modifier.fillMaxSize().background(palette.background)) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().statusBarsPadding()
                    .padding(start = 4.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NeoIconButton(
                    icon = Icons.Rounded.ArrowBack,
                    description = "返回",
                    onClick = onBack,
                    tint = palette.title,
                )
                Text(
                    text = "下载",
                    color = palette.title,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f).padding(start = 4.dp),
                )
                if (state.items.isNotEmpty()) {
                    Text(
                        text = "${state.items.size} 个任务",
                        color = palette.secondaryText,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(end = 8.dp),
                    )
                }
            }

            when {
                state.empty -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    NeoEmptyState(
                        icon = Icons.Rounded.Download,
                        iconTint = palette.folderIcon,
                        title = "还没有下载任务",
                        subtitle = "点右下角＋粘一个直链（http/https），支持 mp4/mkv/mp3 等，m3u8 会自动走分片合并",
                        actionLabel = "添加下载",
                        onAction = onOpenAdd,
                    )
                }

                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = NeoDimens.screenPadding,
                        end = NeoDimens.screenPadding,
                        top = 8.dp,
                        bottom = 120.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(state.items, key = { it.id }) { item ->
                        DownloadRow(
                            item = item,
                            onRetry = { onRetry(item) },
                            onPause = { onPause(item) },
                            onRemove = { onRemove(item) },
                        )
                    }
                }
            }
        }

        if (state.items.isNotEmpty()) {
            // 这里的 FAB 是「添加下载」，不是主界面的「播放」——无障碍标签必须说实话
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(20.dp)
                    .size(60.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.primary)
                    .clickable { onOpenAdd() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "添加下载",
                    tint = Color.White,
                    modifier = Modifier.size(28.dp),
                )
            }
        }
    }
}

@Composable
private fun DownloadRow(
    item: DownloadItemEntity,
    onRetry: () -> Unit,
    onPause: () -> Unit,
    onRemove: () -> Unit,
) {
    val palette = neoColors()
    val isRunning = item.status == DownloadStatus.RUNNING || item.status == DownloadStatus.QUEUED
    val isDone = item.status == DownloadStatus.COMPLETED
    val isFailed = item.status == DownloadStatus.FAILED
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.iconTint),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Download,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.fileName,
                    color = palette.title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = buildString {
                        append(DownloadLogic.statusLabel(item.status))
                        if (item.totalBytes > 0) {
                            append(" · ")
                            append(formatBytes(item.downloadedBytes))
                            append(" / ")
                            append(formatBytes(item.totalBytes))
                        } else if (item.downloadedBytes > 0) {
                            append(" · ")
                            append(formatBytes(item.downloadedBytes))
                        }
                        if (item.isM3u8) append(" · HLS")
                    },
                    color = palette.secondaryText,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            if (isRunning) {
                NeoIconButton(
                    icon = Icons.Rounded.Pause,
                    description = "暂停",
                    onClick = onPause,
                    tint = palette.title,
                )
            } else if (isDone) {
                NeoIconButton(
                    icon = Icons.Rounded.Delete,
                    description = "删除记录",
                    onClick = onRemove,
                    tint = palette.secondaryText,
                )
            } else {
                NeoIconButton(
                    icon = Icons.Rounded.Refresh,
                    description = if (isFailed) "重试" else "继续",
                    onClick = onRetry,
                    tint = palette.title,
                )
            }
        }

        // 进度条：RUNNING/PAUSED/FAILED 给可见百分比，COMPLETED 满格
        val percent = when {
            isDone -> 100
            item.totalBytes > 0 -> ((item.downloadedBytes * 100) / item.totalBytes).toInt().coerceIn(0, 100)
            else -> item.progress.coerceIn(0, 100)
        }
        if (isRunning || item.status == DownloadStatus.PAUSED) {
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color(0xFFE3E9F4)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(percent / 100f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(MaterialTheme.colorScheme.primary),
                )
            }
        }
        if (isFailed && !item.failureReason.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = item.failureReason!!,
                color = Color(0xFFC0392B),
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun AddDownloadDialog(
    url: String,
    submitting: Boolean,
    message: String?,
    onUrlChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!submitting) onDismiss() },
        title = { Text("添加下载", color = Color(0xFF16233D), fontWeight = FontWeight.Bold) },
        text = {
            Column {
                OutlinedTextField(
                    value = url,
                    onValueChange = onUrlChange,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("https://example.com/video.mp4", fontSize = 13.sp) },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Done,
                    ),
                    shape = RoundedCornerShape(12.dp),
                )
                if (!message.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(message, color = Color(0xFFC0392B), fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onSubmit, enabled = !submitting) {
                if (submitting) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Text("开始下载", color = Color(0xFF2B5ACF))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !submitting) {
                Text("取消", color = Color(0xFF6B7789))
            }
        },
    )
}
