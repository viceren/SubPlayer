package com.subplayer.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.subplayer.app.data.FolderItem
import com.subplayer.app.data.VideoItem
import com.subplayer.app.data.VideoSort
import com.subplayer.app.data.sortedBy
import com.subplayer.app.data.formatBytes
import com.subplayer.app.data.formatDurationBadge
import com.subplayer.app.ui.components.AppMark
import com.subplayer.app.ui.components.Chip
import com.subplayer.app.ui.components.DurationBadge
import com.subplayer.app.ui.components.RoundIconButton
import com.subplayer.app.ui.components.ScreenTitle
import com.subplayer.app.ui.components.VideoThumbnail
import com.subplayer.app.ui.theme.Tokens

@Composable
fun HomeScreen(
  folders: List<FolderItem>,
  onOpenFolder: (FolderItem) -> Unit,
  onOpenSettings: () -> Unit,
) {
  Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
      Spacer(Modifier.height(18.dp))
      Row(verticalAlignment = Alignment.CenterVertically) {
        ScreenTitle("SubPlayer")
        Spacer(Modifier.weight(1f))
        RoundIconButton(Icons.Filled.Security, "Private", onClick = {}, size = 24)
        RoundIconButton(Icons.Filled.Search, "Search", onClick = {}, size = 24)
        RoundIconButton(Icons.Filled.Tune, "Layout", onClick = {}, size = 24)
        RoundIconButton(Icons.Filled.Settings, "Settings", onClick = onOpenSettings, size = 24)
      }
      Spacer(Modifier.height(22.dp))
      LazyColumn(Modifier.fillMaxSize()) {
        items(folders, key = { it.bucketId }) { folder ->
          FolderCard(folder) { onOpenFolder(folder) }
        }
      }
    }
    Box(
      modifier = Modifier
        .align(Alignment.BottomEnd)
        .padding(end = 28.dp, bottom = 90.dp)
        .size(68.dp)
        .clip(RoundedCornerShape(20.dp))
        .background(Tokens.AccentSoft)
        .clickable { folders.firstOrNull()?.let(onOpenFolder) },
      contentAlignment = Alignment.Center,
    ) {
      Icon(Icons.Filled.PlayArrow, "Play", tint = Tokens.AccentText, modifier = Modifier.size(30.dp))
    }
  }
}

@Composable
private fun FolderCard(folder: FolderItem, onClick: () -> Unit) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(16.dp))
      .clickable(onClick = onClick)
      .padding(vertical = 14.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier = Modifier
        .size(80.dp)
        .clip(RoundedCornerShape(18.dp))
        .background(Tokens.FolderIconBg),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        Icons.Filled.Folder,
        null,
        tint = Tokens.FolderIcon,
        modifier = Modifier.size(44.dp),
      )
    }
    Spacer(Modifier.width(20.dp))
    Column {
      Text(folder.name, color = Tokens.TextSecondary, fontSize = 19.sp, fontWeight = FontWeight.Medium)
      Spacer(Modifier.height(4.dp))
      Text(folder.displayPath, color = Tokens.TextTertiary, fontSize = 13.sp)
      Spacer(Modifier.height(10.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Chip("${folder.videoCount} Videos")
        Chip(formatBytes(folder.totalBytes))
      }
    }
  }
}

@Composable
fun FolderScreen(
  folder: FolderItem,
  videos: List<VideoItem>,
  sort: VideoSort,
  onBack: () -> Unit,
  onPlay: (List<VideoItem>, Int) -> Unit,
) {
  BackHandler { onBack() }

  var searching by remember { mutableStateOf(false) }
  var query by remember { mutableStateOf("") }
  val ordered = remember(videos, sort) { videos.sortedBy(sort) }
  val filtered = remember(ordered, query) {
    if (query.isBlank()) ordered else ordered.filter { it.name.contains(query, ignoreCase = true) }
  }

  Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
      Spacer(Modifier.height(18.dp))
      Row(verticalAlignment = Alignment.CenterVertically) {
        RoundIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onClick = onBack, size = 26)
        Spacer(Modifier.width(10.dp))
        ScreenTitle(folder.name)
        Spacer(Modifier.weight(1f))
        RoundIconButton(
          Icons.Filled.Search,
          "Search",
          onClick = {
            searching = !searching
            if (!searching) query = ""
          },
          size = 24,
        )
        RoundIconButton(Icons.Filled.Tune, "Layout", onClick = {}, size = 24)
        RoundIconButton(Icons.Filled.Settings, "Settings", onClick = {}, size = 24)
      }
      if (searching) {
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
          value = query,
          onValueChange = { query = it },
          placeholder = { Text("搜索文件名") },
          singleLine = true,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth(),
        )
      }
      Spacer(Modifier.height(10.dp))
      LazyColumn(Modifier.fillMaxSize()) {
        items(filtered.size) { i ->
          VideoRow(filtered[i]) { onPlay(filtered, i) }
        }
      }
    }
    Box(
      modifier = Modifier
        .align(Alignment.BottomEnd)
        .padding(end = 28.dp, bottom = 90.dp)
        .size(68.dp)
        .clip(RoundedCornerShape(20.dp))
        .background(Tokens.AccentSoft)
        .clickable { if (filtered.isNotEmpty()) onPlay(filtered, 0) },
      contentAlignment = Alignment.Center,
    ) {
      Icon(Icons.Filled.PlayArrow, "Play", tint = Tokens.AccentText, modifier = Modifier.size(30.dp))
    }
  }
}

@Composable
private fun VideoRow(video: VideoItem, onClick: () -> Unit) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(14.dp))
      .clickable(onClick = onClick)
      .padding(vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box {
      VideoThumbnail(video.uri, width = 132, height = 86, radius = 12)
      DurationBadge(
        formatDurationBadge(video.durationMs),
        modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp),
      )
    }
    Spacer(Modifier.width(20.dp))
    Column {
      Text(video.name, color = Tokens.TextPrimary, fontSize = 16.sp, maxLines = 2)
      Spacer(Modifier.height(8.dp))
      Chip(formatBytes(video.sizeBytes))
    }
  }
}
