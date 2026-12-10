package com.subplayer.app.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.subplayer.app.data.MediaInfoReader
import com.subplayer.app.ui.components.RoundIconButton
import com.subplayer.app.ui.components.ScreenTitle
import com.subplayer.app.ui.theme.Tokens

/**
 * Technical media information page (NeoPlayer report §7.4). Shows the raw MediaInfoLib
 * text report for the currently playing file.
 */
@Composable
fun MediaInfoScreen(
  uri: Uri,
  displayName: String,
  onBack: () -> Unit,
) {
  BackHandler { onBack() }

  var loading by remember { mutableStateOf(true) }
  var report by remember { mutableStateOf<String?>(null) }
  var error by remember { mutableStateOf<String?>(null) }
  val context = androidx.compose.ui.platform.LocalContext.current

  LaunchedEffect(uri) {
    loading = true
    MediaInfoReader.describe(
      context = context,
      uri = uri,
      displayName = displayName,
    ).onSuccess { report = it }
      .onFailure { error = it.message ?: it.toString() }
    loading = false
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
      ScreenTitle("媒体信息")
    }
    Spacer(Modifier.height(12.dp))

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopStart) {
      when {
        loading -> Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) {
          CircularProgressIndicator(color = Tokens.AccentSoft)
        }
        error != null -> Text(
          "读取失败：$error",
          color = Color(0xFFFF8A80),
          fontSize = 14.sp,
        )
        else -> Column(
          Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .horizontalScroll(rememberScrollState()),
        ) {
          Text(
            text = report.orEmpty(),
            color = Tokens.TextPrimary,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
            lineHeight = 17.sp,
            fontWeight = FontWeight.Normal,
            modifier = Modifier.padding(bottom = 24.dp),
          )
        }
      }
    }
  }
}
