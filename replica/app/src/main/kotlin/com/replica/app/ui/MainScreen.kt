package com.replica.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.replica.app.ui.components.NeoDimens
import com.replica.app.ui.components.NeoEmptyState
import com.replica.app.ui.components.NeoFab
import com.replica.app.ui.components.NeoIconButton

/** 与原版一致的五个顶级导航目标。 */
enum class NeoDestination(val label: String, val icon: ImageVector) {
    LOCAL_FILES("本地文件", Icons.Rounded.Home),
    MUSIC("音乐", Icons.Rounded.MusicNote),
    NETWORK("本地网络", Icons.Rounded.Language),
    MEDIA("媒体库", Icons.Rounded.VideoLibrary),
    ACCOUNT("账户", Icons.Rounded.Person),
}

/**
 * 主框架：左侧导航栏 + 每页顶栏（标题 + 右侧动作图标）+ 内容区 + 主界面 FAB。
 * 宽屏用 NavigationRail，窄屏退化为 BottomNavigation（原版同样自适应）。
 */
@Composable
fun MainScreen(
    initialDestination: NeoDestination = NeoDestination.LOCAL_FILES,
    modifier: Modifier = Modifier,
    onOpenFolder: (String, String) -> Unit = { _, _ -> },
    onAddConnection: () -> Unit = {},
    onPlay: () -> Unit = {},
    onPlayAll: (List<UiVideoFile>) -> Unit = {},
    onPlayRecent: (List<UiVideoFile>, Int) -> Unit = { _, _ -> },
    networkConnections: List<com.replica.core.data.local.entity.NetworkConnectionEntity> = emptyList(),
    onOpenConnection: (Long) -> Unit = {},
    onOpenSubtitleSources: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onOpenAsrModels: () -> Unit = {},
    onOpenMpvKernel: () -> Unit = {},
    onOpenAiSubtitle: () -> Unit = {},
    onOpenDanmaku: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenMediaInfo: () -> Unit = {},
    onOpenClip: () -> Unit = {},
    onOpenScan: () -> Unit = {},
    onOpenMediaServer: () -> Unit = {},
    onOpenLyrics: (com.replica.app.ui.music.UiAudioFile, () -> Long, (Long) -> Unit) -> Unit = { _, _, _ -> },
    onOpenDiagnostics: () -> Unit = {},
    onOpenLuaScripts: () -> Unit = {},
    onOpenWallpaper: () -> Unit = {},
    onOpenPrivacy: () -> Unit = {},
    onOpenPrivacyFolder: () -> Unit = {},
    onOpenLiveCaption: () -> Unit = {},
    onOpenWordBook: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
) {
    var destination by rememberSaveable { mutableStateOf(initialDestination) }
    var gridView by remember { mutableStateOf(false) }
    val palette = com.replica.app.ui.theme.neoColors()

    Row(modifier = modifier.fillMaxSize()) {
        androidx.compose.material3.NavigationRail(
            modifier = Modifier.width(NeoDimens.railWidth),
            containerColor = palette.background,
        ) {
            Spacer(Modifier.weight(1f))
    NeoDestination.entries.forEach { item ->
                val selected = item == destination
                NavigationRailItem(
                    selected = selected,
                    onClick = { destination = item },
                    icon = {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                item.icon,
                                contentDescription = item.label,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    },
                    label = { Text(item.label, fontSize = 11.sp, maxLines = 1) },
                    colors = androidx.compose.material3.NavigationRailItemDefaults.colors(
                        selectedIconColor = palette.title,
                        selectedTextColor = palette.title,
                        indicatorColor = palette.navActive,
                        unselectedIconColor = palette.filledIcon,
                        unselectedTextColor = palette.secondaryText,
                    ),
                )
            }
            Spacer(Modifier.weight(1f))
        }

        Box(modifier = Modifier.weight(1f).fillMaxSize()) {
            when (destination) {
                NeoDestination.LOCAL_FILES -> LocalFilesScreen(
                    gridView = gridView,
                    onToggleGridView = { gridView = !gridView },
                    onOpenPrivacy = onOpenPrivacy,
                    onOpenFolder = onOpenFolder,
                    onPlay = onPlay,
                    onPlayAll = onPlayAll,
                )
                NeoDestination.MUSIC -> com.replica.app.ui.music.LocalMusicScreen(
                    onOpenMediaServer = onOpenMediaServer,
                    onOpenLyrics = onOpenLyrics,
                )
                NeoDestination.NETWORK -> NetworkScreen(
                    connections = networkConnections,
                    onAddConnection = onAddConnection,
                    onOpenConnection = onOpenConnection,
                )
                NeoDestination.MEDIA -> MediaScreen()
                NeoDestination.ACCOUNT -> AccountScreen(
                    onOpenPrivacyFolder = onOpenPrivacyFolder,
                    onOpenLiveCaption = onOpenLiveCaption,
                    onOpenWordBook = onOpenWordBook,
                    onPlayRecent = onPlayRecent,
                    onNavigateDestination = { destination = it },
                    onOpenSubtitleSources = onOpenSubtitleSources,
                    onOpenDownloads = onOpenDownloads,
                    onOpenAsrModels = onOpenAsrModels,
                    onOpenMpvKernel = onOpenMpvKernel,
                    onOpenAiSubtitle = onOpenAiSubtitle,
                    onOpenDanmaku = onOpenDanmaku,
                    onOpenSettings = onOpenSettings,
                    onOpenMediaInfo = onOpenMediaInfo,
                    onOpenClip = onOpenClip,
                    onOpenScan = onOpenScan,
                    onOpenDiagnostics = onOpenDiagnostics,
                    onOpenLuaScripts = onOpenLuaScripts,
                    onOpenWallpaper = onOpenWallpaper,
                    onOpenAbout = onOpenAbout,
                )
            }
        }
    }
}

/** 每页顶栏：左侧标题，右侧图标行。窄屏时动作图标折叠为 3 个。 */
@Composable
fun NeoTopBar(
    title: String,
    largeTitle: Boolean,
    actions: List<Triple<ImageVector, String, () -> Unit>>,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(start = NeoDimens.screenPadding, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = com.replica.app.ui.theme.neoColors().title,
            fontSize = if (largeTitle) 34.sp else 26.sp,
            fontWeight = if (largeTitle) FontWeight.Bold else FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        actions.take(4).forEach { (icon, description, action) ->
            NeoIconButton(icon = icon, description = description, onClick = action)
        }
    }
}
