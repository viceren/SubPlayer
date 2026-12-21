package com.replica.app.ui.privacyfolder

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.replica.app.settings.AppPrefs
import com.replica.app.ui.LocalFilesViewModel
import com.replica.app.ui.components.NeoDimens
import com.replica.app.ui.components.NeoIconButton
import com.replica.app.ui.theme.neoColors
import org.koin.androidx.compose.koinViewModel

/**
 * 隐私文件夹（轻量版，不涉及加密/生物识别）：勾选要隐藏的本地文件夹，
 * 隐藏后本地文件列表不再显示；设置只存本机 SharedPreferences。
 */
@Composable
fun PrivacyFolderScreen(
    onBack: () -> Unit,
    vm: LocalFilesViewModel = koinViewModel(),
) {
    val palette = neoColors()
    val context = LocalContext.current
    var hidden by remember { mutableStateOf(AppPrefs.hiddenFolders(context)) }
    var allFolders by remember { mutableStateOf(emptyList<com.replica.app.ui.UiFolder>()) }

    LaunchedEffect(Unit) {
        vm.refresh()
        vm.folders.collect { allFolders = it }
    }

    fun toggle(path: String, checked: Boolean) {
        val next = if (checked) hidden + path else hidden - path
        AppPrefs.setHiddenFolders(context, next)
        hidden = next
    }

    Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NeoIconButton(icon = Icons.Rounded.ArrowBack, description = "返回", onClick = onBack, tint = palette.title)
            Text("隐私文件夹", color = palette.title, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp))
        }

        Column(modifier = Modifier.fillMaxSize().padding(horizontal = NeoDimens.screenPadding).padding(top = 12.dp)) {
            Text(
                "勾选要隐藏的文件夹，隐藏后本地文件列表不再显示；仅本机生效，不加密文件。",
                color = palette.secondaryText, fontSize = 12.sp,
            )
            Spacer(Modifier.height(12.dp))
            if (allFolders.isEmpty()) {
                Text("没有可管理的本地文件夹", color = palette.secondaryText, fontSize = 13.sp)
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize().weight(1f)) {
                    items(allFolders) { folder ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                .background(Color.White).clickable { toggle(folder.path, folder.path !in hidden) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = folder.path in hidden, onCheckedChange = { toggle(folder.path, it) })
                            Column(modifier = Modifier.weight(1f).padding(start = 6.dp)) {
                                Text(folder.name, color = palette.title, fontSize = 14.sp)
                                Text(folder.path, color = palette.secondaryText, fontSize = 11.sp)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
        }
    }
}
