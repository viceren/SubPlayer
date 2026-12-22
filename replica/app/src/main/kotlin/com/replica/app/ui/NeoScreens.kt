package com.replica.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import android.Manifest
import android.content.pm.PackageManager
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import com.replica.app.ui.components.FolderRow
import com.replica.app.ui.components.NeoDimens
import com.replica.app.ui.components.NeoEmptyState
import com.replica.app.ui.components.NeoFab
import com.replica.app.ui.theme.neoColors
import org.koin.androidx.compose.koinViewModel

data class UiFolder(val name: String, val path: String, val chips: List<String>)

/** 本地文件：顶栏（盾牌/搜索/视图切换/设置）+ 目录列表 + FAB。 */
@Composable
fun LocalFilesScreen(
    gridView: Boolean = false,
    viewModel: LocalFilesViewModel = koinViewModel(),
    onOpenFolder: (String, String) -> Unit = { _, _ -> },
    onPlay: () -> Unit = {},
    onPlayAll: (List<UiVideoFile>) -> Unit = {},
    onToggleGridView: () -> Unit = {},
    onOpenPrivacy: () -> Unit = {},
) {
    val folders by viewModel.folders.collectAsState()
    val loading by viewModel.loading.collectAsState()

    // READ_MEDIA_VIDEO 是运行时权限：未授予时先申请，授予/拒绝后都会触发刷新
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var denied by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var localTab by remember { mutableStateOf("albums") } // albums=相册, videos=视频
    var allVideos by remember { mutableStateOf(emptyList<UiVideoFile>()) }
    val scanner = remember { org.koin.core.context.GlobalContext.get().get<LocalMediaScanner>() }
    LaunchedEffect(granted, localTab) {
        if (granted && localTab == "videos") allVideos = scanner.scanAllVideos()
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { result ->
        granted = result
        denied = !result
        viewModel.refresh()
    }
    LaunchedEffect(Unit) {
        if (granted) {
            viewModel.refresh()
        } else {
            permissionLauncher.launch(Manifest.permission.READ_MEDIA_VIDEO)
        }
    }
    // 从系统设置页回来时重新检查权限，授予了就刷新列表
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val now = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.READ_MEDIA_VIDEO,
                ) == PackageManager.PERMISSION_GRANTED
                if (now != granted) {
                    granted = now
                    if (now) viewModel.refresh()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val palette = neoColors()
    val hiddenPaths = com.replica.app.settings.AppPrefs.hiddenFolders(context)
    val visibleFolders = com.replica.app.settings.AppPrefs.filterHiddenFolders(folders, hiddenPaths).let { filterFolders(it, query) }
    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            NeoTopBar(
                title = "NeoPlayer",
                largeTitle = true,
                actions = listOf(
                    Triple(Icons.Rounded.Security, "PRO 与安全", onOpenPrivacy),
                    Triple(Icons.Rounded.Search, "搜索", { searchOpen = !searchOpen }),
                    Triple(Icons.Rounded.GridView, if (gridView) "切换为列表" else "切换为网格", onToggleGridView),
                    Triple(Icons.Rounded.Settings, "设置", {}),
                ),
            )
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = NeoDimens.screenPadding)) {
                listOf("albums" to "相册", "videos" to "视频").forEach { (code, label) ->
                    Text(
                        label,
                        color = if (localTab == code) MaterialTheme.colorScheme.primary else palette.secondaryText,
                        fontSize = 15.sp,
                        fontWeight = if (localTab == code) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.clickable { localTab = code }.padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }
            }
            if (searchOpen) {
                androidx.compose.material3.OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("搜索目录名或路径") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = NeoDimens.screenPadding),
                )
                Spacer(Modifier.height(8.dp))
            }
            when {
                localTab == "videos" && allVideos.isEmpty() -> com.replica.app.ui.components.NeoEmptyState(
                    icon = Icons.Rounded.VideoFile,
                    iconTint = palette.iconTint,
                    title = "没有视频",
                    subtitle = "未找到本地视频文件",
                )
                localTab == "videos" -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = NeoDimens.screenPadding,
                        end = NeoDimens.screenPadding,
                        bottom = 120.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(allVideos, key = { it.path }) { video ->
                        FolderRow(
                            title = video.displayName,
                            subtitle = video.path,
                            icon = Icons.Rounded.VideoFile,
                            iconTint = palette.iconTint,
                            iconContainer = palette.folderIcon,
                            chips = emptyList(),
                            chipContainer = palette.chip,
                            chipText = palette.chipText,
                            onClick = { onPlayAll(listOf(video)) },
                        )
                    }
                }
                loading && folders.isEmpty() -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }

                !granted -> NeoEmptyState(
                    icon = Icons.Rounded.Folder,
                    iconTint = palette.iconTint,
                    title = "需要媒体访问权限",
                    subtitle = "授予“照片和视频”权限后才能读取本地视频",
                    actionLabel = if (denied) "去设置" else "授予权限",
                    onAction = {
                        if (denied) {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:${context.packageName}"),
                                ),
                            )
                        } else {
                            permissionLauncher.launch(Manifest.permission.READ_MEDIA_VIDEO)
                        }
                    },
                )

                visibleFolders.isEmpty() -> NeoEmptyState(
                    icon = Icons.Rounded.Folder,
                    iconTint = palette.iconTint,
                    title = "没有找到视频",
                    subtitle = "在设置里添加媒体目录，或在网络页添加 SMB / FTP / WebDAV 连接",
                )

                gridView -> LazyVerticalGrid(
                    columns = androidx.compose.foundation.lazy.grid.GridCells.Adaptive(minSize = 160.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = NeoDimens.screenPadding,
                        end = NeoDimens.screenPadding,
                        bottom = 120.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    gridItems(visibleFolders, key = { it.path }) { folder ->
                        FolderRow(
                            title = folder.name,
                            subtitle = folder.path,
                            icon = Icons.Rounded.Folder,
                            iconTint = palette.folderGlyph,
                            iconContainer = palette.folderIcon,
                            chips = folder.chips,
                            chipContainer = palette.chip,
                            chipText = palette.chipText,
                            onClick = { onOpenFolder(folder.path, folder.name) },
                        )
                    }
                }

                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = NeoDimens.screenPadding,
                        end = NeoDimens.screenPadding,
                        bottom = 120.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(visibleFolders, key = { it.path }) { folder ->
                        FolderRow(
                            title = folder.name,
                            subtitle = folder.path,
                            icon = Icons.Rounded.Folder,
                            iconTint = palette.folderGlyph,
                            iconContainer = palette.folderIcon,
                            chips = folder.chips,
                            chipContainer = palette.chip,
                            chipText = palette.chipText,
                            onClick = { onOpenFolder(folder.path, folder.name) },
                        )
                    }
                }
            }
        }

        NeoFab(
            onClick = { viewModel.playAll(onPlayAll) },
            modifier = Modifier.align(Alignment.BottomEnd).padding(28.dp),
        )
    }
}

