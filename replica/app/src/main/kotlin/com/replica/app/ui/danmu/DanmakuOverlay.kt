package com.replica.app.ui.danmu

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.replica.core.danmu.DanmakuTimeline

/**
 * 弹幕叠加层：盖在视频画面上、不拦截手势。
 * 按当前播放时间从 [DanmakuTimeline] 取活跃弹幕，滚动弹幕从右向左移动。
 */
@Composable
fun DanmakuOverlay(
    danmaku: List<com.replica.core.danmu.Danmaku>,
    positionMs: Long,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    if (!enabled || danmaku.isEmpty()) return
    val timeSec = positionMs / 1000.0
    val active = DanmakuTimeline.active(danmaku, timeSec, windowSec = 8.0, trackCount = 8)
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val width = maxWidth
        val height = maxHeight
        active.forEach { item ->
            val color = Color(item.danmaku.color.toLong() or 0xFF000000L)
            val yFraction = when (item.danmaku.type) {
                5 -> 0.08f + (item.track % 2) * 0.06f // 顶部
                4 -> 0.86f + (item.track % 2) * 0.06f // 底部
                else -> 0.15f + (item.track % 6) * 0.11f // 滚动
            }
            // 滚动弹幕从右(1.0)向左(0.0)；顶/底居中
            val xFraction = if (item.danmaku.type == 1) 1f - item.progress else 0.5f
            Box(
                modifier = Modifier
                    .offset(x = width * xFraction, y = height * yFraction),
            ) {
                Text(
                    text = item.danmaku.text,
                    color = color,
                    fontSize = item.danmaku.fontSize.sp,
                    fontWeight = FontWeight.Bold,
                    style = TextStyle(),
                )
            }
        }
    }
}
