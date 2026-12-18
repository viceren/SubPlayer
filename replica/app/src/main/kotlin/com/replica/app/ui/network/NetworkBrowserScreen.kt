package com.replica.app.ui.network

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.replica.app.ui.components.NeoDimens
import com.replica.app.ui.components.NeoIconButton
import com.replica.app.ui.theme.neoColors
import com.replica.core.network.model.RemoteFile

/**
 * 网络目录浏览。顶部面包屑可点（允许跳级，不必一路返回），
 * 行按目录优先 + 名称排序（[sortRemoteFiles]）。
 */
@Composable
fun NetworkBrowserScreen(
    state: NetworkViewModel.BrowserState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onEnterDirectory: (String) -> Unit,
    onPlayFile: (RemoteFile) -> Unit,
) {
    val palette = neoColors()
    Box(modifier = Modifier.fillMaxSize().background(palette.background)) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NeoIconButton(
                    icon = Icons.Rounded.ArrowBack,
                    description = "返回",
                    onClick = onBack,
                    tint = palette.title,
                )
                Text(
                    text = state.connectionName,
                    color = palette.title,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 4.dp),
                )
                NeoIconButton(icon = Icons.Rounded.Refresh, description = "刷新", onClick = onRefresh)
            }

            // 面包屑
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = NeoDimens.screenPadding, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                state.crumbs.forEachIndexed { index, (path, label) ->
                    val isLast = index == state.crumbs.lastIndex
                    Text(
                        text = label,
                        color = if (isLast) palette.title else MaterialTheme.colorScheme.primary,
                        fontSize = 13.sp,
                        fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(enabled = !isLast) { onEnterDirectory(path) }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                    if (!isLast) {
                        Text("/", color = palette.secondaryText, fontSize = 12.sp)
                    }
                }
            }

            when {
                state.loading -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }

                state.error != null -> NetworkNotice(
                    title = "读取失败",
                    subtitle = state.error!!,
                    actionLabel = "重试",
                    onAction = onRefresh,
                )

                state.isEmpty -> NetworkNotice(
                    title = "空目录",
                    subtitle = state.path,
                )

                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = NeoDimens.screenPadding,
                        end = NeoDimens.screenPadding,
                        bottom = 48.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(state.files, key = { it.path }) { file ->
                        RemoteFileRow(
                            file = file,
                            onClick = {
                                if (file.isDirectory) onEnterDirectory(file.path) else onPlayFile(file)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RemoteFileRow(file: RemoteFile, onClick: () -> Unit) {
    val palette = neoColors()
    val icon: ImageVector = if (file.isDirectory) Icons.Rounded.Folder else Icons.Rounded.VideoFile
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .padding(horizontal = 6.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (file.isDirectory) palette.folderIcon else palette.iconTint),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (file.isDirectory) palette.folderGlyph else Color.White,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = file.name,
                color = palette.title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (file.isDirectory) "文件夹" else com.replica.app.ui.formatBytes(file.size),
                color = palette.secondaryText,
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun NetworkNotice(
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
) {
    val palette = neoColors()
    Box(
        modifier = Modifier.fillMaxSize().padding(NeoDimens.screenPadding),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, color = palette.title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text(subtitle, color = palette.secondaryText, fontSize = 13.sp)
            if (actionLabel != null) {
                Spacer(Modifier.height(18.dp))
                Text(
                    text = actionLabel,
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 14.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable { onAction() }
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                )
            }
        }
    }
}
