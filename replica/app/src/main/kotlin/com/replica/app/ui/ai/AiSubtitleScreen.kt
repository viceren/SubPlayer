package com.replica.app.ui.ai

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.replica.app.ui.UiVideoFile
import com.replica.app.ui.components.NeoDimens
import com.replica.app.ui.components.NeoIconButton
import com.replica.app.ui.theme.neoColors

/** AI 字幕生成页：选视频 → 抽音轨 → 云端转录 → SRT（可在播放器挂载）。 */
@Composable
fun AiSubtitleScreen(
    state: AiSubtitleViewModel.UiState,
    videos: List<UiVideoFile>,
    onBack: () -> Unit,
    onGenerate: (UiVideoFile) -> Unit,
    onOpenKeySettings: () -> Unit,
    onOpenAsrModels: () -> Unit = {},
) {
    val palette = neoColors()
    Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NeoIconButton(icon = Icons.Rounded.ArrowBack, description = "返回", onClick = onBack, tint = palette.title)
            Text(
                text = "AI 字幕生成",
                color = palette.title,
                fontSize = 22.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                modifier = Modifier.padding(start = 4.dp),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = NeoDimens.screenPadding)
                .padding(bottom = 40.dp),
        ) {
            // 状态卡
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                val ready = state.onDeviceModel != null || state.hasKey
                Text(
                    text = when {
                        state.onDeviceModel != null -> "端侧转录已就绪（${state.onDeviceModel}）"
                        state.hasKey -> "云端转录已就绪（OpenAI 兼容）"
                        else -> "尚未配置 API key 或端侧模型"
                    },
                    color = if (ready) Color(0xFF2E7D32) else Color(0xFFC0392B),
                    fontSize = 14.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (state.onDeviceModel != null) {
                        "流程：抽取音轨 → 端侧离线转写 → 生成 SRT。无需网络与 API key；已安装模型时优先端侧。"
                    } else {
                        "流程：抽取音轨 → 云端转录 → 生成 SRT。key 由用户自备；也可下载端侧模型离线转写。"
                    },
                    color = palette.secondaryText,
                    fontSize = 12.sp,
                )
                if (state.onDeviceModel == null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "去下载端侧模型（离线转写）›",
                        color = Color(0xFF2B5ACF),
                        fontSize = 13.sp,
                        modifier = Modifier.clickable { onOpenAsrModels() },
                    )
                }
                if (!state.hasKey) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "去配置 API key ›",
                        color = Color(0xFF2B5ACF),
                        fontSize = 13.sp,
                        modifier = Modifier.clickable { onOpenKeySettings() },
                    )
                }
                if (state.busy) {
                    Spacer(Modifier.height(10.dp))
                    Text("${state.stage} ${(state.progress * 100).toInt()}%", color = palette.title, fontSize = 13.sp)
                    LinearProgressIndicator(
                        progress = { state.progress },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                        color = Color(0xFF2B5ACF),
                    )
                }
                state.message?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, color = palette.secondaryText, fontSize = 12.sp)
                }
            }

            Spacer(Modifier.height(18.dp))
            Text("选择视频生成字幕", color = palette.title, fontSize = 16.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            if (videos.isEmpty()) {
                Text("没有本地视频", color = palette.secondaryText, fontSize = 13.sp)
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                    items(videos) { video ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White)
                                .clickable(enabled = !state.busy) { onGenerate(video) }
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(video.displayName, color = palette.title, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Spacer(Modifier.height(2.dp))
                                Text(video.path, color = palette.secondaryText, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Spacer(Modifier.width(8.dp))
                            Text("生成", color = Color(0xFF2B5ACF), fontSize = 13.sp)
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
        }
    }
}
