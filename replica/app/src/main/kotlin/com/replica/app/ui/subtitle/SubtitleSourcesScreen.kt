package com.replica.app.ui.subtitle

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.replica.app.ui.components.NeoIconButton
import com.replica.app.ui.theme.neoColors
import com.replica.core.subtitle.ApiKeyStore
import kotlinx.coroutines.launch

/**
 * 字幕源 API key 配置。
 *
 * 2026-12 实测：四个字幕源都要 key（wyzie.io 也已改为 401 "API key required"），
 * 不填 key 在线检索必然为空。key 只落加密存储（ApiKeyStore），不写 Room、不进日志。
 */
@Composable
fun SubtitleSourcesScreen(
    keyStore: ApiKeyStore,
    onBack: () -> Unit,
) {
    val palette = neoColors()
    val scope = rememberCoroutineScope()

    val sources = remember {
        listOf(
            SourceSpec("opensubtitles", "OpenSubtitles", "api.opensubtitles.com", "免费注册后可在控制台看到 API key"),
            SourceSpec("subdl", "SubDL", "api.subdl.com", "subdl.com 申请 key，每月有免费额度"),
            SourceSpec("wyzie", "wyzie.io", "sub.wyzie.io", "在 sub.wyzie.io/redeem 领取免费 key"),
            SourceSpec("xunlei", "迅雷字幕", "api-shoulei-ssl.xunlei.com", "接口结构为推断实现，联调前建议先不用"),
            // AI 字幕生成用的 OpenAI 兼容 key（也供字幕翻译使用）
            SourceSpec("openai", "OpenAI（AI 字幕）", "api.openai.com", "用于 AI 字幕转录/翻译；也支持兼容端点"),
        )
    }
    // 输入值 / 保存反馈都用可观察状态，否则保存后不重组、读到的也是空值
    val texts = remember { mutableStateMapOf<String, String>() }
    val marks = remember { mutableStateMapOf<String, String>() }

    LaunchedEffect(Unit) {
        sources.forEach { spec ->
            texts[spec.id] = keyStore.get(spec.id).orEmpty()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NeoIconButton(icon = Icons.Rounded.ArrowBack, description = "返回", onClick = onBack, tint = palette.title)
            Text("字幕源密钥", color = palette.title, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 40.dp),
        ) {
            Text(
                text = "在线字幕检索用这些源的密钥。密钥经 AndroidKeyStore 加密后保存在本机，不进数据库、不上传。",
                color = palette.secondaryText,
                fontSize = 12.sp,
            )
            Spacer(Modifier.height(16.dp))
            sources.forEach { spec ->
                val text = texts[spec.id].orEmpty()
                val mark = marks[spec.id]
                Column(modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(spec.name, color = palette.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.weight(1f))
                        Text(spec.host, color = palette.secondaryText, fontSize = 11.sp)
                    }
                    Spacer(Modifier.height(4.dp))
                    OutlinedTextField(
                        value = text,
                        onValueChange = { texts[spec.id] = it; marks.remove(spec.id) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text("粘贴 API key", color = Color(0xFF9AA3B2), fontSize = 13.sp) },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done,
                        ),
                        shape = RoundedCornerShape(12.dp),
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(spec.hint, color = palette.secondaryText, fontSize = 11.sp, modifier = Modifier.weight(1f))
                        Text(
                            text = mark ?: "保存",
                            color = if (mark == null) Color(0xFF2B5ACF) else Color(0xFF2E7D32),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    scope.launch {
                                        val trimmed = text.trim()
                                        keyStore.put(spec.id, trimmed)
                                        marks[spec.id] = if (trimmed.isEmpty()) "已清除" else "已保存 ✓"
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }
    }
}

private data class SourceSpec(val id: String, val name: String, val host: String, val hint: String)
