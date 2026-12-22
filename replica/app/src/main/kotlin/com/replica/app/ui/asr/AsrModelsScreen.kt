package com.replica.app.ui.asr

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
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
import com.replica.app.ui.components.NeoDimens
import com.replica.app.ui.components.NeoIconButton
import com.replica.app.ui.formatBytes
import com.replica.app.ui.theme.neoColors

/**
 * 端侧 ASR 模型管理页：列出模型、按需下载安装、删除。
 * 已接入 sherpa-onnx 端侧推理（SenseVoice / Paraformer）；其余模型标注「暂未接入」。
 */
@Composable
fun AsrModelsScreen(
    state: AsrModelsViewModel.UiState,
    onBack: () -> Unit,
    onDownload: (com.replica.core.ai.AsrModel) -> Unit,
    onCancel: (com.replica.core.ai.AsrModel) -> Unit,
    onDelete: (com.replica.core.ai.AsrModel) -> Unit,
) {
    val palette = neoColors()
    Box(modifier = Modifier.fillMaxSize().background(palette.background)) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().statusBarsPadding()
                    .padding(start = 4.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NeoIconButton(icon = Icons.Rounded.ArrowBack, description = "返回", onClick = onBack, tint = palette.title)
                Text(
                    text = "端侧字幕（模型）",
                    color = palette.title,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f).padding(start = 4.dp),
                )
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = NeoDimens.screenPadding,
                    end = NeoDimens.screenPadding,
                    top = 8.dp,
                    bottom = 48.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    Text(
                        text = "模型按需下载，不随包发布；当前已占用 ${formatBytes(state.totalBytes)}。" +
                            "已支持 SenseVoice / Paraformer / Moonshine / ReazonSpeech 端侧离线转写：下载安装后在「AI 字幕生成」中自动优先使用，无需网络与 API key。",
                        color = palette.secondaryText,
                        fontSize = 12.sp,
                    )
                }
                state.message?.let { msg ->
                    item {
                        Text(msg, color = Color(0xFF2B5ACF), fontSize = 13.sp)
                    }
                }
                items(state.rows, key = { it.model.id }) { row ->
                    AsrModelRow(row, onDownload, onCancel, onDelete)
                }
            }
        }
    }
}

@Composable
private fun AsrModelRow(
    row: AsrModelsViewModel.ModelRow,
    onDownload: (com.replica.core.ai.AsrModel) -> Unit,
    onCancel: (com.replica.core.ai.AsrModel) -> Unit,
    onDelete: (com.replica.core.ai.AsrModel) -> Unit,
) {
    val palette = neoColors()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(row.model.displayName, color = palette.title, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "约 ${formatBytes(row.model.approximateBytes)} · ${row.model.languages.joinToString("/")}" +
                        if (row.model.notes.isNotBlank()) " · ${row.model.notes}" else "",
                    color = palette.secondaryText,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            when {
                row.downloading -> {
                    Text(
                        text = if (row.progress >= 0) "${row.progress}%" else "下载中",
                        color = Color(0xFF2B5ACF),
                        fontSize = 13.sp,
                        modifier = Modifier.clickable { onCancel(row.model) }.padding(8.dp),
                    )
                }
                row.downloaded -> {
                    NeoIconButton(
                        icon = Icons.Rounded.Delete,
                        description = "删除模型",
                        onClick = { onDelete(row.model) },
                        tint = Color(0xFFC0392B),
                    )
                }
                else -> {
                    if (row.supported) {
                        NeoIconButton(
                            icon = Icons.Rounded.Download,
                            description = "下载模型",
                            onClick = { onDownload(row.model) },
                            tint = Color(0xFF2B5ACF),
                        )
                    } else {
                        Text(
                            text = "暂未接入",
                            color = palette.secondaryText,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(8.dp),
                        )
                    }
                }
            }
        }
        if (row.downloading && row.progress >= 0) {
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier.fillMaxWidth().height(4.dp)
                    .clip(RoundedCornerShape(2.dp)).background(Color(0xFFE3E9F4)),
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth(row.progress / 100f).height(4.dp)
                        .clip(RoundedCornerShape(2.dp)).background(Color(0xFF2B5ACF)),
                )
            }
        }
    }
}
