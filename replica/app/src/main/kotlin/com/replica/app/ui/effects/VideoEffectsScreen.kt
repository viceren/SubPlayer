package com.replica.app.ui.effects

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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.RadioButton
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
import com.replica.core.mpv.ShaderChain
import com.replica.core.mpv.ShaderChainStore
import com.replica.core.mpv.ShaderChains

/**
 * 视频效果链（SPEC 效果链）：Anime4K v4（MIT）shader 随包内置，选预设后
 * mpv 内核启动时通过 `--glsl-shaders` 加载（ExoPlayer 不生效）。
 */
@Composable
fun VideoEffectsScreen(onBack: () -> Unit) {
    val palette = neoColors()
    val context = LocalContext.current
    val store = remember { ShaderChainStore(context) }
    var selected by remember { mutableStateOf(store.selectedId()) }

    Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NeoIconButton(icon = Icons.Rounded.ArrowBack, description = "返回", onClick = onBack, tint = palette.title)
            Text("视频效果", color = palette.title, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp))
        }

        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = NeoDimens.screenPadding).padding(bottom = 40.dp),
        ) {
            Text(
                text = "Anime4K v4.0.1（MIT）shader 随包内置，无需下载；HDR 预设用 mpv 原生 tone-mapping。选择后下次播放生效，仅在 mpv 内核下生效（ExoPlayer 不加载）。",
                color = palette.secondaryText, fontSize = 12.sp,
            )
            Spacer(Modifier.height(14.dp))
            ShaderChains.all.forEach { chain ->
                ChainRow(
                    chain = chain,
                    checked = selected == chain.id,
                    onClick = {
                        store.select(chain.id)
                        selected = chain.id
                    },
                )
                Spacer(Modifier.height(10.dp))
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "提示：shader 会增加 GPU 负载，低端设备建议从 Mode C（降噪）开始；播放卡顿可切回「关闭」。",
                color = palette.secondaryText, fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun ChainRow(chain: ShaderChain, checked: Boolean, onClick: () -> Unit) {
    val palette = neoColors()
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(Color.White).clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = checked, onClick = onClick)
            Column(modifier = Modifier.weight(1f).padding(start = 6.dp)) {
                Text(chain.label, color = palette.title, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(3.dp))
                Text(chain.description, color = palette.secondaryText, fontSize = 12.sp)
                Text(
                    if (chain.options.isNotEmpty()) "mpv 原生选项（无 shader）"
                    else "${chain.shaders.size} 个 shader",
                    color = palette.secondaryText, fontSize = 11.sp,
                )
            }
            if (checked) {
                Icon(Icons.Rounded.Check, contentDescription = "已选", tint = Color(0xFF2B5ACF))
            }
        }
    }
}
