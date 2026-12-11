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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.HdrOn
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.SlowMotionVideo
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.subplayer.app.data.RemoteConnection
import com.subplayer.app.data.SettingsStore
import com.subplayer.app.data.ThemeMode
import com.subplayer.app.data.VideoEngine
import com.subplayer.app.data.VideoSort
import com.subplayer.app.data.label
import com.subplayer.app.data.RemoteStore
import com.subplayer.app.data.VideoItem
import com.subplayer.app.data.formatBytes
import com.subplayer.app.data.formatDurationBadge
import com.subplayer.app.ui.components.AppMark
import com.subplayer.app.ui.components.Chip
import com.subplayer.app.ui.components.DurationBadge
import com.subplayer.app.ui.components.EmptyState
import com.subplayer.app.ui.components.RoundIconButton
import com.subplayer.app.ui.components.ScreenTitle
import com.subplayer.app.ui.components.SectionHeader
import com.subplayer.app.ui.components.VideoThumbnail
import com.subplayer.app.ui.theme.Tokens

@Composable
fun ServerScreen(onConnect: (RemoteConnection) -> Unit) {
  var address by remember { mutableStateOf("") }
  var username by remember { mutableStateOf("") }
  var password by remember { mutableStateOf("") }
  var embyMode by remember { mutableStateOf(false) }

  Column(Modifier.fillMaxSize()) {
    Column(
      Modifier
        .fillMaxSize()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 32.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Spacer(Modifier.height(18.dp))
      Box(
        Modifier
          .size(120.dp)
          .clip(RoundedCornerShape(28.dp))
          .background(Tokens.AccentDeep),
        contentAlignment = Alignment.Center,
      ) {
        Icon(Icons.Filled.PlayArrow, null, tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(56.dp))
      }
      Spacer(Modifier.height(22.dp))
      Text("连接你的服务器", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Tokens.TextPrimary)
      Spacer(Modifier.height(10.dp))
      Text(
        "支持 Jellyfin 与 Emby：填入服务器地址和账号即可浏览媒体库",
        fontSize = 14.sp,
        color = Tokens.TextTertiary,
      )
      Spacer(Modifier.height(24.dp))
      Column(
        Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(24.dp))
          .background(Tokens.CardBg)
          .padding(20.dp),
      ) {
        Text("连接设置", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Tokens.TextPrimary)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf(false to "Jellyfin", true to "Emby").forEach { (isEmby, label) ->
            val selected = embyMode == isEmby
            Box(
              Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(if (selected) Tokens.AccentSoft else Tokens.ChipBg)
                .clickable { embyMode = isEmby }
                .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
              Text(
                label,
                color = if (selected) Tokens.AccentText else Tokens.TextSecondary,
                fontSize = 14.sp,
              )
            }
          }
        }
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
          value = address,
          onValueChange = { address = it },
          placeholder = { Text("服务器地址 http://host:8096") },
          modifier = Modifier.fillMaxWidth(),
          singleLine = true,
          shape = RoundedCornerShape(12.dp),
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
          value = username,
          onValueChange = { username = it },
          placeholder = { Text("用户名") },
          modifier = Modifier.fillMaxWidth(),
          singleLine = true,
          shape = RoundedCornerShape(12.dp),
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
          value = password,
          onValueChange = { password = it },
          placeholder = { Text("密码") },
          modifier = Modifier.fillMaxWidth(),
          singleLine = true,
          shape = RoundedCornerShape(12.dp),
        )
        Spacer(Modifier.height(14.dp))
        Box(
          Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (address.isBlank()) Tokens.ChipBg else Tokens.AccentSoft)
            .clickable(enabled = address.isNotBlank()) {
              onConnect(
                RemoteConnection(
                  id = RemoteStore.newId(),
                  kind = RemoteConnection.Kind.JELLYFIN,
                  name = address.trim(),
                  address = address.trim(),
                  username = username.trim(),
                  password = password,
                ),
              )
            }
            .padding(vertical = 14.dp),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            "连接服务器",
            color = if (address.isBlank()) Tokens.TextSecondary else Tokens.AccentText,
            fontSize = 15.sp,
          )
        }
      }
      Spacer(Modifier.height(28.dp))
    }
  }
}

