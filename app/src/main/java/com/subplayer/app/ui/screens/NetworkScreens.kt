package com.subplayer.app.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.subplayer.app.data.RemoteAccess
import com.subplayer.app.data.RemoteConnection
import com.subplayer.app.data.RemoteEntry
import com.subplayer.app.data.RemoteStore
import com.subplayer.app.data.VideoItem
import com.subplayer.app.data.findRemoteSubtitle
import com.subplayer.app.data.formatBytes
import com.subplayer.app.data.isPlayable
import com.subplayer.app.ui.components.Chip
import com.subplayer.app.ui.components.EmptyState
import com.subplayer.app.ui.components.RoundIconButton
import com.subplayer.app.ui.components.ScreenTitle
import com.subplayer.app.ui.theme.Tokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun NetworkScreen(
  connections: List<RemoteConnection>,
  onAdd: () -> Unit,
  onOpen: (RemoteConnection) -> Unit,
  onDelete: (RemoteConnection) -> Unit,
  onRefresh: () -> Unit = {},
) {
  var showHelp by remember { mutableStateOf(false) }
  Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
    Spacer(Modifier.height(18.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
      ScreenTitle("本地网络")
      Spacer(Modifier.weight(1f))
      RoundIconButton(Icons.Filled.Refresh, "Refresh", onClick = onRefresh, size = 24)
      RoundIconButton(Icons.Filled.Tune, "Layout", onClick = onAdd, size = 24)
      RoundIconButton(Icons.Filled.Settings, "Settings", onClick = { showHelp = !showHelp }, size = 24)
    }
    if (connections.isEmpty()) {
      EmptyState(
        icon = Icons.Filled.Cloud,
        title = "未添加网络连接",
        body = "添加 SMB、FTP 或 WebDAV 连接以浏览网络文件",
        actionLabel = "添加",
        actionIcon = Icons.Filled.Add,
        onAction = onAdd,
      )
    } else {
      Spacer(Modifier.height(8.dp))
      LazyColumn(Modifier.fillMaxSize()) {
        items(connections, key = { it.id }) { connection ->
          ConnectionRow(connection, onOpen = { onOpen(connection) }, onDelete = { onDelete(connection) })
        }
      }
    }
  }
}

@Composable
private fun ConnectionRow(
  connection: RemoteConnection,
  onOpen: () -> Unit,
  onDelete: () -> Unit,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(14.dp))
      .clickable(onClick = onOpen)
      .padding(vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier = Modifier
        .size(56.dp)
        .clip(RoundedCornerShape(16.dp))
        .background(Tokens.ChipBg),
      contentAlignment = Alignment.Center,
    ) {
      Icon(Icons.Filled.Cloud, null, tint = Tokens.Title, modifier = Modifier.size(26.dp))
    }
    Spacer(Modifier.width(16.dp))
    Column(Modifier.weight(1f)) {
      Text(connection.name, fontSize = 17.sp, color = Tokens.TextPrimary)
      Spacer(Modifier.height(3.dp))
      Text(connection.address, fontSize = 13.sp, color = Tokens.TextTertiary)
    }
    Chip(
      when (connection.kind) {
        RemoteConnection.Kind.WEBDAV -> "WebDAV"
        RemoteConnection.Kind.SMB -> "SMB"
        RemoteConnection.Kind.JELLYFIN -> "Jellyfin"
        RemoteConnection.Kind.FTP -> "FTP"
        RemoteConnection.Kind.OPENLIST -> "OpenList"
      },
    )
    Spacer(Modifier.width(6.dp))
    RoundIconButton(Icons.Filled.Delete, "Delete", onClick = onDelete, size = 20)
  }
}

