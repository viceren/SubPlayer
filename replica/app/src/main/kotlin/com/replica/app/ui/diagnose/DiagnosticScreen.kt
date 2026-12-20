package com.replica.app.ui.diagnose

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.replica.app.ui.components.NeoDimens
import com.replica.app.ui.components.NeoIconButton
import com.replica.app.ui.theme.neoColors

/** 诊断报告页：系统/应用信息 + 日志摘要 + 复制到剪贴板。 */
@Composable
fun DiagnosticScreen(onBack: () -> Unit) {
    val palette = neoColors()
    val context = LocalContext.current
    var report by remember { mutableStateOf(DiagnosticReader.build(context)) }
    var copied by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NeoIconButton(icon = Icons.Rounded.ArrowBack, description = "返回", onClick = onBack, tint = palette.title)
            Text("诊断报告", color = palette.title, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp))
        }

        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = NeoDimens.screenPadding).padding(bottom = 40.dp),
        ) {
            Box(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF2B5ACF)).clickable {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("SubPlayer 诊断报告", report.toText()))
                        copied = true
                    }.padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(if (copied) "已复制到剪贴板 ✓" else "复制诊断报告", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(12.dp))
            Text("重新生成", color = Color(0xFF2B5ACF), fontSize = 13.sp, modifier = Modifier.clickable { report = DiagnosticReader.build(context); copied = false })

            Spacer(Modifier.height(14.dp))
            Column(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).padding(16.dp),
            ) {
                InfoLine("应用版本", report.appVersion)
                InfoLine("Android", "${report.androidVersion} (SDK ${report.sdkLevel})")
                InfoLine("设备", "${report.manufacturer} ${report.model} (${report.device})")
                InfoLine("ABI", report.abis.joinToString(", "))
                InfoLine("内存", "${report.totalMemoryMb} MB")
                InfoLine("存储", "${report.storageFreeMb} MB 可用 / ${report.storageTotalMb} MB")
                InfoLine("生成时间", report.generatedAt)
            }

            Spacer(Modifier.height(16.dp))
            Text("最近日志", color = palette.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Column(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF101623)).padding(10.dp),
            ) {
                Text(
                    text = report.logTail.ifBlank { "(无日志)" },
                    color = Color(0xFFB8E0B8),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    val palette = neoColors()
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Text(label, color = palette.secondaryText, fontSize = 13.sp, modifier = Modifier.weight(0.3f))
        Text(value, color = palette.title, fontSize = 13.sp, modifier = Modifier.weight(0.7f))
    }
}
