package com.replica.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.replica.app.ui.components.NeoChip
import com.replica.app.ui.components.NeoDimens
import com.replica.app.ui.components.NeoFab
import com.replica.app.ui.components.NeoIconButton
import com.replica.app.ui.theme.neoColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 目录内容页。布局对齐原版真机截屏 e002：
 * 左上返回箭头 + 粗体目录名，右上盾牌/网格/设置，列表行为
 * 「16:9 缩略图（右下角时长徽标）+ 文件名 + 体积 chip」。
 */
@Composable
fun FolderContentsScreen(
    state: FolderContentsViewModel.State,
    onBack: () -> Unit,
    onPlay: (UiVideoFile) -> Unit,
    onOpenPrivacy: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val palette = neoColors()
    var gridView by androidx.compose.runtime.remember { mutableStateOf(false) }
    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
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
                    text = state.folderName,
                    color = palette.title,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 4.dp),
                )
            NeoIconButton(icon = Icons.Rounded.Security, description = "PRO 与安全", onClick = onOpenPrivacy)
                NeoIconButton(
                    icon = Icons.Rounded.GridView,
                    description = if (gridView) "切换为列表" else "切换为网格",
                    onClick = { gridView = !gridView },
                )
            NeoIconButton(icon = Icons.Rounded.Settings, description = "设置", onClick = onOpenSettings)
            }

            when {
                state.loading -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }

                state.files.isEmpty() -> com.replica.app.ui.components.NeoEmptyState(
                    icon = Icons.Rounded.VideoFile,
                    iconTint = palette.iconTint,
                    title = "没有视频",
                    subtitle = state.bucketKey,
                )

                gridView -> LazyVerticalGrid(
                    columns = androidx.compose.foundation.lazy.grid.GridCells.Adaptive(minSize = 180.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = NeoDimens.screenPadding,
                        end = NeoDimens.screenPadding,
                        bottom = 140.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    gridItems(state.files, key = { it.path }) { file ->
                        VideoRow(
                            file = file,
                            chipContainer = palette.chip,
                            chipText = palette.chipText,
                            onClick = { onPlay(file) },
                        )
                    }
                }

                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = NeoDimens.screenPadding,
                        end = NeoDimens.screenPadding,
                        bottom = 140.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(state.files, key = { it.path }) { file ->
                        VideoRow(
                            file = file,
                            chipContainer = palette.chip,
                            chipText = palette.chipText,
                            onClick = { onPlay(file) },
                        )
                    }
                }
            }
        }

        NeoFab(
            onClick = { state.files.firstOrNull()?.let(onPlay) },
            modifier = Modifier.align(Alignment.BottomEnd).padding(28.dp),
        )
    }
}

/** 单个视频行：缩略图 + 右下时长徽标 + 文件名 + 体积。 */
@Composable
fun VideoRow(
    file: UiVideoFile,
    chipContainer: Color,
    chipText: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    androidx.compose.material3.Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = Color.Transparent),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VideoThumbnail(file = file, modifier = Modifier.width(152.dp))
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.displayName,
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                NeoChip(text = formatBytes(file.sizeBytes), container = chipContainer, textColor = chipText)
            }
        }
    }
}

/** 缩略图：优先 MediaStore 帧，失败时退回纯色占位（不卡列表）。 */
@Composable
fun VideoThumbnail(file: UiVideoFile, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val bitmap = remember(file.path) { mutableStateMapOf<String, Bitmap?>() }
    LaunchedEffect(file.path) {
        if (!bitmap.containsKey(file.path)) {
            bitmap[file.path] = null
            val loaded = withContext(Dispatchers.IO) { runCatching { loadThumbnail(context, file) }.getOrNull() }
            bitmap[file.path] = loaded
        }
    }
    Box(
        modifier = modifier
            .aspectRatio(16f / 10f)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        val image = bitmap[file.path]
        if (image != null) {
            Image(
                bitmap = image.asImageBitmap(),
                contentDescription = file.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        // 右下角时长徽标，原版同位置
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(6.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0x99000000))
                .padding(horizontal = 5.dp, vertical = 2.dp),
        ) {
            Text(
                text = formatDuration(file.durationMs),
                color = Color.White,
                fontSize = 11.sp,
                maxLines = 1,
            )
        }
    }
}

private fun loadThumbnail(context: Context, file: UiVideoFile): Bitmap? {
    val uri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI.buildUpon().appendPath(file.id.toString()).build()
    return try {
        context.contentResolver.loadThumbnail(uri, Size(304, 190), null)
    } catch (e: Exception) {
        // 老设备 / 未生成缩略图时退回 null，由占位底色接手
        null
    }
}

/** 供外部复用：从 MediaStore id 构造 content uri。 */
internal fun videoUriOf(id: Long): Uri =
    MediaStore.Video.Media.EXTERNAL_CONTENT_URI.buildUpon().appendPath(id.toString()).build()
