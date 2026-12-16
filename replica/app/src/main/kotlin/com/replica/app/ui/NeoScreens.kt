package com.replica.app.ui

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.replica.app.ui.components.FolderRow
import com.replica.app.ui.components.NeoDimens
import com.replica.app.ui.components.NeoEmptyState
import com.replica.app.ui.components.NeoFab
import com.replica.app.ui.theme.neoColors

/** 本地文件：与原版主界面同构——顶栏（盾牌/搜索/视图切换/设置）+ 文件夹列表 + FAB。 */
@Composable
fun LocalFilesScreen(
    gridView: Boolean = false,
    folders: List<UiFolder> = LocalSampleFolders,
    onOpenFolder: (String) -> Unit = {},
    onPlay: () -> Unit = {},
) {
    val palette = neoColors()
    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            NeoTopBar(
                title = "NeoPlayer",
                largeTitle = true,
                actions = listOf(
                    Triple(Icons.Rounded.Security, "PRO 与安全", {}),
                    Triple(Icons.Rounded.Search, "搜索", {}),
                    Triple(Icons.Rounded.GridView, if (gridView) "切换为列表" else "切换为网格", {}),
                    Triple(Icons.Rounded.Settings, "设置", {}),
                ),
            )
            Spacer(Modifier.height(8.dp))
            if (folders.isEmpty()) {
                NeoEmptyState(
                    icon = Icons.Rounded.Folder,
                    iconTint = palette.iconTint,
                    title = "没有找到视频",
                    subtitle = "在设置里添加媒体目录，或在网络页添加 SMB / FTP / WebDAV 连接",
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = NeoDimens.screenPadding,
                        end = NeoDimens.screenPadding,
                        bottom = 120.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(folders, key = { it.path }) { folder ->
                        FolderRow(
                            title = folder.name,
                            subtitle = folder.path,
                            icon = Icons.Rounded.Folder,
                            iconTint = palette.filledIcon,
                            iconContainer = palette.iconTint.copy(alpha = 0.35f),
                            chips = folder.chips,
                            chipContainer = palette.chip,
                            chipText = palette.chipText,
                            onClick = { onOpenFolder(folder.path) },
                        )
                    }
                }
            }
        }

        NeoFab(
            onClick = onPlay,
            modifier = Modifier.align(Alignment.BottomEnd).padding(28.dp),
        )
    }
}

data class UiFolder(val name: String, val path: String, val chips: List<String>)

/** 空数据时展示的示例结构（无真实扫描结果时）；真实扫描接上后会替换。 */
val LocalSampleFolders = listOf(
    UiFolder("Camera", "/storage/emulated/0/DCIM", listOf("15 Videos", "1.0 GB")),
    UiFolder("Download", "/storage/emulated/0/Download", listOf("1 Video", "1.1 MB")),
)

/** 本地网络：与原版同构的空态（图标 + 标题 + 说明 + “＋ 添加”）。 */
@Composable
fun NetworkScreen(onAddConnection: () -> Unit = {}) {
    val palette = neoColors()
    Column(modifier = Modifier.fillMaxSize()) {
        NeoTopBar(
            title = "本地网络",
            largeTitle = false,
            actions = listOf(
                Triple(Icons.Rounded.GridView, "视图切换", {}),
                Triple(Icons.Rounded.Cloud, "云盘", {}),
                Triple(Icons.Rounded.Settings, "设置", {}),
            ),
        )
        Box(
            modifier = Modifier.fillMaxSize().padding(horizontal = NeoDimens.screenPadding),
            contentAlignment = Alignment.Center,
        ) {
            NeoEmptyState(
                icon = Icons.Rounded.Storage,
                iconTint = palette.serverIcon,
                title = "未添加网络连接",
                subtitle = "添加 SMB、FTP 或 WebDAV 连接以浏览网络文件",
                actionLabel = "添加",
                onAction = onAddConnection,
            )
        }
    }
}

/** 音乐：结构对齐原版顶栏 + 内容区。 */
@Composable
fun MusicScreen() {
    val palette = neoColors()
    Column(modifier = Modifier.fillMaxSize()) {
        NeoTopBar(
            title = "音乐",
            largeTitle = false,
            actions = listOf(
                Triple(Icons.Rounded.Search, "搜索", {}),
                Triple(Icons.Rounded.Settings, "设置", {}),
            ),
        )
        Box(
            modifier = Modifier.fillMaxSize().padding(horizontal = NeoDimens.screenPadding),
            contentAlignment = Alignment.Center,
        ) {
            NeoEmptyState(
                icon = Icons.Rounded.MusicNote,
                iconTint = palette.iconTint,
                title = "暂无音乐",
                subtitle = "扫描本地音频或连接媒体库",
            )
        }
    }
}

/** 媒体库：原版该页为播放进度/媒体信息聚合，先保持同构外壳。 */
@Composable
fun MediaScreen() {
    Column(modifier = Modifier.fillMaxSize()) {
        NeoTopBar(
            title = "媒体库",
            largeTitle = false,
            actions = listOf(
                Triple(Icons.Rounded.Search, "搜索", {}),
                Triple(Icons.Rounded.Settings, "设置", {}),
            ),
        )
        Box(
            modifier = Modifier.fillMaxSize().padding(horizontal = NeoDimens.screenPadding),
            contentAlignment = Alignment.Center,
        ) {
            NeoEmptyState(
                icon = Icons.Rounded.VideoLibrary,
                iconTint = com.replica.app.ui.theme.neoColors().iconTint,
                title = "媒体库为空",
                subtitle = "播放记录与媒体信息会显示在这里",
            )
        }
    }
}

/** 账户：原版为 PRO/登录/关于聚合。 */
@Composable
fun AccountScreen() {
    val palette = neoColors()
    Column(modifier = Modifier.fillMaxSize()) {
        NeoTopBar(
            title = "账户",
            largeTitle = false,
            actions = listOf(Triple(Icons.Rounded.Settings, "设置", {})),
        )
        Box(
            modifier = Modifier.fillMaxSize().padding(horizontal = NeoDimens.screenPadding),
            contentAlignment = Alignment.Center,
        ) {
            NeoEmptyState(
                icon = Icons.Rounded.Person,
                iconTint = palette.iconTint,
                title = "未登录",
                subtitle = "登录后可同步播放记录与字幕偏好",
            )
        }
    }
}

/** 下载队列入口：从媒体库页进入，先给出同构列表外壳。 */
@Composable
fun DownloadsSection() {
    Column(modifier = Modifier.fillMaxWidth().padding(NeoDimens.screenPadding)) {
        Text(
            text = "下载队列",
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(8.dp)
        )
        Text(
            text = "暂无进行中的下载",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 14.sp,
        )
        Row(Modifier.padding(top = 12.dp)) {
            Text(
                text = "下载任务会在下载中心显示",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp,
            )
        }
    }
}
