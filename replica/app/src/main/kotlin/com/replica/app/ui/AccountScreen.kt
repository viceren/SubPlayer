package com.replica.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForwardIos
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.replica.app.ui.components.NeoDimens
import com.replica.app.ui.components.NeoIconButton
import com.replica.app.ui.theme.neoColors
import org.koin.androidx.compose.koinViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 账户页。布局对齐原版真机截屏 e007：
 *   头像/用户/“N 最近播放 · 0 播放列表”
 *   → 下载 / 网络串流 / 隐私文件夹 三个快捷入口
 *   → 最近播放 横向缩略图条（时长徽标）
 *   → 播放列表
 *   → 壁纸主题 / 设置 / 关于
 *
 * “最近播放”读 Room 的 recently_played（真实数据，不再写死空态）。
 */
@Composable
fun AccountScreen(
    onPlayRecent: (List<UiVideoFile>, Int) -> Unit = { _, _ -> },
    onNavigateDestination: (NeoDestination) -> Unit = {},
    onOpenSubtitleSources: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onOpenPrivacyFolder: () -> Unit = {},
    onOpenLiveCaption: () -> Unit = {},
    onOpenWordBook: () -> Unit = {},
    onOpenAsrModels: () -> Unit = {},
    onOpenMpvKernel: () -> Unit = {},
    onOpenAiSubtitle: () -> Unit = {},
    onOpenDanmaku: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenMediaInfo: () -> Unit = {},
    onOpenClip: () -> Unit = {},
    onOpenScan: () -> Unit = {},
    onOpenDiagnostics: () -> Unit = {},
    onOpenLuaScripts: () -> Unit = {},
    onOpenWallpaper: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
    viewModel: com.replica.app.ui.RecentPlayViewModel = koinViewModel(),
) {
    val palette = neoColors()
    val recent by viewModel.items.collectAsState()

    Column(modifier = Modifier.fillMaxSize()) {
        NeoTopBar(
            title = "我的",
            largeTitle = true,
            actions = listOf(Triple(Icons.Rounded.Settings, "设置", {})),
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = NeoDimens.screenPadding, end = NeoDimens.screenPadding, bottom = 120.dp),
        ) {
            item { ProfileHeader(recentCount = recent.size) }
            item { QuickActions(onNavigateDestination, onOpenDownloads, onOpenPrivacyFolder) }
            item {
                SectionTitle(
                    title = "最近播放",
                    count = recent.size,
                    trailing = "全部",
                    onTrailingClick = {},
                )
            }
            item {
                if (recent.isEmpty()) {
                    EmptyRecentHint()
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(recent, key = { it.sourceUri }) { item ->
                            RecentCard(item = item, onClick = {
                                val playable = recent.mapNotNull { it.file }
                                val index = playable.indexOfFirst { it.path == item.sourceUri }
                                if (playable.isNotEmpty() && index >= 0) onPlayRecent(playable, index)
                            })
                        }
                    }
                }
            }
            item {
                SectionTitle(title = "播放列表", count = null, trailing = "全部", onTrailingClick = {})
            }
            item { PlaylistEmptyCard() }
            item { DividerLine() }
            item { SettingRow(Icons.Rounded.Wallpaper, "壁纸主题", onClick = onOpenWallpaper) }
            item { SettingRow(Icons.Rounded.Language, "字幕源密钥", onClick = onOpenSubtitleSources) }
            item {
                SettingRow(
                    Icons.Rounded.Language,
                    "端侧字幕模型",
                    onClick = onOpenAsrModels,
                )
            }
            item { SettingRow(Icons.Rounded.Language, "实时字幕", onClick = onOpenLiveCaption) }
            item { SettingRow(Icons.Rounded.Language, "单词本", onClick = onOpenWordBook) }
            item {
                SettingRow(
                    Icons.Rounded.Movie,
                    "播放内核（mpv）",
                    onClick = onOpenMpvKernel,
                )
            }
            item {
                SettingRow(
                    Icons.Rounded.Edit,
                    "AI 字幕生成",
                    onClick = onOpenAiSubtitle,
                )
            }
            item {
                SettingRow(
                    Icons.Rounded.PlayArrow,
                    "弹幕搜索",
                    onClick = onOpenDanmaku,
                )
            }
            item { SettingRow(Icons.Rounded.Settings, "设置", onClick = onOpenSettings) }
            item { SettingRow(Icons.Rounded.Info, "关于", onClick = onOpenAbout) }
            item { SettingRow(Icons.Rounded.Info, "媒体信息", onClick = onOpenMediaInfo) }
            item { SettingRow(Icons.Rounded.Edit, "剪辑导出", onClick = onOpenClip) }
            item { SettingRow(Icons.Rounded.Settings, "扫码添加", onClick = onOpenScan) }
            item { SettingRow(Icons.Rounded.BugReport, "诊断报告", onClick = onOpenDiagnostics) }
            item { SettingRow(Icons.Rounded.Code, "Lua 脚本", onClick = onOpenLuaScripts) }
        }
    }
}

