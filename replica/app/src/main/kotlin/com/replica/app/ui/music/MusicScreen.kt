package com.replica.app.ui.music

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import com.replica.app.ui.components.NeoDimens
import com.replica.app.ui.theme.neoColors

/**
 * 本地音乐（SPEC 音乐线 P2 的本地子集）：扫描本地音频 → 列表 → 点击播放。
 * 用独立 ExoPlayer 实例播放；仅本地文件，无网络媒体库（Plex/Emby/Navidrome 属后续）。
 */
@Composable
fun LocalMusicScreen(
    onPlaybackError: (String) -> Unit = {},
    onOpenMediaServer: () -> Unit = {},
    onOpenLyrics: (UiAudioFile, () -> Long, (Long) -> Unit) -> Unit = { _, _, _ -> },
) {
    val palette = neoColors()
    val context = LocalContext.current
    val scanner = remember { LocalAudioScanner(context, com.replica.core.common.DefaultAppDispatchers()) }
    var songs by remember { mutableStateOf<List<UiAudioFile>>(emptyList()) }
    var current by remember { mutableStateOf<UiAudioFile?>(null) }
    var playing by remember { mutableStateOf(false) }
    // READ_MEDIA_AUDIO 运行时权限：未授予时先申请，授予/拒绝后都刷新列表
    var audioGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_AUDIO) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        audioGranted = granted
    }
    LaunchedEffect(audioGranted) {
        if (audioGranted) songs = scanner.scanAll()
    }
    LaunchedEffect(Unit) {
        if (!audioGranted) permissionLauncher.launch(Manifest.permission.READ_MEDIA_AUDIO)
    }
    val player = remember {
        ExoPlayer.Builder(context).build().apply {
            addListener(object : androidx.media3.common.Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    playing = isPlaying
                }

                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    onPlaybackError("播放失败：${error.message}")
                }
            })
        }
    }
    DisposableEffect(player) {
        onDispose { player.release() }
    }
    fun play(song: UiAudioFile) {
        current = song
        player.setMediaItem(MediaItem.fromUri(Uri.parse(song.uri)))
        player.prepare()
        player.play()
        com.replica.app.ui.music.MusicWidgetProvider.updateAll(
            context, song.title, "${song.artist} · 正在播放",
        )
    }

    Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
        Text(
            "本地音乐",
            color = palette.title,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.statusBarsPadding().padding(horizontal = NeoDimens.screenPadding, vertical = 12.dp),
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = NeoDimens.screenPadding)
                .clip(RoundedCornerShape(10.dp)).background(Color(0xFFE7ECF5))
                .clickable(onClick = onOpenMediaServer).padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Cloud, contentDescription = null, tint = Color(0xFF2B5ACF))
            Spacer(Modifier.height(0.dp))
            Text("连接网络媒体库（Plex / Emby / Navidrome）", color = Color(0xFF2B5ACF), fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp))
        }
        Spacer(Modifier.height(10.dp))

        if (songs.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = palette.iconTint, modifier = Modifier.height(48.dp))
                    Spacer(Modifier.height(12.dp))
                    Text(if (audioGranted) "暂无音乐" else "需要音频权限", color = palette.title, fontSize = 16.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (audioGranted) "扫描本地音频文件后显示在这里" else "授予“音乐和音频”权限后扫描本地音乐",
                        color = palette.secondaryText, fontSize = 12.sp,
                    )
                    if (!audioGranted) {
                        Spacer(Modifier.height(12.dp))
                        Box(
                            modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xFF2B5ACF))
                                .clickable { permissionLauncher.launch(Manifest.permission.READ_MEDIA_AUDIO) }
                                .padding(horizontal = 20.dp, vertical = 10.dp),
                        ) {
                            Text("授予权限", color = Color.White, fontSize = 14.sp)
                        }
                    }
                }
            }
            return@Column
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize().weight(1f),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = NeoDimens.screenPadding, end = NeoDimens.screenPadding, bottom = 16.dp,
            ),
        ) {
            items(songs) { song ->
                Row(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                        .background(if (current?.id == song.id) Color(0xFFE7ECF5) else Color.White)
                        .clickable { play(song) }
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        if (current?.id == song.id && playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = Color(0xFF2B5ACF),
                    )
                    Column(modifier = Modifier.weight(1f).padding(start = 10.dp)) {
                        Text(song.title, color = palette.title, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text("${song.artist} · ${song.album}", color = palette.secondaryText, fontSize = 11.sp)
                    }
                    Text(formatAudioDuration(song.durationMs), color = palette.secondaryText, fontSize = 12.sp)
                }
                Spacer(Modifier.height(8.dp))
            }
        }

        current?.let { song ->
            Row(
                modifier = Modifier.fillMaxWidth().background(Color(0xFFF6F8FC)).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = Color(0xFF2B5ACF))
                Column(modifier = Modifier.weight(1f).padding(start = 8.dp)) {
                    Text(song.title, color = palette.title, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text(if (playing) "正在播放" else "已暂停", color = palette.secondaryText, fontSize = 11.sp)
                }
                Box(
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0xFF2B5ACF))
                        .clickable {
                            if (playing) player.pause() else player.play()
                            current?.let { s ->
                                com.replica.app.ui.music.MusicWidgetProvider.updateAll(
                                    context, s.title, "${s.artist} · ${if (playing) "已暂停" else "正在播放"}",
                                )
                            }
                        }
                        .padding(10.dp),
                ) {
                    Icon(
                        if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (playing) "暂停" else "播放",
                        tint = Color.White,
                    )
                }
                Box(
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0xFFE7ECF5))
                        .clickable { onOpenLyrics(song, { player.currentPosition }, { player.seekTo(it) }) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Text("歌词", color = Color(0xFF2B5ACF), fontSize = 13.sp)
                }
            }
        }
    }
}
