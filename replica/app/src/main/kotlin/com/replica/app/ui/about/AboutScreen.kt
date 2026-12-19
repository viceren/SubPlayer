package com.replica.app.ui.about

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.replica.app.BuildConfig
import com.replica.app.ui.components.NeoDimens
import com.replica.app.ui.components.NeoIconButton
import com.replica.app.ui.theme.neoColors

/**
 * 关于页：应用版本、源码仓库（GPL 合规要求）、第三方许可证与源码获取方式。
 *
 * 复刻文档第 19 节要求：使用 GPL 组件（本应用含 libmpv/FFmpeg 原生库）时，
 * 必须在应用内“关于”页提供源码托管地址。这里如实列出：
 * - 本应用源码（含复刻版所有改动）；
 * - libmpv / FFmpeg 上游源码；
 * - 内置字体 Noto Sans SC 的 OFL 许可证。
 */
@Composable
fun AboutScreen(onBack: () -> Unit) {
    val palette = neoColors()
    val context = LocalContext.current

    fun openUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 4.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NeoIconButton(icon = Icons.Rounded.ArrowBack, description = "返回", onClick = onBack, tint = palette.title)
            Text(
                text = "关于",
                color = palette.title,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 4.dp),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = NeoDimens.screenPadding)
                .padding(top = 8.dp, bottom = 40.dp),
        ) {
            // 应用信息卡
            InfoCard {
                InfoRow(Icons.Rounded.Info, "应用", "SubPlayer（NeoPlayer 复刻版）")
                InfoRow(Icons.Rounded.Code, "版本", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            }

            Spacer(Modifier.height(18.dp))
            SectionTitle("源码与许可证（GPL 合规）")
            Spacer(Modifier.height(8.dp))
            InfoCard {
                LinkRow(
                    icon = Icons.Rounded.Code,
                    title = "本应用源码",
                    subtitle = "github.com/viceren/SubPlayer",
                    onClick = { openUrl(REPO_URL) },
                )
                LinkRow(
                    icon = Icons.Rounded.Code,
                    title = "libmpv / mpv 上游源码",
                    subtitle = "github.com/mpv-player/mpv",
                    onClick = { openUrl(MPV_URL) },
                )
                LinkRow(
                    icon = Icons.Rounded.Code,
                    title = "FFmpeg 上游源码",
                    subtitle = "github.com/FFmpeg/FFmpeg",
                    onClick = { openUrl(FFMPEG_URL) },
                )
                LinkRow(
                    icon = Icons.Rounded.Code,
                    title = "libmpv-android 构建",
                    subtitle = "github.com/jarnedemeulemeester/libmpv-android",
                    onClick = { openUrl(LIBMPV_ANDROID_URL) },
                )
                LinkRow(
                    icon = Icons.Rounded.Description,
                    title = "第三方许可证声明",
                    subtitle = "THIRD-PARTY-NOTICES（仓库根目录）",
                    onClick = { openUrl("$REPO_URL/blob/main/THIRD-PARTY-NOTICES.md") },
                )
            }

            Spacer(Modifier.height(14.dp))
            Text(
                text = "本应用包含 libmpv / FFmpeg 原生库（GPL/LGPL 系列许可证）。" +
                    "按 GPL 要求，分发时应提供对应源码：完整复刻版源码见上方“本应用源码”，" +
                    "上游组件源码见各项目地址。许可证详情见 THIRD-PARTY-NOTICES.md。",
                color = palette.secondaryText,
                fontSize = 12.sp,
                lineHeight = 18.sp,
            )
        }
    }
}

@Composable
private fun InfoCard(content: @Composable () -> Unit) {
    val palette = neoColors()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        content()
    }
}

@Composable
private fun SectionTitle(text: String) {
    val palette = neoColors()
    Text(text, color = palette.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun InfoRow(icon: ImageVector, label: String, value: String) {
    val palette = neoColors()
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = palette.iconTint, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(label, color = palette.secondaryText, fontSize = 13.sp, modifier = Modifier.width(64.dp))
        Text(value, color = palette.title, fontSize = 13.sp, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun LinkRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    val palette = neoColors()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = Color(0xFF2B5ACF), modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = palette.title, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = palette.secondaryText, fontSize = 11.sp)
        }
    }
}

private const val REPO_URL = "https://github.com/viceren/SubPlayer"
private const val MPV_URL = "https://github.com/mpv-player/mpv"
private const val FFMPEG_URL = "https://github.com/FFmpeg/FFmpeg"
private const val LIBMPV_ANDROID_URL = "https://github.com/jarnedemeulemeester/libmpv-android"
