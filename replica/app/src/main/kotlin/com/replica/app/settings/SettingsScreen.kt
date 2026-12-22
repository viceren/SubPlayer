package com.replica.app.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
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

/** 设置中心：基础设置 + 各功能入口状态。 */
@Composable
fun SettingsScreen(
    state: SettingsViewModel.UiState,
    onBack: () -> Unit,
    onDarkThemeChange: (Boolean) -> Unit,
    onOpenSubtitleKeys: () -> Unit,
    onOpenMpvKernel: () -> Unit,
    onOpenDeveloperOptions: () -> Unit = {},
    onOpenVideoEffects: () -> Unit = {},
    onOpenWordBook: () -> Unit = {},
    onOpenPrivacyFolder: () -> Unit = {},
    onOpenDefaultPlayer: () -> Unit = {},
) {
    val palette = neoColors(state.darkTheme)
    Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NeoIconButton(icon = Icons.Rounded.ArrowBack, description = "返回", onClick = onBack, tint = palette.title)
            Text("设置", color = palette.title, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp))
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = NeoDimens.screenPadding)
                .padding(bottom = 40.dp),
        ) {
            SectionTitle("基础", palette.title)
            Card {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("深色主题", color = palette.title, fontSize = 14.sp)
                        Text("切换应用整体配色", color = palette.secondaryText, fontSize = 11.sp)
                    }
                    Switch(checked = state.darkTheme, onCheckedChange = onDarkThemeChange)
                }
            }

            Spacer(Modifier.height(18.dp))
            SectionTitle("播放与内容", palette.title)
            Card {
                SettingRow("播放内核", state.kernel.label, onOpenMpvKernel)
                SettingRow("硬件解码", state.decoder.label, onOpenMpvKernel)
                SettingRow("视频效果", "Anime4K 画质增强（仅 mpv）", onOpenVideoEffects)
                SettingRow("单词本", "保存字幕中的生词", onOpenWordBook)
                SettingRow("私密文件夹", "隐藏本地视频目录", onOpenPrivacyFolder)
                SettingRow("默认播放器", "系统默认打开视频方式", onOpenDefaultPlayer)
                SettingRow("字幕源密钥", "已配置/未配置（点开填写）", onOpenSubtitleKeys)
            }

            Spacer(Modifier.height(18.dp))
            SectionTitle("高级", palette.title)
            Card {
                SettingRow("开发者选项", "调试日志 / mpv 高级选项", onOpenDeveloperOptions)
            }

            Spacer(Modifier.height(14.dp))
            Text(
                text = "深色主题即时生效；播放内核与解码档位在播放器「更多设置」中也可切换。",
                color = palette.secondaryText,
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String, color: Color) {
    Text(text, color = color, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White)
            .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        content()
    }
}

@Composable
private fun SettingRow(label: String, value: String, onClick: () -> Unit) {
    val palette = neoColors()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = palette.title, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Text(value, color = Color(0xFF2B5ACF), fontSize = 13.sp)
        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, tint = palette.secondaryText, modifier = Modifier.padding(start = 4.dp).height(14.dp))
    }
}
