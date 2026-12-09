package com.subplayer.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.subplayer.app.data.DlnaClient
import com.subplayer.app.data.DlnaDevice
import com.subplayer.app.ui.theme.Tokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Cast sheet: discovers DLNA renderers on the LAN and hands the current media URL
 * to the selected device. Discovery runs off the main thread; a refresh re-scans.
 */
@Composable
fun CastSheet(
  mediaUrl: String,
  mediaTitle: String,
  onDismiss: () -> Unit,
  onCast: (DlnaDevice) -> Unit,
) {
  // Test-injectable default renderer address (Settings.Global, set by adb).
  val context = androidx.compose.ui.platform.LocalContext.current
  val defaultUrl = remember {
    runCatching {
      android.provider.Settings.Global.getString(
        context.contentResolver,
        "subplayer_test_dlna_url",
      ) ?: ""
    }.getOrDefault("")
  }
  var devices by remember { mutableStateOf<List<DlnaDevice>>(emptyList()) }
  var scanning by remember { mutableStateOf(true) }
  var error by remember { mutableStateOf<String?>(null) }
  var scanToken by remember { mutableStateOf(0) }
  var manualMode by remember { mutableStateOf(false) }
  var manualUrl by remember { mutableStateOf(defaultUrl) }
  var manualError by remember { mutableStateOf<String?>(null) }

  LaunchedEffect(scanToken) {
    scanning = true
    error = null
    val found = withContext(Dispatchers.IO) {
      runCatching { DlnaClient.discover(3000) }
    }
    found.onSuccess { devices = it }
    found.onFailure { error = it.message ?: it.toString() }
    scanning = false
  }

  Box(Modifier.fillMaxSize()) {
    Box(
      Modifier
        .fillMaxSize()
        .background(Color(0x99000000))
        .clickable(onClick = onDismiss),
    )
    Column(
      Modifier
        .align(Alignment.BottomCenter)
        .fillMaxWidth()
        .navigationBarsPadding()
        .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
        .background(Color(0xFF17171F))
        .padding(vertical = 16.dp),
    ) {
      Row(
        Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text("投屏到", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.weight(1f))
        Icon(
          Icons.Filled.Refresh,
          "Rescan",
          tint = Tokens.AccentSoft,
          modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable { scanToken++ }
            .padding(6.dp)
            .size(20.dp),
        )
      }

      if (scanning) {
        Row(
          Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 20.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          CircularProgressIndicator(
            color = Tokens.AccentSoft,
            strokeWidth = 2.dp,
            modifier = Modifier.size(18.dp),
          )
          Spacer(Modifier.width(12.dp))
          Text("正在搜索局域网设备…", color = Color(0xFF9AA0B4), fontSize = 14.sp)
        }
      } else if (devices.isEmpty()) {
        Column(Modifier.padding(horizontal = 22.dp, vertical = 20.dp)) {
          Text("未发现可投屏设备", color = Color(0xFFE2E5EF), fontSize = 15.sp)
          Spacer(Modifier.height(6.dp))
          Text(
            error ?: "请确认手机与电视/盒子在同一 Wi-Fi，且设备已开启 DLNA 投屏。",
            color = Color(0xFF9AA0B4),
            fontSize = 13.sp,
          )
          Spacer(Modifier.height(14.dp))
          if (!manualMode) {
            Text(
              "手动输入渲染器地址",
              color = Tokens.AccentSoft,
              fontSize = 14.sp,
              modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable { manualMode = true }
                .padding(6.dp),
            )
          } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
              OutlinedTextField(
                value = manualUrl,
                onValueChange = { manualUrl = it },
                placeholder = { Text("http://host:port/description.xml") },
                singleLine = true,
                modifier = Modifier.weight(1f),
              )
              Spacer(Modifier.width(8.dp))
              Box(
                Modifier
                  .clip(RoundedCornerShape(10.dp))
                  .background(Tokens.AccentDeep)
                  .clickable {
                    val url = manualUrl.trim()
                    if (url.isNotEmpty()) {
                      val result = kotlinx.coroutines.runBlocking {
                        withContext(Dispatchers.IO) { DlnaClient.fromLocation(url) }
                      }
                      result.onSuccess { onCast(it) }
                        .onFailure { manualError = it.message ?: it.toString() }
                    }
                  }
                  .padding(horizontal = 14.dp, vertical = 10.dp),
              ) {
                Text("连接", color = Color.White, fontSize = 14.sp)
              }
            }
            manualError?.let {
              Spacer(Modifier.height(6.dp))
              Text(it, color = Color(0xFFFF8A80), fontSize = 12.sp)
            }
          }
        }
      } else {
        devices.forEach { device ->
          Row(
            Modifier
              .fillMaxWidth()
              .clickable { onCast(device) }
              .padding(horizontal = 22.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(Icons.Filled.Cast, null, tint = Tokens.AccentSoft, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
              Text(device.friendlyName, color = Color(0xFFE2E5EF), fontSize = 15.sp)
              Spacer(Modifier.height(2.dp))
              Text(
                device.location.substringAfter("://").substringBefore('/'),
                color = Color(0xFF878C9C),
                fontSize = 11.sp,
              )
            }
          }
        }
      }
    }
  }
}
