package com.subplayer.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.subplayer.app.data.CloudSync
import com.subplayer.app.data.RemoteConnection
import com.subplayer.app.ui.components.RoundIconButton
import com.subplayer.app.ui.components.ScreenTitle
import com.subplayer.app.ui.theme.Tokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Cloud sync screen: pick a saved WebDAV connection and push/pull the sync
 * document (settings + resume points).
 */
@Composable
fun SyncScreen(
  connections: List<RemoteConnection>,
  settings: com.subplayer.app.data.SettingsStore,
  onBack: () -> Unit,
) {
  val context = androidx.compose.ui.platform.LocalContext.current
  val sync = remember { CloudSync(context, settings) }
  val scope = rememberCoroutineScope()

  val webdav = remember(connections) {
    connections.filter { it.kind == RemoteConnection.Kind.WEBDAV }
  }
  var selected by remember(webdav) {
    mutableStateOf(webdav.firstOrNull { it.address == sync.targetAddress() } ?: webdav.firstOrNull())
  }
  var busy by remember { mutableStateOf(false) }
  var status by remember { mutableStateOf<String?>(null) }
  var autoSync by remember { mutableStateOf(sync.autoSyncEnabled()) }
  var lastSync by remember { mutableStateOf(sync.lastSyncAt()) }
  // Locale captured once so the format stays stable across recompositions (lint: NonObservableLocale).
  val locale = remember { Locale.getDefault() }

  BackHandler { onBack() }

  fun run(action: suspend () -> String) {
    if (busy) return
    busy = true
    status = null
    scope.launch {
      val message = withContext(Dispatchers.IO) { runCatching { action() } }
        .fold(onSuccess = { it }, onFailure = { it.message ?: it.toString() })
      status = message
      lastSync = sync.lastSyncAt()
      busy = false
    }
  }

  Column(
    Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 20.dp),
  ) {
    Spacer(Modifier.height(18.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
      RoundIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onClick = onBack, size = 26)
      Spacer(Modifier.width(10.dp))
      ScreenTitle("云同步")
    }
    Spacer(Modifier.height(16.dp))

    Text(
      "把设置和播放进度同步到 WebDAV（NAS / AList / Nextcloud 均可），文档路径：subplayer/sync.json",
      fontSize = 13.sp,
      color = Tokens.TextTertiary,
    )
    Spacer(Modifier.height(16.dp))

    if (webdav.isEmpty()) {
      Box(
        Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(16.dp))
          .background(Tokens.ChipBg)
          .padding(16.dp),
      ) {
        Text("还没有 WebDAV 连接。请先在「网络」里添加一个 WebDAV 服务器。", fontSize = 14.sp, color = Tokens.TextSecondary)
      }
      return@Column
    }

    Text("同步目标", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Tokens.Title)
    Spacer(Modifier.height(8.dp))
    webdav.forEach { connection ->
      val active = connection.id == selected?.id
      Row(
        Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(12.dp))
          .background(if (active) Tokens.AccentSoft else Tokens.ChipBg)
          .clickable(enabled = !busy) {
            selected = connection
            sync.setTarget(connection.address)
          }
          .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          connection.name.ifBlank { connection.address },
          fontSize = 15.sp,
          color = if (active) Tokens.AccentText else Tokens.TextSecondary,
          modifier = Modifier.weight(1f),
        )
        if (active) Text("已选", fontSize = 12.sp, color = Tokens.AccentText)
      }
      Spacer(Modifier.height(8.dp))
    }

    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
      SyncButton("上传", Icons.Filled.CloudUpload, enabled = !busy && selected != null) {
        val target = selected ?: return@SyncButton
        run { sync.upload(target); "已上传到 ${target.address}" }
      }
      SyncButton("下载", Icons.Filled.CloudDownload, enabled = !busy && selected != null) {
        val target = selected ?: return@SyncButton
        run {
          val remote = sync.download(target)
          val whenText = if (remote > 0) {
            SimpleDateFormat("MM-dd HH:mm", locale).format(Date(remote))
          } else "未知时间"
          "已下载并合并（云端更新于 $whenText）"
        }
      }
    }

    Spacer(Modifier.height(16.dp))
    Row(
      Modifier.fillMaxWidth().padding(vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(Modifier.weight(1f)) {
        Text("自动同步", fontSize = 16.sp, color = Tokens.TextPrimary)
        Spacer(Modifier.height(3.dp))
        Text("打开应用时自动拉取云端进度", fontSize = 12.sp, color = Tokens.TextTertiary)
      }
      Switch(
        checked = autoSync,
        onCheckedChange = {
          autoSync = it
          sync.setAutoSync(it)
        },
      )
    }

    Spacer(Modifier.height(8.dp))
    Text(
      "上次同步：" + if (lastSync > 0) {
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", locale).format(Date(lastSync))
      } else {
        "从未同步"
      },
      fontSize = 12.sp,
      color = Tokens.TextTertiary,
    )

    status?.let {
      Spacer(Modifier.height(12.dp))
      Box(
        Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(12.dp))
          .background(Tokens.ChipBg)
          .padding(14.dp),
      ) {
        Text(it, fontSize = 13.sp, color = Tokens.TextSecondary)
      }
    }
    Spacer(Modifier.height(28.dp))
  }
}

@Composable
private fun SyncButton(
  label: String,
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  enabled: Boolean,
  onClick: () -> Unit,
) {
  Row(
    Modifier
      .clip(RoundedCornerShape(14.dp))
      .background(if (enabled) Tokens.AccentDeep else Tokens.ChipBg)
      .clickable(enabled = enabled, onClick = onClick)
      .padding(horizontal = 20.dp, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      icon,
      null,
      tint = if (enabled) androidx.compose.ui.graphics.Color.White else Tokens.TextTertiary,
      modifier = Modifier.size(18.dp),
    )
    Spacer(Modifier.width(8.dp))
    Text(
      label,
      fontSize = 15.sp,
      color = if (enabled) androidx.compose.ui.graphics.Color.White else Tokens.TextTertiary,
    )
  }
}