@Composable
fun AddConnectionDialog(
  onDismiss: () -> Unit,
  onConfirm: (RemoteConnection) -> Unit,
) {
  var name by remember { mutableStateOf("") }
  var address by remember { mutableStateOf("") }
  var username by remember { mutableStateOf("") }
  var password by remember { mutableStateOf("") }
  var kind by remember { mutableStateOf(RemoteConnection.Kind.WEBDAV) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("添加网络连接") },
    text = {
      Column {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          RemoteConnection.Kind.entries.forEach { option ->
            val selected = option == kind
            Box(
              Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(if (selected) Tokens.AccentSoft else Tokens.ChipBg)
                .clickable { kind = option }
                .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
              Text(
                when (option) {
                  RemoteConnection.Kind.WEBDAV -> "WebDAV"
                  RemoteConnection.Kind.SMB -> "SMB"
                  RemoteConnection.Kind.JELLYFIN -> "Jellyfin"
                  RemoteConnection.Kind.FTP -> "FTP"
                  RemoteConnection.Kind.OPENLIST -> "OpenList"
                },
                color = if (selected) Tokens.AccentText else Tokens.TextSecondary,
                fontSize = 14.sp,
              )
            }
          }
        }
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
          value = name,
          onValueChange = { name = it },
          label = { Text("名称") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
          value = address,
          onValueChange = { address = it },
          label = { Text("地址 (http://host:port/dav/ 或 ftp://host:port)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
          value = username,
          onValueChange = { username = it },
          label = { Text("用户名") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
          value = password,
          onValueChange = { password = it },
          label = { Text("密码") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    },
    confirmButton = {
      TextButton(
        onClick = {
          onConfirm(
            RemoteConnection(
              id = RemoteStore.newId(),
              kind = kind,
              name = name.ifBlank { address },
              address = address.trim(),
              username = username.trim(),
              password = password,
            ),
          )
        },
        enabled = address.isNotBlank(),
      ) { Text("保存") }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("取消") }
    },
  )
}

@Composable
fun RemoteBrowserScreen(
  connection: RemoteConnection,
  onBack: () -> Unit,
  onPlay: (List<VideoItem>, Int, Map<String, String>) -> Unit,
  downloadManager: com.subplayer.app.data.DownloadManager? = null,
) {
  var path by remember { mutableStateOf("/") }
  var entries by remember { mutableStateOf<List<RemoteEntry>>(emptyList()) }
  var loading by remember { mutableStateOf(true) }
  var error by remember { mutableStateOf<String?>(null) }
  var reloadToken by remember { mutableStateOf(0) }
  var menuEntry by remember { mutableStateOf<RemoteEntry?>(null) }

  val navigateUp: () -> Unit = {
    if (path == "/" || path.isEmpty()) {
      onBack()
    } else {
      path = path.trimEnd('/')
        .substringBeforeLast('/', "")
        .ifEmpty { "/" }
        .let { if (it.endsWith("/")) it else "$it/" }
    }
  }

  // Hardware BACK walks up the remote directory tree, then leaves the browser.
  BackHandler { navigateUp() }

  LaunchedEffect(path, reloadToken) {
    loading = true
    error = null
    val result = withContext(Dispatchers.IO) {
      runCatching { RemoteAccess.list(connection, path) }
    }
    result.onSuccess { entries = it }
      .onFailure { error = it.message ?: it.toString() }
    loading = false
  }

  Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
    Spacer(Modifier.height(18.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
      RoundIconButton(
        Icons.AutoMirrored.Filled.ArrowBack,
        "Back",
        onClick = navigateUp,
        size = 26,
      )
      Spacer(Modifier.width(10.dp))
      Column(Modifier.weight(1f)) {
        ScreenTitle(connection.name, modifier = Modifier)
        Text(path, fontSize = 12.sp, color = Tokens.TextTertiary)
      }
      RoundIconButton(Icons.Filled.Refresh, "Refresh", onClick = { reloadToken++ }, size = 22)
    }
    Spacer(Modifier.height(10.dp))

    when {
      loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = Tokens.AccentDeep)
      }
      error != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Text("无法读取目录", fontSize = 17.sp, color = Tokens.TextPrimary, fontWeight = FontWeight.Medium)
          Spacer(Modifier.height(6.dp))
          Text(error.orEmpty(), fontSize = 13.sp, color = Tokens.TextTertiary)
          Spacer(Modifier.height(14.dp))
          Box(
            Modifier
              .clip(RoundedCornerShape(20.dp))
              .background(Tokens.ChipBg)
              .clickable { reloadToken++ }
              .padding(horizontal = 18.dp, vertical = 9.dp),
          ) { Text("重试", color = Tokens.AccentText, fontSize = 14.sp) }
        }
      }
      entries.isEmpty() -> EmptyState(
        icon = Icons.Filled.Folder,
        title = "空目录",
        body = "这个位置没有可播放的项目。",
      )
      else -> LazyColumn(Modifier.fillMaxSize()) {
        items(entries, key = { it.path }) { entry ->
          RemoteEntryRow(
            entry = entry,
            onLongClick = {
              if (!entry.isDirectory) menuEntry = entry
            },
            onClick = {
            if (entry.isDirectory) {
              path = entry.path
            } else {
              // Jellyfin/Emby item names usually carry no file extension, so the
              // extension whitelist only applies to filesystem-style backends.
              val playable = entries
                .filter { !it.isDirectory }
                .filter {
                  connection.kind == RemoteConnection.Kind.JELLYFIN || isPlayable(it.name)
                }
                .map { file ->
                VideoItem(
                  id = file.path.hashCode().toLong(),
                  uri = Uri.parse(RemoteAccess.playUrl(connection, file)),
                  name = file.name,
                  bucketId = 0L,
                  bucketName = connection.name,
                  relativePath = "",
                  sizeBytes = file.sizeBytes,
                  durationMs = 0L,
                  dateAdded = 0L,
                )
              }
              val index = playable.indexOfFirst { it.name == entry.name }
              // Same-stem subtitle sitting next to the video, streamed through the same backend.
              val subtitles = buildMap {
                playable.forEach { video ->
                  findRemoteSubtitle(entries, video.name)?.let { match ->
                    put(video.uri.toString(), RemoteAccess.playUrl(connection, match))
                  }
                }
              }
              if (playable.isNotEmpty()) {
                onPlay(playable, index.coerceAtLeast(0), subtitles)
              }
            }
            },
          )
        }
      }
    }
  }

  // Long-press action sheet: play now or download for offline playback.
  val menu = menuEntry
  if (menu != null && downloadManager != null) {
    val url = RemoteAccess.playUrl(connection, menu)
    androidx.compose.material3.AlertDialog(
      onDismissRequest = { menuEntry = null },
      title = { androidx.compose.material3.Text(menu.name, maxLines = 1) },
      text = { androidx.compose.material3.Text(url, fontSize = 12.sp, color = Tokens.TextTertiary) },
      confirmButton = {
        androidx.compose.material3.TextButton(onClick = {
          downloadManager.enqueue(url = url, fileName = menu.name)
          menuEntry = null
        }) { androidx.compose.material3.Text("下载") }
      },
      dismissButton = {
        androidx.compose.material3.TextButton(onClick = { menuEntry = null }) {
          androidx.compose.material3.Text("取消")
        }
      },
    )
  }
}

@Composable
private fun RemoteEntryRow(
  entry: RemoteEntry,
  onClick: () -> Unit,
  onLongClick: () -> Unit = {},
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(12.dp))
      .combinedClickable(onClick = onClick, onLongClick = onLongClick)
      .padding(vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier = Modifier
        .size(48.dp)
        .clip(RoundedCornerShape(14.dp))
        .background(Tokens.FolderIconBg),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        if (entry.isDirectory) Icons.Filled.Folder else Icons.Filled.Movie,
        null,
        tint = Tokens.FolderIcon,
        modifier = Modifier.size(24.dp),
      )
    }
    Spacer(Modifier.width(16.dp))
    Text(
      entry.name,
      fontSize = 16.sp,
      color = Tokens.TextPrimary,
      modifier = Modifier.weight(1f),
    )
    if (!entry.isDirectory && entry.sizeBytes > 0L) Chip(formatBytes(entry.sizeBytes))
  }
}