@Composable
fun ProfileScreen(
  recent: List<VideoItem>,
  onOpenSettings: () -> Unit,
  onOpenSync: () -> Unit,
  onOpenDownloads: () -> Unit = {},
  onPlay: (Int) -> Unit,
) {
  val context = androidx.compose.ui.platform.LocalContext.current
  Column(
    Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 24.dp),
  ) {
    Spacer(Modifier.height(18.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
      ScreenTitle("我的")
    }
    Spacer(Modifier.height(18.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
      Box(
        Modifier.size(96.dp).clip(CircleShape).background(Tokens.ChipBg),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          androidx.compose.material.icons.Icons.Filled.LibraryMusic,
          null,
          tint = Tokens.IconIdle,
          modifier = Modifier.size(40.dp),
        )
      }
      Spacer(Modifier.width(20.dp))
      Column {
        Text("用户", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = Tokens.TextPrimary)
        Spacer(Modifier.height(4.dp))
        Text(
          "${recent.size} 最近播放 · 0 播放列表",
          fontSize = 14.sp,
          color = Tokens.TextTertiary,
        )
      }
    }
    Spacer(Modifier.height(22.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
      QuickAction(Icons.Filled.Download, "下载")
      QuickAction(Icons.Filled.Public, "网络串流")
      QuickAction(Icons.Filled.Lock, "隐私文件夹")
    }
    Spacer(Modifier.height(18.dp))
    SectionHeader("最近播放 ${recent.size}") {
      Icon(Icons.Filled.ChevronRight, null, tint = Tokens.IconIdle, modifier = Modifier.size(22.dp))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
      recent.take(2).forEachIndexed { i, video ->
        Column(
          Modifier.width(190.dp).clickable { onPlay(i) },
        ) {
          Box {
            VideoThumbnail(video.uri, width = 190, height = 118, radius = 14)
            DurationBadge(
              formatDurationBadge(video.durationMs),
              modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp),
            )
          }
          Spacer(Modifier.height(8.dp))
          Text(video.name, fontSize = 14.sp, color = Tokens.TextSecondary, maxLines = 2)
        }
      }
    }
    Spacer(Modifier.height(14.dp))
    SectionHeader("播放列表")
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
      Icon(
        Icons.Filled.LibraryMusic,
        null,
        tint = Tokens.TextTertiary,
        modifier = Modifier.size(22.dp),
      )
      Spacer(Modifier.width(14.dp))
      Column {
        Text("还没有播放列表", fontSize = 15.sp, color = Tokens.TextSecondary)
        Text("创建的播放列表会显示在这里", fontSize = 13.sp, color = Tokens.TextTertiary)
      }
    }
    Spacer(Modifier.height(18.dp))
    ProfileRow(Icons.Filled.Wallpaper, "壁纸主题") {
      android.widget.Toast.makeText(
        context,
        "壁纸主题：当前使用深色主题，自定义壁纸待实现",
        android.widget.Toast.LENGTH_SHORT,
      ).show()
    }
    ProfileRow(Icons.Filled.Cloud, "云同步", onClick = onOpenSync)
    ProfileRow(Icons.Filled.Settings, "设置", onClick = onOpenSettings)
    ProfileRow(Icons.Filled.Info, "关于") {
      val version = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
      }.getOrNull() ?: "?"
      android.app.AlertDialog.Builder(context)
        .setTitle("SubPlayer")
        .setMessage(
          "版本：$version\n包名：${context.packageName}\n\n" +
            "NeoPlayer 的净室复刻工程：只观察真机可见 UI 与行为，不反编译、不复制原版代码/素材。\n\n" +
            "开源组件：Media3、MPV(libmpv)、Anime4K(MIT)、MediaInfoLib、sherpa-onnx(Apache-2.0)、" +
            "smbj、OkHttp、commons-net。",
        )
        .setPositiveButton("知道了", null)
        .show()
    }
    Spacer(Modifier.height(24.dp))
  }
}

@Composable
private fun QuickAction(icon: ImageVector, label: String) {
  Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Icon(icon, null, tint = Tokens.IconIdle, modifier = Modifier.size(26.dp))
    Spacer(Modifier.height(8.dp))
    Text(label, fontSize = 14.sp, color = Tokens.TextSecondary)
  }
}