/**
 * 本地网络页：已保存连接列表，与向导/目录浏览共用原版的浅色设计。
 * 没有连接时保持原版同构空态（图标 + 标题 + 说明 + “＋ 添加”）。
 */
@Composable
fun NetworkScreen(
    connections: List<com.replica.core.data.local.entity.NetworkConnectionEntity> = emptyList(),
    onAddConnection: () -> Unit = {},
    onOpenConnection: (Long) -> Unit = {},
) {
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
        if (connections.isEmpty()) {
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
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = NeoDimens.screenPadding,
                    end = NeoDimens.screenPadding,
                    bottom = 120.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(connections, key = { it.id }) { connection ->
                    val label = protocolLabel(connection.protocol)
                    FolderRow(
                        title = connection.displayName,
                        subtitle = "${connection.username} @${connection.host}:${connection.port}",
                        icon = Icons.Rounded.Storage,
                        iconTint = palette.folderGlyph,
                        iconContainer = palette.serverIcon,
                        chips = listOf(label),
                        chipContainer = palette.chip,
                        chipText = palette.chipText,
                        onClick = { onOpenConnection(connection.id) },
                    )
                }
            }
        }

        NeoFab(
            onClick = onAddConnection,
            modifier = Modifier.align(Alignment.End).padding(28.dp),
        )
    }
}

/** 协议 chip 文案；字符串常量映射成给人看的短名。 */
internal fun protocolLabel(protocol: String): String = when (protocol) {
    com.replica.core.data.local.entity.NetworkProtocols.WEBDAV -> "WebDAV"
    com.replica.core.data.local.entity.NetworkProtocols.SMB -> "SMB"
    com.replica.core.data.local.entity.NetworkProtocols.FTP -> "FTP"
    com.replica.core.data.local.entity.NetworkProtocols.SFTP -> "SFTP"
    com.replica.core.data.local.entity.NetworkProtocols.OPENLIST -> "OpenList"
    else -> protocol
}

/** 媒体库 */
@Composable
fun MediaScreen() {
    val palette = neoColors()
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
                iconTint = palette.iconTint,
                title = "媒体库为空",
                subtitle = "播放记录与媒体信息会显示在这里",
            )
        }
    }
}
