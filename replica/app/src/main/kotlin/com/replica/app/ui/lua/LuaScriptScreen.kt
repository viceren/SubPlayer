package com.replica.app.ui.lua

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.replica.app.ui.components.NeoDimens
import com.replica.app.ui.components.NeoIconButton
import com.replica.app.ui.theme.neoColors
import com.replica.core.mpv.LuaScriptStore
import java.util.Locale

/**
 * Lua 脚本管理（SPEC 屏幕清单）：用户自选脚本进 mpv 执行。
 * 明确风险提示；仅加载用户启用的脚本；mpv 内核启动时生效。
 */
@Composable
fun LuaScriptScreen(onBack: () -> Unit) {
    val palette = neoColors()
    val context = LocalContext.current
    val store = remember { LuaScriptStore(context) }
    var scripts by remember { mutableStateOf(store.list()) }
    var showEditor by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var newContent by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }

    fun refresh() { scripts = store.list() }

    Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NeoIconButton(icon = Icons.Rounded.ArrowBack, description = "返回", onClick = onBack, tint = palette.title)
            Text("Lua 脚本", color = palette.title, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp))
        }

        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = NeoDimens.screenPadding).padding(bottom = 40.dp),
        ) {
            // 风险提示
            Column(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFFFFF4E5)).padding(12.dp),
            ) {
                Text("⚠ 风险提示", color = Color(0xFFB45309), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Lua 脚本在 mpv 内核进程内执行，可读取本地文件并发起网络请求。请只运行你信任的脚本。" +
                        "脚本仅在 mpv 内核下生效（ExoPlayer 不执行），启用后下次播放生效。",
                    color = Color(0xFF8A5A14), fontSize = 12.sp,
                )
            }

            Spacer(Modifier.height(14.dp))
            Box(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF2B5ACF))
                    .clickable { showEditor = !showEditor }.padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(if (showEditor) "收起编辑器" else "＋ 新建脚本", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }

            if (showEditor) {
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = newName, onValueChange = { newName = it },
                    label = { Text("脚本名（自动补 .lua）") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = newContent, onValueChange = { newContent = it },
                    label = { Text("脚本内容（Lua）") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 6,
                    textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                )
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF2B5ACF))
                        .clickable(enabled = newName.isNotBlank() && newContent.isNotBlank()) {
                            val result = store.save(newName, newContent)
                            result.onSuccess {
                                newName = ""; newContent = ""; showEditor = false
                                message = "已保存：${it.name}"
                                refresh()
                            }.onFailure { message = "保存失败：${it.message}" }
                        }.padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("保存脚本", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            message?.let {
                Spacer(Modifier.height(10.dp))
                Text(it, color = if (it.startsWith("已保存") || it.startsWith("已删除")) Color(0xFF2E7D32) else Color(0xFFC0392B), fontSize = 13.sp)
            }

            Spacer(Modifier.height(18.dp))
            Text("已保存脚本（${scripts.size}）", color = palette.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            if (scripts.isEmpty()) {
                Text("暂无脚本。点击「新建脚本」粘贴你信任的 Lua 脚本。", color = palette.secondaryText, fontSize = 13.sp)
            } else {
                scripts.forEach { script ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                            .background(Color.White).padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(script.name, color = palette.title, fontSize = 14.sp)
                            Text(formatLuaSize(script.sizeBytes), color = palette.secondaryText, fontSize = 11.sp)
                        }
                        Text(
                            "删除",
                            color = Color(0xFFC0392B),
                            fontSize = 12.sp,
                            modifier = Modifier.clickable {
                                if (store.delete(script.name)) {
                                    message = "已删除：${script.name}"
                                    refresh()
                                }
                            }.padding(horizontal = 8.dp, vertical = 6.dp),
                        )
                        Switch(
                            checked = script.enabled,
                            onCheckedChange = { enabled ->
                                store.setEnabled(script.name, enabled)
                                refresh()
                            },
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

private fun formatLuaSize(bytes: Long): String = when {
    bytes <= 0 -> "0 B"
    bytes < 1024 -> "$bytes B"
    else -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
}
