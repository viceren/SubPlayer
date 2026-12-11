package com.subplayer.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.subplayer.app.data.MpvConfigEditor
import com.subplayer.app.ui.components.RoundIconButton
import com.subplayer.app.ui.components.ScreenTitle
import com.subplayer.app.ui.theme.Tokens

/**
 * mpv.conf editor (NeoPlayer report §7.2: `PlayerActivity` keeps mpv.conf/input.conf in
 * sync). Rows are line-numbered, the raw text is what gets written, and saving validates
 * first. The file lands in filesDir where mpv reads it on the next start.
 */
@Composable
fun MpvConfigScreen(onBack: () -> Unit) {
  BackHandler { onBack() }
  val context = LocalContext.current
  val editor = remember { MpvConfigEditor(context) }

  var text by remember { mutableStateOf(editor.load()) }
  var issues by remember { mutableStateOf(emptyList<String>()) }
  var showValidation by remember { mutableStateOf(false) }
  var showCheatSheet by remember { mutableStateOf(false) }

  fun rescan() {
    issues = editor.validate(text)
  }

  Column(
    Modifier
      .fillMaxSize()
      .background(Tokens.Bg)
      .padding(horizontal = 18.dp),
  ) {
    Spacer(Modifier.height(18.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
      RoundIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onClick = onBack, size = 26)
      Spacer(Modifier.width(10.dp))
      ScreenTitle("mpv 配置")
      Spacer(Modifier.weight(1f))
      TextButton(onClick = { showCheatSheet = !showCheatSheet }) {
        Text(if (showCheatSheet) "收起" else "常用项", fontSize = 13.sp)
      }
      TextButton(onClick = {
        rescan()
        showValidation = true
      }) { Text("保存", fontSize = 14.sp, color = Tokens.AccentDeep) }
    }
    Spacer(Modifier.height(6.dp))
    Text(
      if (editor.exists) "直接编辑 mpv.conf，保存后下次启动 mpv 内核生效。"
      else "还没有 mpv.conf，保存后会创建在应用数据目录。",
      color = Tokens.TextTertiary,
      fontSize = 12.sp,
    )
    Spacer(Modifier.height(10.dp))

    if (showCheatSheet) {
      LazyColumn(
        Modifier
          .fillMaxWidth()
          .height(180.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(Tokens.ChipBg)
          .padding(10.dp),
      ) {
        items(editor.cheatSheet) { (key, desc) ->
          Row(Modifier.padding(vertical = 3.dp)) {
            Text(key, color = Tokens.AccentDeep, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
            Spacer(Modifier.width(8.dp))
            Text(desc, color = Tokens.TextTertiary, fontSize = 12.sp, maxLines = 1)
          }
        }
      }
      Spacer(Modifier.height(10.dp))
    }

    Box(
      Modifier
        .fillMaxWidth()
        .weight(1f)
        .clip(RoundedCornerShape(10.dp))
        .background(Tokens.ChipBg)
        .padding(12.dp),
    ) {
      val scroll = rememberScrollState()
      Column(
        Modifier
          .fillMaxSize()
          .verticalScroll(scroll)
          .horizontalScroll(rememberScrollState()),
      ) {
        val lines = text.lineSequence().toList()
        lines.forEachIndexed { i, line ->
          Row(verticalAlignment = Alignment.Top) {
            Text(
              "${i + 1}",
              color = Tokens.TextTertiary,
              fontSize = 12.sp,
              fontFamily = FontFamily.Monospace,
              modifier = Modifier.width(28.dp),
            )
            Text(
              line.ifEmpty { " " },
              color = if (line.trimStart().startsWith("#")) Tokens.TextTertiary else Tokens.TextPrimary,
              fontSize = 13.sp,
              fontFamily = FontFamily.Monospace,
            )
          }
          Spacer(Modifier.height(2.dp))
        }
      }
      // Editable text field layered under the read-only preview keeps selection sane.
      BasicTextField(
        value = text,
        onValueChange = { text = it },
        textStyle = TextStyle(
          color = Color.Transparent,
          fontSize = 13.sp,
          fontFamily = FontFamily.Monospace,
        ),
        cursorBrush = SolidColor(Tokens.AccentDeep),
        modifier = Modifier.fillMaxSize(),
      )
    }
  }

  if (showValidation) {
    LaunchedEffect(issues) { if (issues.isNotEmpty()) showValidation = true }
    AlertDialog(
      onDismissRequest = { showValidation = false },
      title = { Text(if (issues.isEmpty()) "已保存" else "有 ${issues.size} 处问题") },
      text = {
        Column {
          if (issues.isEmpty()) {
            Text("mpv.conf 已写入应用数据目录，下次启动 mpv 内核时生效。")
          } else {
            Text("以下语法问题不会阻止保存，但建议先修：", fontSize = 13.sp)
            issues.forEach { Text("• $it", fontSize = 12.sp, color = Color(0xFFFF8A80)) }
          }
        }
      },
      confirmButton = {
        TextButton(onClick = {
          editor.save(text)
          showValidation = false
        }) { Text("保存") }
      },
      dismissButton = {
        TextButton(onClick = { showValidation = false }) { Text("取消") }
      },
    )
  }
}