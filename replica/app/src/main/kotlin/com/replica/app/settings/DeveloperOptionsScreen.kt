package com.replica.app.settings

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.replica.app.ui.components.NeoDimens
import com.replica.app.ui.components.NeoIconButton
import com.replica.app.ui.theme.neoColors
import com.replica.core.common.AppLog
import com.replica.core.mpv.DeveloperOptions

/**
 * 开发者选项（SPEC：mpv 高级项折叠进「开发者选项」）。
 * - 调试日志开关（立即生效并持久化）
 * - 自定义 mpv 选项（多行 key=value，下次 mpv 播放生效）
 */
@Composable
fun DeveloperOptionsScreen(onBack: () -> Unit) {
    val palette = neoColors()
    val context = LocalContext.current
    val options = remember { DeveloperOptions(context) }
    var debugLogs by remember { mutableStateOf(options.debugLogsEnabled()) }
    var mpvText by remember { mutableStateOf(options.customMpvOptionsText()) }
    var message by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NeoIconButton(icon = Icons.Rounded.ArrowBack, description = "返回", onClick = onBack, tint = palette.title)
            Text("开发者选项", color = palette.title, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp))
        }

        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = NeoDimens.screenPadding).padding(bottom = 40.dp),
        ) {
            Text("诊断", color = palette.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Column(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(Color.White).padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("调试日志", color = palette.title, fontSize = 14.sp)
                        Text("写入 DEBUG 级日志，默认关闭；排障时开启（立即生效）", color = palette.secondaryText, fontSize = 11.sp)
                    }
                    Switch(
                        checked = debugLogs,
                        onCheckedChange = { enabled ->
                            debugLogs = enabled
                            options.setDebugLogsEnabled(enabled)
                            AppLog.debugEnabled = enabled
                        },
                    )
                }
            }

            Spacer(Modifier.height(18.dp))
            Text("mpv 高级选项", color = palette.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = mpvText,
                onValueChange = { mpvText = it },
                modifier = Modifier.fillMaxWidth(),
                minLines = 6,
                label = { Text("每行一个选项，如 cache=yes 或 --demuxer-max-bytes=128MiB") },
                textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
            )
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF2B5ACF))
                    .clickable {
                        options.setCustomMpvOptionsText(mpvText)
                        message = "已保存，下次 mpv 播放生效"
                    }.padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("保存 mpv 选项", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            message?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = Color(0xFF2E7D32), fontSize = 13.sp)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "自定义选项在默认 mpv 配置之后注入（可覆盖默认值），仅 mpv 内核生效，下次播放生效。" +
                    "# 开头为注释，空行忽略；非法行会被忽略。",
                color = palette.secondaryText, fontSize = 12.sp,
            )
        }
    }
}
