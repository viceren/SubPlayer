package com.replica.app.ui.mediainfo

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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

/** 媒体信息页：展示视频容器的只读元数据。 */
@Composable
fun MediaInfoScreen(
    info: MediaInfo?,
    loading: Boolean,
    onBack: () -> Unit,
) {
    val palette = neoColors()
    Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NeoIconButton(icon = Icons.Rounded.ArrowBack, description = "返回", onClick = onBack, tint = palette.title)
            Text("媒体信息", color = palette.title, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp))
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = NeoDimens.screenPadding)
                .padding(bottom = 40.dp),
        ) {
            if (loading) {
                Spacer(Modifier.height(60.dp))
                CircularProgressIndicator(color = Color(0xFF2B5ACF))
            } else if (info == null) {
                Spacer(Modifier.height(60.dp))
                Text("无法读取媒体信息（文件不存在或格式不支持）", color = palette.secondaryText, fontSize = 14.sp)
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    info.rows().forEach { (label, value) ->
                        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                            Text(label, color = palette.secondaryText, fontSize = 13.sp, modifier = Modifier.weight(0.35f))
                            Text(value, color = palette.title, fontSize = 13.sp, modifier = Modifier.weight(0.65f))
                        }
                    }
                }
            }
        }
    }
}
