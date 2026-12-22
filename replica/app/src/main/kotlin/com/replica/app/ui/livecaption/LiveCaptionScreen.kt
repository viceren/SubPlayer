package com.replica.app.ui.livecaption

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.app.Activity
import android.media.projection.MediaProjectionManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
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
import androidx.core.content.ContextCompat
import com.replica.app.ui.components.NeoDimens
import com.replica.app.ui.components.NeoIconButton
import com.replica.app.ui.theme.neoColors

/**
 * 实时字幕（对齐原版 NeoPlayer 的设置页结构）：
 * 语音 / 翻译 / 权限（悬浮窗 + 录音）/ 字幕生成方式（设备端）/ 启动开关。
 *
 * 效果级说明：边听边译质量低于为已保存视频生成的字幕（与原版一致）。
 */
@Composable
fun LiveCaptionScreen(onBack: () -> Unit) {
    val palette = neoColors()
    val context = LocalContext.current
    var audioGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED,
        )
    }
    var overlayGranted by remember { mutableStateOf(LiveCaptionService.canDrawOverlays(context)) }
    var modelInstalled by remember {
        mutableStateOf(java.io.File(
            context.filesDir,
            "asr_models/${com.replica.core.ai.AsrModelCatalog.STREAMING_ZIPFORMER_ZH.id}/tokens.txt",
        ).isFile)
    }
    var running by remember { mutableStateOf(false) }
    var translateTo by remember { mutableStateOf(LiveCaptionPrefs.translateTo(context)) }
    var audioSource by remember { mutableStateOf(LiveCaptionPrefs.audioSource(context)) }
    var projectionGranted by remember { mutableStateOf(false) }
    var pendingProjection by remember { mutableStateOf<Pair<Int, Intent>?>(null) }

    val audioLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        audioGranted = granted
    }
    val projectionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            projectionGranted = true
            pendingProjection = result.resultCode to result.data!!
            // 授权成功后立即重启服务，避免 Activity 重建导致 Intent 丢失
            if (audioGranted && overlayGranted && modelInstalled) {
                LiveCaptionService.start(context, result.resultCode, result.data)
                running = true
            }
        }
    }

    fun chooseAudioSource(source: String) {
        audioSource = source
        LiveCaptionPrefs.setAudioSource(context, source)
        if (source == "app" && !projectionGranted) {
            val mgr = context.getSystemService(MediaProjectionManager::class.java)
            projectionLauncher.launch(mgr.createScreenCaptureIntent())
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NeoIconButton(icon = Icons.Rounded.ArrowBack, description = "返回", onClick = onBack, tint = palette.title)
            Text("实时字幕", color = palette.title, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp))
        }

        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = NeoDimens.screenPadding).padding(bottom = 40.dp),
        ) {
            Text("在其他应用上显示实时字幕", color = palette.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(14.dp))

            InfoCard {
                SettingLine("语音", "自动（中文流式模型）")
                Spacer(Modifier.height(4.dp))
                Text("翻译（需配置 API key；无 key 显示原语言）", color = palette.secondaryText, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    LiveCaptionPrefs.TARGETS.forEach { (code, label) ->
                        val selected = translateTo == code
                        Text(
                            label,
                            color = if (selected) Color.White else palette.title,
                            fontSize = 12.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) Color(0xFF2B5ACF) else Color(0xFFEEF2F8))
                                .clickable {
                                    LiveCaptionPrefs.setTranslateTo(context, code)
                                    translateTo = code
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "声音会边听边译，因此质量低于为已保存视频生成的字幕。",
                    color = palette.secondaryText, fontSize = 12.sp,
                )
            }

            Spacer(Modifier.height(18.dp))
            Text("需要允许", color = palette.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            InfoCard {
                Text("音频来源", color = palette.title, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    listOf("mic" to "麦克风（环境声）", "app" to "应用音频（屏幕共享）").forEach { (code, label) ->
                        val selected = audioSource == code
                        Text(
                            label,
                            color = if (selected) Color.White else palette.title,
                            fontSize = 12.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) Color(0xFF2B5ACF) else Color(0xFFEEF2F8))
                                .clickable { chooseAudioSource(code) }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                }
                Spacer(Modifier.height(8.dp))
                PermissionLine("录制音频", audioGranted) {
                    audioLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
                if (audioSource == "app") {
                    PermissionLine("屏幕共享（选择需要字幕的应用）", projectionGranted) {
                        val mgr = context.getSystemService(MediaProjectionManager::class.java)
                        projectionLauncher.launch(mgr.createScreenCaptureIntent())
                    }
                }
                PermissionLine("显示在其他应用上层", overlayGranted) {
                    context.startActivity(
                        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
                PermissionLine("流式中文模型", modelInstalled) {
                    // 引导去端侧字幕模型页（由上层导航回调处理，这里只提示）
                }
            }

            Spacer(Modifier.height(18.dp))
            Text("字幕生成方式", color = palette.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            InfoCard {
                Text("在此手机上（设备端），现在即可使用。", color = palette.secondaryText, fontSize = 13.sp)
                Text(
                    "使用 sherpa-onnx 流式中文模型，无网络、无 API key，音频不上传。",
                    color = palette.secondaryText, fontSize = 12.sp,
                )
            }

            Spacer(Modifier.height(20.dp))
            val ready = audioGranted && overlayGranted && modelInstalled &&
                (audioSource == "mic" || projectionGranted)
            Box(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(if (ready) Color(0xFF2B5ACF) else Color(0xFF9AA6B8))
                    .clickable(enabled = ready) {
                        if (running) {
                            LiveCaptionService.stop(context)
                            running = false
                        } else {
                            val proj = pendingProjection
                            if (audioSource == "app" && proj != null) {
                                LiveCaptionService.start(context, proj.first, proj.second)
                            } else {
                                LiveCaptionService.start(context)
                            }
                            running = true
                        }
                    }.padding(vertical = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (running) "停止实时字幕" else if (ready) "启动实时字幕" else "请先完成上述权限与模型",
                    color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun InfoCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(Color.White).padding(horizontal = 16.dp, vertical = 12.dp),
        content = { content() },
    )
}

@Composable
private fun SettingLine(label: String, value: String) {
    val palette = neoColors()
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(label, color = palette.secondaryText, fontSize = 13.sp, modifier = Modifier.weight(0.35f))
        Text(value, color = palette.title, fontSize = 13.sp, modifier = Modifier.weight(0.65f))
    }
}

@Composable
private fun PermissionLine(label: String, granted: Boolean, onClick: () -> Unit) {
    val palette = neoColors()
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).clickable { onClick() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "${if (granted) "✓" else "•"}  $label",
            color = if (granted) Color(0xFF2E7D32) else Color(0xFFC0392B),
            fontSize = 13.sp, modifier = Modifier.weight(1f),
        )
        Text(if (granted) "已允许" else "点击授予", color = palette.secondaryText, fontSize = 12.sp)
    }
}
