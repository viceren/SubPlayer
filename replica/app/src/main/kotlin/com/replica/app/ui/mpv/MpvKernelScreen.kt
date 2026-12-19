package com.replica.app.ui.mpv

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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.replica.app.ui.UiVideoFile
import com.replica.app.ui.components.NeoDimens
import com.replica.app.ui.components.NeoIconButton
import com.replica.app.ui.formatBytes
import com.replica.app.ui.formatDuration
import com.replica.app.ui.theme.neoColors

/**
 * 「播放内核（mpv）」：显示真实 libmpv 加载状态与版本，并选择本地视频用原生内核试播。
 * 视觉沿用 NeoPlayer 固定浅色风格。
 */
@Composable
fun MpvKernelScreen(
    state: MpvKernelViewModel.UiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onPlay: (UiVideoFile) -> Unit,
) {
    val palette = neoColors()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NeoIconButton(
                icon = Icons.Rounded.ArrowBack,
                description = "返回",
                onClick = onBack,
                tint = palette.title,
            )
            Text(
                text = "播放内核",
                color = palette.title,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f).padding(start = 4.dp),
            )
            Text(
                text = "重新探测",
                color = Color(0xFF2B5ACF),
                fontSize = 13.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = !state.probing) { onRefresh() }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = NeoDimens.screenPadding)
                .padding(top = 8.dp, bottom = 40.dp),
        ) {
            // ---- 状态卡 ----
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "libmpv 原生内核",
                        color = palette.title,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.weight(1f))
                    if (state.probing) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(6.dp))
                        Text("探测中…", color = palette.secondaryText, fontSize = 12.sp)
                    } else {
                        val loaded = state.info?.nativeLoaded == true
                        Text(
                            text = if (loaded) "已加载" else "未加载",
                            color = if (loaded) Color(0xFF2E7D32) else Color(0xFFC0392B),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                InfoRow("mpv 版本", state.info?.mpvVersion ?: "—")
                InfoRow("FFmpeg", state.info?.ffmpegVersion ?: "—")
                InfoRow("视频输出", "gpu · gpu-context=android · mediacodec 硬解")
                state.info?.error?.let { err ->
                    Spacer(Modifier.height(6.dp))
                    Text(err, color = Color(0xFFC0392B), fontSize = 12.sp)
                }
                state.message?.let { msg ->
                    Spacer(Modifier.height(6.dp))
                    Text(msg, color = Color(0xFFC0392B), fontSize = 12.sp)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "主播放器默认走 Media3 ExoPlayer；在播放器「更多设置 → 播放内核」可切换为 mpv 原生内核。" +
                        "libmpv/FFmpeg 为 GPL/LGPL 组件，分发需按 REPLICA-SPEC 第 19 节履行源码提供义务。",
                    color = palette.secondaryText,
                    fontSize = 11.sp,
                )
            }

            Spacer(Modifier.height(20.dp))
            Text(
                text = "本地视频 · 用 mpv 试播",
                color = palette.title,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(8.dp))

            if (state.videos.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White)
                        .padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (state.probing) "正在读取本地视频…" else "没有本地视频：请先添加视频并授予媒体访问权限",
                        color = palette.secondaryText,
                        fontSize = 13.sp,
                    )
                }
            } else {
                state.videos.forEach { video ->
                    MpvVideoRow(video, onClick = { onPlay(video) })
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    val palette = neoColors()
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(label, color = palette.secondaryText, fontSize = 13.sp, modifier = Modifier.width(84.dp))
        Text(value, color = palette.title, fontSize = 13.sp, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun MpvVideoRow(video: UiVideoFile, onClick: () -> Unit) {
    val palette = neoColors()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(palette.iconTint),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Movie,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = video.displayName,
                color = palette.title,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "${formatDuration(video.durationMs)} · ${formatBytes(video.sizeBytes)} · ${video.path}",
                color = palette.secondaryText,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text("mpv 试播", color = Color(0xFF2B5ACF), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}