@Composable
private fun ProfileHeader(recentCount: Int) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(88.dp)
                .clip(CircleShape)
                .background(Color.White),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Person, "用户头像", tint = Color(0xFF6B7789), modifier = Modifier.size(40.dp))
        }
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "用户",
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "$recentCount 最近播放 · 0 播放列表",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp,
            )
        }
        Icon(Icons.Rounded.Edit, "编辑", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun QuickActions(onNavigate: (NeoDestination) -> Unit, onOpenDownloads: () -> Unit = {}, onOpenPrivacyFolder: () -> Unit = {}) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        QuickAction(Icons.Rounded.Download, "下载", onOpenDownloads)
        QuickAction(Icons.Rounded.Language, "网络串流") { onNavigate(NeoDestination.NETWORK) }
        QuickAction(Icons.Rounded.Lock, "隐私文件夹", onOpenPrivacyFolder)
    }
}

@Composable
private fun QuickAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier.clickable { onClick() }.padding(vertical = 8.dp, horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, label, tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(6.dp))
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
    }
}

@Composable
private fun SectionTitle(title: String, count: Int?, trailing: String, onTrailingClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = if (count != null && count > 0) "$title  $count" else title,
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        Icon(Icons.Rounded.Visibility, "全部", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Icon(Icons.Rounded.ArrowForwardIos, trailing, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
    }
}

@Composable
private fun RecentCard(item: RecentFileLink, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(152.dp)
            .clickable(enabled = item.available) { onClick() },
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(88.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            val file = item.file
            if (file != null) {
                ThumbImage(file, item.title)
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(5.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0x99000000))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                ) {
                    Text(formatDuration(file.durationMs), color = Color.White, fontSize = 10.sp)
                }
            } else {
                Text(
                    "文件已不可用",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.sp,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = item.title,
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ThumbImage(file: UiVideoFile, description: String) {
    // 复用目录页同一个加载器（MediaStore 缩略图）
    VideoThumbnail(file = file, modifier = Modifier.fillMaxSize())
}

@Composable
private fun EmptyRecentHint() {
    Column(
        modifier = Modifier.fillMaxWidth().height(110.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(38.dp))
        Text(
            "还没有播放记录",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.sp,
        )
    }
}

@Composable
private fun PlaylistEmptyCard() {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, "播放列表", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text("还没有播放列表", color = MaterialTheme.colorScheme.onBackground, fontSize = 14.sp)
            Text("创建的播放列表会显示在这里", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        }
    }
}

@Composable
private fun DividerLine() {
    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).height(1.dp).background(Color(0x14000000)))
}

@Composable
private fun SettingRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable { onClick() }.padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, label, tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Text(label, color = MaterialTheme.colorScheme.onBackground, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Icon(Icons.Rounded.ArrowForwardIos, "进入", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(12.dp))
    }
}
