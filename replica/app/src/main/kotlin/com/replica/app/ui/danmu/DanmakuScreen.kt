package com.replica.app.ui.danmu

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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

/** 弹幕搜索/预览页：按当前视频名匹配 dandanplay 剧集并列出弹幕。 */
@Composable
fun DanmakuScreen(
    state: DanmakuViewModel.UiState,
    videoName: String,
    onBack: () -> Unit,
    onSearch: () -> Unit,
) {
    val palette = neoColors()
    Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NeoIconButton(icon = Icons.Rounded.ArrowBack, description = "返回", onClick = onBack, tint = palette.title)
            Text(
                text = "弹幕",
                color = palette.title,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 4.dp),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = NeoDimens.screenPadding)
                .padding(bottom = 40.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Text("当前视频", color = palette.secondaryText, fontSize = 12.sp)
                Spacer(Modifier.height(2.dp))
                Text(videoName, color = palette.title, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF2B5ACF))
                        .clickable(enabled = !state.loading) { onSearch() }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (state.loading) {
                        CircularProgressIndicator(color = Color.White, modifier = Modifier.height(18.dp).fillMaxWidth(0.06f), strokeWidth = 2.dp)
                    } else {
                        Text("搜索弹幕", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            state.sourceTitle?.let {
                Text("匹配：$it", color = Color(0xFF2E7D32), fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
            }
            state.message?.let {
                Text(it, color = Color(0xFFC0392B), fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
            }

            if (state.danmaku.isNotEmpty()) {
                Text("弹幕 ${state.danmaku.size} 条", color = palette.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                LazyColumn(modifier = Modifier.fillMaxSize().heightIn(max = 500.dp)) {
                    items(state.danmaku.take(200)) { d ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${d.timeSec.toInt()}s",
                                color = Color(0xFF2B5ACF),
                                fontSize = 12.sp,
                                modifier = Modifier.padding(end = 10.dp),
                            )
                            Text(d.text, color = palette.title, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}
