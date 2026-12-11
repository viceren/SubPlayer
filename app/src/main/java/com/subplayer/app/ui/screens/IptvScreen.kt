package com.subplayer.app.ui.screens

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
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
import com.subplayer.app.data.ChannelItem
import com.subplayer.app.data.ChannelStore
import com.subplayer.app.data.M3uParser
import com.subplayer.app.data.VideoItem
import com.subplayer.app.ui.components.EmptyState
import com.subplayer.app.ui.components.RoundIconButton
import com.subplayer.app.ui.components.ScreenTitle
import com.subplayer.app.ui.theme.Tokens

/** IPTV screen: import an M3U/M3U8 file and play its channels. */
@Composable
fun IptvScreen(
  onPlay: (List<VideoItem>, Int) -> Unit,
  downloadManager: com.subplayer.app.data.DownloadManager? = null,
) {
  val context = androidx.compose.ui.platform.LocalContext.current
  val store = remember { ChannelStore(context) }
  var raw by remember { mutableStateOf(store.raw()) }
  var query by remember { mutableStateOf("") }
  var searching by remember { mutableStateOf(false) }
  var menuChannel by remember { mutableStateOf<com.subplayer.app.data.ChannelItem?>(null) }

  val channels = remember(raw) { M3uParser.parse(raw.orEmpty()) }
  val visible = remember(channels, query) {
    if (query.isBlank()) channels else channels.filter {
      it.name.contains(query, ignoreCase = true) || it.group.contains(query, ignoreCase = true)
    }
  }

  val picker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.GetContent(),
  ) { uri: Uri? ->
    if (uri != null) {
      val text = runCatching {
        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
      }.getOrNull()
      if (!text.isNullOrBlank()) {
        store.save(text)
        raw = text
      }
    }
  }

  Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
      Spacer(Modifier.height(18.dp))
      Row(verticalAlignment = Alignment.CenterVertically) {
        ScreenTitle("IPTV")
        Spacer(Modifier.weight(1f))
        RoundIconButton(Icons.Filled.Search, "Search", onClick = { searching = !searching }, size = 24)
        RoundIconButton(Icons.Filled.Delete, "Clear", onClick = { store.clear(); raw = null }, size = 24)
      }
      if (searching) {
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
          value = query,
          onValueChange = { query = it },
          placeholder = { Text("搜索频道或分组") },
          singleLine = true,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth(),
        )
      }
      Spacer(Modifier.height(10.dp))

      if (channels.isEmpty()) {
        EmptyState(
          icon = Icons.Filled.LiveTv,
          title = "未导入频道列表",
          body = "导入本地 M3U/M3U8 文件即可浏览 IPTV 频道",
          actionLabel = "导入 M3U",
          actionIcon = Icons.Filled.Add,
          onAction = { picker.launch("*/*") },
        )
      } else {
        LazyColumn(Modifier.fillMaxSize()) {
          items(visible.size) { i ->
            val channel = visible[i]
            ChannelRow(
              channel = channel,
              onLongClick = { menuChannel = channel },
              onClick = {
              val item = VideoItem(
                id = channel.url.hashCode().toLong(),
                uri = channel.url.toUri(),
                name = channel.name,
                bucketId = 0L,
                bucketName = channel.group,
                relativePath = "",
                sizeBytes = 0L,
                durationMs = 0L,
                dateAdded = 0L,
              )
              onPlay(listOf(item), 0)
              },
            )
          }
        }
      }
    }
  }

  // Long-press: download the channel stream for offline playback.
  val menu = menuChannel
  if (menu != null && downloadManager != null) {
    androidx.compose.material3.AlertDialog(
      onDismissRequest = { menuChannel = null },
      title = { androidx.compose.material3.Text(menu.name, maxLines = 1) },
      text = {
        androidx.compose.material3.Text(
          menu.url,
          fontSize = 12.sp,
          color = Tokens.TextTertiary,
          maxLines = 2,
        )
      },
      confirmButton = {
        androidx.compose.material3.TextButton(onClick = {
          val name = menu.name.filter { it.isLetterOrDigit() || it in "_-.\u4e00\u9fff" }.replace(" ", "_")
          downloadManager.enqueue(url = menu.url, fileName = "$name.ts")
          menuChannel = null
        }) { androidx.compose.material3.Text("下载") }
      },
      dismissButton = {
        androidx.compose.material3.TextButton(onClick = { menuChannel = null }) {
          androidx.compose.material3.Text("取消")
        }
      },
    )
  }
}

@Composable
private fun ChannelRow(
  channel: ChannelItem,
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
      Modifier
        .size(44.dp)
        .clip(RoundedCornerShape(12.dp))
        .background(Tokens.FolderIconBg),
      contentAlignment = Alignment.Center,
    ) {
      Icon(Icons.Filled.LiveTv, null, tint = Tokens.FolderIcon, modifier = Modifier.size(22.dp))
    }
    Spacer(Modifier.width(14.dp))
    Column(Modifier.weight(1f)) {
      Text(channel.name, fontSize = 16.sp, color = Tokens.TextPrimary, fontWeight = FontWeight.Medium)
      Spacer(Modifier.height(3.dp))
      Text(channel.group.ifBlank { "未分组" }, fontSize = 12.sp, color = Tokens.TextTertiary)
    }
  }
}
