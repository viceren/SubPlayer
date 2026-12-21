package com.replica.app.ui.music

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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.replica.app.ui.components.NeoDimens
import com.replica.app.ui.components.NeoIconButton
import com.replica.app.ui.theme.neoColors
import com.replica.core.network.lyrics.LrcLibClient
import com.replica.core.network.lyrics.LyricLine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 歌词页：LRClib 拉取同步歌词 → 按播放位置逐行高亮。
 * [positionMs] 由外部按播放进度更新；点击行可回调 seek。
 */
@Composable
fun LyricsScreen(
    title: String,
    artist: String,
    album: String,
    durationSec: Int,
    positionMs: () -> Long,
    onBack: () -> Unit,
    onSeek: (Long) -> Unit = {},
) {
    val palette = neoColors()
    val client = remember { LrcLibClient() }
    var lines by remember { mutableStateOf<List<LyricLine>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableStateOf(0L) }

    LaunchedEffect(title, artist) {
        loading = true
        val result = runCatching {
            withContext(Dispatchers.IO) { client.fetch(title, artist, album, durationSec) }
        }
        lines = result.getOrNull()?.let { LrcLibClient.parse(it) }.orEmpty()
        message = when {
            result.exceptionOrNull() != null -> "歌词获取失败：${result.exceptionOrNull()?.message}"
            lines.isEmpty() -> "未找到同步歌词"
            else -> null
        }
        loading = false
    }
    // 每 200ms 刷新当前播放位置（由调用方提供当前位置）
    LaunchedEffect(Unit) {
        while (true) {
            tick = positionMs()
            kotlinx.coroutines.delay(200)
        }
    }

    val activeIndex = remember(tick, lines) {
        var idx = -1
        for (i in lines.indices) {
            if (lines[i].timeMs <= tick) idx = i else break
        }
        idx
    }

    Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NeoIconButton(icon = Icons.Rounded.ArrowBack, description = "返回", onClick = onBack, tint = palette.title)
            Column(modifier = Modifier.padding(start = 4.dp)) {
                Text("歌词", color = palette.title, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("$title · $artist", color = palette.secondaryText, fontSize = 11.sp)
            }
        }

        when {
            loading -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Color(0xFF2B5ACF))
            }
            lines.isEmpty() -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(message ?: "暂无歌词", color = palette.secondaryText, fontSize = 14.sp)
            }
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize().weight(1f),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    horizontal = NeoDimens.screenPadding, vertical = 24.dp,
                ),
            ) {
                itemsIndexed(lines) { index, line ->
                    val active = index == activeIndex
                    Text(
                        text = line.text,
                        color = if (active) Color(0xFF2B5ACF) else palette.secondaryText,
                        fontSize = if (active) 18.sp else 15.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onSeek(line.timeMs) }
                            .padding(vertical = 10.dp, horizontal = 8.dp),
                    )
                }
            }
        }
    }
}
