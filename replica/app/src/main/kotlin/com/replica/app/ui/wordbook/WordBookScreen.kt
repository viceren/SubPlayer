package com.replica.app.ui.wordbook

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.replica.app.ui.components.NeoDimens
import com.replica.app.ui.components.NeoIconButton
import com.replica.app.ui.theme.neoColors

/** 单词本（对齐原版设置页「单词本」）：保存/管理从字幕中摘录的单词。 */
@Composable
fun WordBookScreen(onBack: () -> Unit) {
    val palette = neoColors()
    val context = LocalContext.current
    val store = remember { WordBookStore(context) }
    var words by remember { mutableStateOf(store.list()) }
    var input by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NeoIconButton(icon = Icons.Rounded.ArrowBack, description = "返回", onClick = onBack, tint = palette.title)
            Text("单词本", color = palette.title, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp))
        }

        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = NeoDimens.screenPadding).padding(bottom = 30.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    label = { Text("添加单词或短语") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xFF2B5ACF))
                        .clickable {
                            if (store.add(input)) {
                                words = store.list()
                                input = ""
                                message = null
                            } else {
                                message = "请输入有效单词（已存在或超长则忽略）"
                            }
                        }.padding(horizontal = 18.dp, vertical = 14.dp),
                ) {
                    Text("保存", color = Color.White, fontSize = 14.sp)
                }
            }
            message?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = Color(0xFFC0392B), fontSize = 12.sp)
            }
            Spacer(Modifier.height(14.dp))

            if (words.isEmpty()) {
                Text(
                    "还没有保存的单词。\n暂停视频并点按字幕中的单词，即可保存到这里。\n也可在上方手动添加。",
                    color = palette.secondaryText, fontSize = 13.sp,
                )
            } else {
                LazyColumn(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                    items(words, key = { it.word }) { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                .background(Color.White).padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(item.word, color = palette.title, fontSize = 15.sp, modifier = Modifier.weight(1f))
                            NeoIconButton(
                                icon = Icons.Rounded.Delete,
                                description = "删除 ${item.word}",
                                onClick = {
                                    store.remove(item.word)
                                    words = store.list()
                                },
                                tint = Color(0xFFC0392B),
                            )
                        }
                    }
                }
            }
        }
    }
}
