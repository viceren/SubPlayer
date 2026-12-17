package com.replica.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.replica.app.player.PathsPayload
import com.replica.app.player.PlayerActivity
import com.replica.app.ui.FolderContentsScreen
import com.replica.app.ui.FolderContentsViewModel
import com.replica.app.ui.MainScreen
import com.replica.app.ui.UiVideoFile
import com.replica.app.ui.theme.SubPlayerTheme
import org.koin.androidx.compose.koinViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            SubPlayerTheme {
                AppRoot()
            }
        }
    }
}

/** 主界面 → 目录内容 → 播放器。目录与播放器之间的队列用 Intent 传。 */
@Composable
private fun AppRoot() {
    var folderKey by rememberSaveable { mutableStateOf<String?>(null) }
    var folderName by rememberSaveable { mutableStateOf<String?>(null) }
    val context = LocalContext.current

    val openPlayer: (List<UiVideoFile>, Int) -> Unit = { files, index ->
        if (files.isNotEmpty()) {
            context.startActivity(
                Intent(context, PlayerActivity::class.java)
                    .putExtra(PlayerActivity.EXTRA_PATHS, PathsPayload.encode(files))
                    .putExtra(PlayerActivity.EXTRA_INDEX, index.coerceIn(0, files.size - 1)),
            )
        }
    }

    val key = folderKey
    if (key != null) {
        BackHandler { folderKey = null }
        FolderRoute(
            bucketKey = key,
            folderName = folderName,
            onBack = { folderKey = null; folderName = null },
            onPlay = openPlayer,
        )
    } else {
        MainScreen(
            onOpenFolder = { path, name -> folderKey = path; folderName = name },
            onAddConnection = { /* 网络连接向导：下一里程碑 */ },
            onPlayAll = { files -> openPlayer(files, 0) },
            onPlayRecent = { files, index -> openPlayer(files, index) },
        )
    }
}

/** 目录内容页宿主：绑定 ViewModel 与 MediaStore 扫描。 */
@Composable
fun FolderRoute(
    bucketKey: String,
    folderName: String?,
    onBack: () -> Unit,
    onPlay: (List<UiVideoFile>, Int) -> Unit,
    viewModel: FolderContentsViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsState()
    LaunchedEffect(bucketKey) { viewModel.open(bucketKey, folderName) }
    FolderContentsScreen(
        state = state,
        onBack = onBack,
        onPlay = { file ->
            val index = state.files.indexOfFirst { it.path == file.path }.coerceAtLeast(0)
            onPlay(state.files, index)
        },
    )
}
