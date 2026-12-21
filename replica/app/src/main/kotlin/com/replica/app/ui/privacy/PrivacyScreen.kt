package com.replica.app.ui.privacy

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.replica.app.ui.components.NeoDimens
import com.replica.app.ui.components.NeoIconButton
import com.replica.app.ui.theme.neoColors
import com.replica.core.data.local.dao.PlaybackDao
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import androidx.lifecycle.ViewModel

/** 隐私与数据管理 ViewModel（清观看记录/播放进度）。 */
class PrivacyViewModel(private val dao: PlaybackDao) : ViewModel() {
    suspend fun recentCount(): Int = dao.recentCount()
    suspend fun clearHistory() {
        dao.clearRecent()
        dao.clearPlaybackState()
    }
}

/** 隐私与数据管理页（SPEC 安全/隐私）：只读展示 + 用户主动清除本地数据。 */
@Composable
fun PrivacyScreen(
    onBack: () -> Unit,
    vm: PrivacyViewModel = koinViewModel(),
) {
    val palette = neoColors()
    val scope = remember { CoroutineScope(Dispatchers.Main) }
    var recentCount by remember { mutableStateOf(-1) }
    var message by remember { mutableStateOf<String?>(null) }

    androidx.compose.runtime.LaunchedEffect(Unit) {
        recentCount = runCatching { vm.recentCount() }.getOrDefault(0)
    }

    Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NeoIconButton(icon = Icons.Rounded.ArrowBack, description = "返回", onClick = onBack, tint = palette.title)
            Text("隐私与安全", color = palette.title, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp))
        }

        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = NeoDimens.screenPadding).padding(top = 12.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).padding(16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Security, contentDescription = null, tint = Color(0xFF2B5ACF))
                    Text("本地数据", color = palette.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp))
                }
                Spacer(Modifier.height(12.dp))
                InfoLine("最近播放记录", if (recentCount >= 0) "$recentCount 条" else "读取中…")
                InfoLine("密钥存储", "AndroidKeyStore 加密，不进 Room/备份")
                InfoLine("凭据", "所有 API key 用户自填，不硬编码")
            }

            Spacer(Modifier.height(16.dp))
            Box(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(0xFFC0392B))
                    .clickable {
                        scope.launch {
                            val ok = runCatching { vm.clearHistory() }.isSuccess
                            message = if (ok) {
                                recentCount = 0
                                "已清除本地观看记录与播放进度"
                            } else "清除失败"
                        }
                    }.padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Delete, contentDescription = null, tint = Color.White)
                    Text("清除观看记录与播放进度", color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(start = 8.dp))
                }
            }
            message?.let {
                Spacer(Modifier.height(10.dp))
                Text(it, color = if (it.startsWith("已清除")) Color(0xFF2E7D32) else Color(0xFFC0392B), fontSize = 13.sp)
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "仅清除本机数据，不影响云端媒体库。清除后不可恢复。",
                color = palette.secondaryText, fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    val palette = neoColors()
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(label, color = palette.secondaryText, fontSize = 13.sp, modifier = Modifier.weight(0.4f))
        Text(value, color = palette.title, fontSize = 13.sp, modifier = Modifier.weight(0.6f))
    }
}