@Composable
private fun ProfileRow(icon: ImageVector, label: String, onClick: () -> Unit) {
  Row(
    Modifier
      .fillMaxWidth()
      .clickable(onClick = onClick)
      .padding(vertical = 16.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(icon, null, tint = Tokens.IconIdle, modifier = Modifier.size(24.dp))
    Spacer(Modifier.width(16.dp))
    Text(label, fontSize = 17.sp, color = Tokens.TextPrimary)
    Spacer(Modifier.weight(1f))
    Icon(Icons.Filled.ChevronRight, null, tint = Tokens.TextTertiary, modifier = Modifier.size(22.dp))
  }
}


@Composable
fun SettingsScreen(
  settings: SettingsStore,
  onOpenMpvConfig: () -> Unit = {},
  onBack: () -> Unit,
) {
  var searching by remember { mutableStateOf(false) }
  var query by remember { mutableStateOf("") }
  BackHandler { onBack() }

  Column(
    Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 20.dp),
  ) {
    Spacer(Modifier.height(18.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
      RoundIconButton(
        Icons.AutoMirrored.Filled.ArrowBack,
        "Back",
        onClick = onBack,
        size = 26,
      )
      Spacer(Modifier.width(10.dp))
      ScreenTitle("设置")
      Spacer(Modifier.weight(1f))
      RoundIconButton(Icons.Filled.Search, "Search", onClick = { searching = !searching }, size = 24)
    }
    Spacer(Modifier.height(18.dp))

    if (searching) {
      OutlinedTextField(
        value = query,
        onValueChange = { query = it },
        label = { Text("搜索设置") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )
      Spacer(Modifier.height(8.dp))
      val hits = com.subplayer.app.data.searchSettings(
        com.subplayer.app.data.SETTINGS_INDEX,
        query,
      )
      if (query.isNotBlank() && hits.isEmpty()) {
        Text(
          "没有匹配的设置项",
          fontSize = 14.sp,
          color = Tokens.TextTertiary,
          modifier = Modifier.padding(vertical = 8.dp),
        )
      }
      hits.forEach { hit ->
        SettingsRow(
          icon = Icons.Filled.Search,
          title = hit.entry.title,
          subtitle = "${hit.entry.group} · ${hit.entry.subtitle}",
        ) {}
      }
      Spacer(Modifier.height(8.dp))
    }

    SettingsGroupLabel("PRO 版本")
    SettingsRow(
      icon = Icons.Filled.Info,
      title = "PRO 版本",
      subtitle = if (settings.proUnlocked) "已解锁（本地模拟，非真实计费）" else "点击解锁（本地模拟，非真实计费）",
      value = if (settings.proUnlocked) "已解锁" else "未解锁",
    ) { settings.togglePro() }

    SettingsGroupLabel("界面与外观")
    SettingsRow(
      icon = Icons.Filled.Language,
      title = "切换语言",
      subtitle = "应用内语言（立即生效，可能需重启）",
      value = settings.appLanguageLabel(),
    ) { settings.cycleAppLanguage() }
    SettingsRow(
      icon = Icons.Filled.Palette,
      title = "外观",
      subtitle = "点击切换 跟随系统 / 浅色 / 深色",
      value = settings.themeMode.label(),
    ) { settings.cycleTheme() }
    SettingsRow(
      icon = Icons.Filled.Tune,
      title = "视频排序",
      subtitle = "文件列表的排列方式",
      value = settings.videoSort.label(),
    ) { settings.cycleVideoSort() }
    SettingsRow(
      icon = Icons.Filled.Videocam,
      title = "视频内核",
      subtitle = "Media3 兼容性好；MPV 支持更多格式（硬解/HDR）",
      value = settings.videoEngine.label(),
    ) { settings.cycleVideoEngine() }

    if (settings.videoEngine == VideoEngine.MPV) {
      SettingsGroupLabel(
        if (settings.proUnlocked) "MPV 画质（PRO 已解锁）" else "MPV 画质（PRO 功能，未解锁）",
      )
      SettingsSwitchRow(
        icon = Icons.Filled.SlowMotionVideo,
        title = "运动补帧 (MEMC)",
        subtitle = "video-sync + interpolation，按屏幕刷新率插帧",
        checked = settings.mpvInterpolation,
        enabled = settings.proUnlocked,
      ) { settings.updateMpvInterpolation(it) }
      SettingsSwitchRow(
        icon = Icons.Filled.HdrOn,
        title = "HDR 提示合成器",
        subtitle = "target-colorspace-hint（直通档位下自动启用）",
        checked = settings.mpvHdrHint,
        enabled = settings.proUnlocked,
      ) { settings.updateMpvHdrHint(it) }
      SettingsRow(
        icon = Icons.Filled.HdrOn,
        title = "HDR 色调映射",
        subtitle = "直通交给系统，其余在 mpv 内映射（点击切换）",
        value = settings.hdrToneMapping.label,
      ) { settings.cycleHdrToneMapping() }
      SettingsRow(
        icon = Icons.Filled.VolumeUp,
        title = "音量归一化",
        subtitle = "ReplayGain：按单曲/专辑响度补偿",
        value = settings.replayGainMode.label,
      ) { settings.cycleReplayGainMode() }
      SettingsRow(
        icon = Icons.Filled.Code,
        title = "mpv 配置",
        subtitle = "编辑 mpv.conf、常用速查表、语法检查",
      ) { onOpenMpvConfig() }
      SettingsRow(
        icon = Icons.Filled.Memory,
        title = "解码模式",
        subtitle = "mediacodec 直出 / 拷贝 / 纯软件（重开播放生效）",
        value = settings.hwDecodeMode.label,
      ) { settings.cycleHwDecode() }
      SettingsRow(
        icon = Icons.Filled.Palette,
        title = "色彩预设",
        subtitle = "亮度/饱和/对比/色调/锐化组合（点击切换）",
        value = settings.videoFilter.label,
      ) { settings.cycleVideoFilter() }
      SettingsRow(
        icon = Icons.Filled.HdrOn,
        title = "Anime4K 超分",
        subtitle = "CNN 超分 + 高光钳制 + DoG 去模糊（点击切换档位）",
        value = settings.mpvAnime4kQuality.label,
      ) { if (settings.proUnlocked) settings.cycleMpvAnime4kQuality() }

      SettingsSwitchRow(
        icon = Icons.Filled.AutoAwesome,
        title = "去色带",
        subtitle = "mpv deband 滤镜，减轻渐变天空的色阶",
        checked = settings.mpvDeband,
        enabled = settings.proUnlocked,
      ) { settings.updateMpvDeband(it) }
    }
    SettingsGroupLabel("播放与控制")
    SettingsSwitchRow(
      icon = Icons.Filled.PlayArrow,
      title = "继续播放",
      subtitle = "记住上次位置，重新打开时接着播",
      checked = settings.resumeEnabled,
    ) { settings.updateResume(it) }
    SettingsSwitchRow(
      icon = Icons.Filled.VideoLibrary,
      title = "自动加载字幕",
      subtitle = "同目录同名 .srt/.ass/.vtt 自动挂载",
      checked = settings.autoSubtitleEnabled,
    ) { settings.updateAutoSubtitle(it) }
    SettingsGroupLabel("弹幕")
    SettingsRow(
      icon = Icons.Filled.PlayArrow,
      title = "弹幕透明度",
      subtitle = "当前 ${(settings.danmakuConfig.opacity * 100).toInt()}%",
      value = "点击调整",
    ) { settings.updateDanmakuOpacity(if (settings.danmakuConfig.opacity >= 0.99f) 1.0f else settings.danmakuConfig.opacity + 0.2f) }
    SettingsRow(
      icon = Icons.Filled.PlayArrow,
      title = "弹幕速度",
      subtitle = "漂移速度倍率",
      value = "%.1fx".format(settings.danmakuConfig.speed),
    ) {
      val next = when (settings.danmakuConfig.speed) {
        0.5f -> 1.0f
        1.0f -> 1.5f
        1.5f -> 2.0f
        2.0f -> 3.0f
        else -> 0.5f
      }
      settings.updateDanmakuSpeed(next)
    }
    SettingsRow(
      icon = Icons.Filled.PlayArrow,
      title = "弹幕字号",
      subtitle = "渲染字号",
      value = "${settings.danmakuConfig.fontSizeSp}sp",
    ) {
      val sizes = listOf(14, 16, 18, 20, 24, 28)
      val next = sizes.firstOrNull { it > settings.danmakuConfig.fontSizeSp } ?: sizes.first()
      settings.updateDanmakuFontSize(next)
    }
    SettingsSwitchRow(
      icon = Icons.Filled.PlayArrow,
      title = "显示顶部弹幕",
      subtitle = "B 站格式 type=5 的顶部固定弹幕",
      checked = settings.danmakuConfig.showTop,
    ) { settings.updateDanmakuShowTop(it) }
    SettingsSwitchRow(
      icon = Icons.Filled.PlayArrow,
      title = "显示底部弹幕",
      subtitle = "B 站格式 type=4 的底部固定弹幕",
      checked = settings.danmakuConfig.showBottom,
    ) { settings.updateDanmakuShowBottom(it) }
    SettingsGroupLabel("音画延迟")
    SettingsRow(
      icon = Icons.Filled.PlayArrow,
      title = "音频延迟",
      subtitle = "正值=声音延后，单位毫秒",
      value = "${settings.audioDelayMs}ms",
    ) {
      val steps = listOf(-1000, -500, -250, 0, 250, 500, 1000)
      val next = steps.firstOrNull { it > settings.audioDelayMs } ?: steps.first()
      settings.updateAudioDelay(next)
    }
    SettingsRow(
      icon = Icons.Filled.PlayArrow,
      title = "字幕延迟",
      subtitle = "正值=字幕延后，单位毫秒",
      value = "${settings.subtitleDelayMs}ms",
    ) {
      val steps = listOf(-1000, -500, -250, 0, 250, 500, 1000)
      val next = steps.firstOrNull { it > settings.subtitleDelayMs } ?: steps.first()
      settings.updateSubtitleDelay(next)
    }

    SettingsGroupLabel("播放速度")
    SettingsRow(
      icon = Icons.Filled.PlayArrow,
      title = "播放倍速",
      subtitle = "下次打开播放器生效",
      value = "%.1fx".format(settings.playbackSpeed),
    ) {
      val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
      val next = speeds.firstOrNull { it > settings.playbackSpeed } ?: speeds.first()
      settings.updatePlaybackSpeed(next)
    }
    SettingsRow(
      icon = Icons.Filled.Gesture,
      title = "手势",
      subtitle = "滑动 Seek / 双击暂停",
      value = "已启用",
    ) {}
    Spacer(Modifier.height(28.dp))
  }
}

@Composable
private fun SettingsGroupLabel(text: String) {
  Spacer(Modifier.height(14.dp))
  Text(
    text,
    fontSize = 15.sp,
    fontWeight = FontWeight.SemiBold,
    color = Tokens.Title,
    modifier = Modifier.padding(vertical = 8.dp),
  )
}

@Composable
private fun SettingsRow(
  icon: ImageVector,
  title: String,
  subtitle: String,
  value: String? = null,
  onClick: () -> Unit,
) {
  Row(
    Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      Modifier
        .size(56.dp)
        .clip(RoundedCornerShape(16.dp))
        .background(Tokens.ChipBg),
      contentAlignment = Alignment.Center,
    ) {
      Icon(icon, null, tint = Tokens.Title, modifier = Modifier.size(26.dp))
    }
    Spacer(Modifier.width(18.dp))
    Column(Modifier.weight(1f)) {
      Text(title, fontSize = 17.sp, color = Tokens.TextPrimary)
      Spacer(Modifier.height(3.dp))
      Text(subtitle, fontSize = 13.sp, color = Tokens.TextTertiary)
    }
    if (value != null) {
      Text(value, fontSize = 14.sp, color = Tokens.TextSecondary)
      Spacer(Modifier.width(8.dp))
    } else {
      Spacer(Modifier.width(4.dp))
    }
    Icon(Icons.Filled.ChevronRight, null, tint = Tokens.TextTertiary, modifier = Modifier.size(22.dp))
  }
}

@Composable
private fun SettingsSwitchRow(
  icon: ImageVector,
  title: String,
  subtitle: String,
  checked: Boolean,
  enabled: Boolean = true,
  onCheckedChange: (Boolean) -> Unit,
) {
  Row(
    Modifier.fillMaxWidth().padding(vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      Modifier
        .size(56.dp)
        .clip(RoundedCornerShape(16.dp))
        .background(Tokens.ChipBg),
      contentAlignment = Alignment.Center,
    ) {
      Icon(icon, null, tint = Tokens.Title, modifier = Modifier.size(26.dp))
    }
    Spacer(Modifier.width(18.dp))
    Column(Modifier.weight(1f)) {
      Text(title, fontSize = 17.sp, color = Tokens.TextPrimary)
      Spacer(Modifier.height(3.dp))
      Text(subtitle, fontSize = 13.sp, color = Tokens.TextTertiary)
    }
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      enabled = enabled,
      colors = androidx.compose.material3.SwitchDefaults.colors(
        checkedThumbColor = if (enabled) Tokens.AccentDeep else Tokens.TextTertiary,
        checkedTrackColor = if (enabled) Tokens.AccentSoft else Tokens.Divider,
        uncheckedThumbColor = if (enabled) Tokens.TextSecondary else Tokens.TextTertiary,
        uncheckedTrackColor = if (enabled) Tokens.ChipBg else Tokens.Divider,
      ),
    )
  }
}
