package com.replica.app.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.replica.app.ui.components.NeoDimens
import com.replica.app.ui.components.NeoIconButton
import com.replica.app.ui.theme.neoColors

/** 壁纸主题（SPEC 设置项）：4 套预设背景色，选择后全局即时生效。 */
@Composable
fun WallpaperScreen(onBack: () -> Unit) {
    val palette = neoColors()
    val context = LocalContext.current
    var selected by remember { mutableStateOf(AppPrefs.wallpaper(context)) }
    val options = listOf(
        Triple("default", "默认", 0xFFF6F8FC),
        Triple("warm", "暖白", 0xFFFFF6EC),
        Triple("cool", "淡蓝", 0xFFEEF4FF),
        Triple("mint", "薄荷", 0xFFEFF8F3),
    )

    Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NeoIconButton(icon = Icons.Rounded.ArrowBack, description = "返回", onClick = onBack, tint = palette.title)
            Text("壁纸主题", color = palette.title, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp))
        }

        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = NeoDimens.screenPadding).padding(top = 12.dp),
        ) {
            Text("选择应用背景色", color = palette.secondaryText, fontSize = 13.sp)
            Spacer(Modifier.height(16.dp))
            options.forEach { (key, label, colorArgb) ->
                Row(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .background(Color.White)
                        .clickable {
                            AppPrefs.setWallpaper(context, key)
                            selected = key
                        }
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier.size(40.dp).clip(RoundedCornerShape(8.dp))
                            .background(Color(colorArgb))
                            .border(1.dp, Color(0xFFD4DCEA), RoundedCornerShape(8.dp)),
                    )
                    Text(label, color = palette.title, fontSize = 14.sp, modifier = Modifier.weight(1f).padding(start = 12.dp))
                    if (selected == key) {
                        Icon(Icons.Rounded.Check, contentDescription = "已选", tint = Color(0xFF2B5ACF))
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
            Spacer(Modifier.height(8.dp))
            Text("选择后立即生效；深色主题开启时壁纸色不适用。", color = palette.secondaryText, fontSize = 12.sp)
        }
    }
}
