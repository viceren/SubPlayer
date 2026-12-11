package com.subplayer.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.subplayer.app.data.DownloadManager
import com.subplayer.app.data.DownloadStatus
import com.subplayer.app.data.DownloadTask
import com.subplayer.app.data.formatBytes
import com.subplayer.app.ui.components.EmptyState
import com.subplayer.app.ui.components.RoundIconButton
import com.subplayer.app.ui.components.ScreenTitle
import com.subplayer.app.ui.theme.Tokens

/**
 * Download queue page: pending / downloading / paused / failed / completed, with
 * pause-resume-cancel per row and "clear finished".
 */
@Composable
fun DownloadScreen(
  manager: DownloadManager,
  onBack: () -> Unit,
  onPlayDownload: (DownloadTask) -> Unit,
) {
  BackHandler { onBack() }
  val tasks by manager.tasks.collectAsState()

  Column(
    Modifier
      .fillMaxSize()
      .background(Tokens.Bg)
      .padding(horizontal = 20.dp),
  ) {
    Spacer(Modifier.height(18.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
      RoundIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onClick = onBack, size = 26)
      Spacer(Modifier.width(10.dp))
      ScreenTitle("下载管理")
      Spacer(Modifier.weight(1f))
      if (tasks.any { it.status == DownloadStatus.COMPLETED }) {
        IconButton(onClick = { manager.clearFinished() }) {
          Icon(
            Icons.Filled.DeleteOutline,
            "清除已完成",
            tint = Tokens.TextTertiary,
            modifier = Modifier.size(22.dp),
          )
        }
      }
    }
    Spacer(Modifier.height(12.dp))

    if (tasks.isEmpty()) {
      EmptyState(
        icon = Icons.Filled.Download,
        title = "没有下载任务",
        body = "在远程文件或 IPTV 频道里选择下载，任务会出现在这里。",
      )
      return@Column
    }

    LazyColumn(Modifier.fillMaxSize()) {
      items(tasks, key = { it.id }) { task ->
        DownloadRow(
          task = task,
          onPause = { manager.pause(task.id) },
          onResume = { manager.start(task.id) },
          onRetry = { manager.retry(task.id) },
          onCancel = { manager.cancel(task.id) },
          onOpen = {
            if (task.status == DownloadStatus.COMPLETED) onPlayDownload(task)
          },
        )
      }
    }
  }
}

@Composable
private fun DownloadRow(
  task: DownloadTask,
  onPause: () -> Unit,
  onResume: () -> Unit,
  onRetry: () -> Unit,
  onCancel: () -> Unit,
  onOpen: () -> Unit,
) {
  val statusText = when (task.status) {
    DownloadStatus.PENDING -> "等待中"
    DownloadStatus.DOWNLOADING -> "下载中"
    DownloadStatus.PAUSED -> "已暂停"
    DownloadStatus.COMPLETED -> "已完成"
    DownloadStatus.FAILED -> "失败"
  }
  val showProgress = task.status == DownloadStatus.DOWNLOADING ||
    task.status == DownloadStatus.PAUSED

  Row(
    Modifier
      .fillMaxWidth()
      .padding(vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
      when (task.status) {
        DownloadStatus.DOWNLOADING -> CircularProgressIndicator(
          modifier = Modifier.size(26.dp),
          color = Tokens.AccentDeep,
          strokeWidth = 2.dp,
        )
        else -> Icon(
          if (task.status == DownloadStatus.COMPLETED) Icons.Filled.PhoneAndroid else Icons.Filled.CloudDownload,
          null,
          tint = if (task.status == DownloadStatus.COMPLETED) Tokens.AccentDeep else Tokens.TextTertiary,
          modifier = Modifier.size(26.dp),
        )
      }
    }
    Spacer(Modifier.width(14.dp))
    Column(Modifier.weight(1f)) {
      Text(
        task.fileName,
        color = Tokens.TextPrimary,
        fontSize = 15.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Spacer(Modifier.height(4.dp))
      Text(
        buildString {
          append(statusText)
          if (task.totalBytes > 0) {
            append(" · ")
            append(formatBytes(task.downloadedBytes))
            append(" / ")
            append(formatBytes(task.totalBytes))
          }
        },
        color = Tokens.TextTertiary,
        fontSize = 12.sp,
      )
      if (showProgress && task.totalBytes > 0) {
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(
          progress = {
            (task.downloadedBytes.toFloat() / task.totalBytes).coerceIn(0f, 1f)
          },
          modifier = Modifier
            .fillMaxWidth()
            .height(4.dp)
            .clip(RoundedCornerShape(2.dp)),
          color = Tokens.AccentDeep,
          trackColor = Tokens.Divider,
        )
      }
    }
    Spacer(Modifier.width(8.dp))
    when (task.status) {
      DownloadStatus.DOWNLOADING -> MiniAction(Icons.Filled.Pause, "暂停", onPause)
      DownloadStatus.PAUSED -> MiniAction(Icons.Filled.PlayArrow, "继续", onResume)
      DownloadStatus.FAILED -> MiniAction(Icons.Filled.Refresh, "重试", onRetry)
      DownloadStatus.COMPLETED -> MiniAction(Icons.Filled.PlayArrow, "播放", onOpen)
      DownloadStatus.PENDING -> Unit
    }
    Spacer(Modifier.width(6.dp))
    MiniAction(Icons.Filled.Close, "取消", onCancel)
  }
}

@Composable
private fun MiniAction(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  label: String,
  onClick: () -> Unit,
) {
  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    modifier = Modifier
      .clip(RoundedCornerShape(8.dp))
      .clickable(onClick = onClick)
      .padding(horizontal = 6.dp, vertical = 4.dp),
  ) {
    Icon(icon, label, tint = Tokens.TextSecondary, modifier = Modifier.size(20.dp))
    Text(label, color = Tokens.TextSecondary, fontSize = 10.sp)
  }
}

/** Fallback icons used above. */
private val Icons.Filled.DeleteOutline: androidx.compose.ui.graphics.vector.ImageVector
  get() = androidx.compose.material.icons.Icons.Default.Delete
private val Icons.Filled.PhoneAndroid: androidx.compose.ui.graphics.vector.ImageVector
  get() = androidx.compose.material.icons.Icons.Default.PlayArrow
private val Icons.Filled.CloudDownload: androidx.compose.ui.graphics.vector.ImageVector
  get() = androidx.compose.material.icons.Icons.Default.PlayArrow