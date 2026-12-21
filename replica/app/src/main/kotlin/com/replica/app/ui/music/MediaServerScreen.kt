package com.replica.app.ui.music

import android.net.Uri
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import com.replica.app.ui.components.NeoDimens
import com.replica.app.ui.components.NeoIconButton
import com.replica.app.ui.theme.neoColors
import com.replica.core.network.mediaserver.MediaServerClient
import com.replica.core.network.mediaserver.MediaServerType
import com.replica.core.network.mediaserver.MediaTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 网络媒体库（Plex / Emby(Jellyfin) / Navidrome）：手动添加服务器 → 认证 → 拉曲目 → 播放。
 * 凭据只在内存中使用（不落 Room/SharedPreferences），token 由客户端内存缓存。
 */
@Composable
fun MediaServerScreen(onBack: () -> Unit) {
    val palette = neoColors()
    val context = LocalContext.current
    val scope = remember { CoroutineScope(Dispatchers.Main) }
    var serverType by remember { mutableStateOf(MediaServerType.EMBY) }
    var host by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var tracks by remember { mutableStateOf<List<MediaTrack>>(emptyList()) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var client by remember { mutableStateOf<MediaServerClient?>(null) }
    var current by remember { mutableStateOf<MediaTrack?>(null) }
    var playing by remember { mutableStateOf(false) }

    val player = remember {
        ExoPlayer.Builder(context).build().apply {
            addListener(object : androidx.media3.common.Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    message = "播放失败：${error.message}"
                }
            })
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }

    fun connect() {
        if (host.isBlank()) { message = "请填写服务器地址"; return }
        busy = true
        message = null
        scope.launch {
            val scheme = if (host.startsWith("http://") || host.startsWith("https://")) "" else "http://"
            val c = MediaServerClient(serverType, "$scheme$host", user, password)
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    if (!c.authenticate()) throw IllegalStateException("认证失败，请检查地址/账号/密码")
                    c.listAudio()
                }
            }
            busy = false
            result.onSuccess { list ->
                client = c
                tracks = list
                message = if (list.isEmpty()) "认证成功，但没有找到音频曲目" else "已加载 ${list.size} 首曲目"
            }.onFailure {
                message = "连接失败：${it.message ?: "未知错误"}"
            }
        }
    }

    fun play(track: MediaTrack) {
        current = track
        player.setMediaItem(MediaItem.fromUri(Uri.parse(track.streamUrl)))
        player.prepare()
        player.play()
    }

    Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NeoIconButton(icon = Icons.Rounded.ArrowBack, description = "返回", onClick = onBack, tint = palette.title)
            Text("网络媒体库", color = palette.title, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp))
        }

        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = NeoDimens.screenPadding).padding(bottom = 32.dp),
        ) {
            Text("服务器类型", color = palette.secondaryText, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            Row {
                MediaServerType.entries.forEach { t ->
                    Box(
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                            .background(if (serverType == t) Color(0xFF2B5ACF) else Color(0xFFE7ECF5))
                            .clickable { serverType = t; client = null; tracks = emptyList(); message = null }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            when (t) { MediaServerType.PLEX -> "Plex"; MediaServerType.EMBY -> "Emby/Jellyfin"; MediaServerType.NAVIDROME -> "Navidrome" },
                            color = if (serverType == t) Color.White else palette.title,
                            fontSize = 11.sp,
                        )
                    }
                    Spacer(Modifier.height(0.dp))
                }
            }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(value = host, onValueChange = { host = it }, label = { Text("服务器地址（如 192.168.1.10:8096）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = user, onValueChange = { user = it }, label = { Text("用户名") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text("密码") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(0xFF2B5ACF))
                    .clickable(enabled = !busy) { connect() }.padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(if (busy) "连接中…" else "连接并加载曲库", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            message?.let {
                Spacer(Modifier.height(10.dp))
                Text(it, color = if (it.startsWith("已加载") || it.startsWith("认证成功")) Color(0xFF2E7D32) else Color(0xFFC0392B), fontSize = 13.sp)
            }

            if (tracks.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text("曲目（${tracks.size}）", color = palette.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                LazyColumn(modifier = Modifier.fillMaxWidth().height(360.dp)) {
                    items(tracks) { track ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                .background(if (current?.id == track.id) Color(0xFFE7ECF5) else Color.White)
                                .clickable { play(track) }.padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            androidx.compose.material3.Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color(0xFF2B5ACF))
                            Column(modifier = Modifier.weight(1f).padding(start = 8.dp)) {
                                Text(track.title, color = palette.title, fontSize = 13.sp)
                                Text("${track.artist} · ${track.album}", color = palette.secondaryText, fontSize = 11.sp)
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                }
            }
            current?.let { track ->
                Spacer(Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth().background(Color(0xFFF6F8FC)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(track.title, color = palette.title, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Text(if (playing) "正在播放" else "已暂停", color = palette.secondaryText, fontSize = 11.sp)
                    }
                    Box(
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0xFF2B5ACF))
                            .clickable { if (playing) player.pause() else player.play() }.padding(10.dp),
                    ) {
                        androidx.compose.material3.Icon(
                            if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = null, tint = Color.White,
                        )
                    }
                }
            }
        }
    }
}
