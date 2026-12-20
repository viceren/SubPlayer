package com.replica.app.ui.vault

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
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
import com.replica.app.security.VaultKeeper
import com.replica.app.ui.components.NeoDimens
import com.replica.app.ui.components.NeoIconButton
import com.replica.app.ui.theme.neoColors
import java.util.concurrent.Executors

/**
 * 保险库（SPEC「其他」）：条目经生物识别认证后加密存储（AndroidKeyStore 门控）。
 * 用 androidx.biometric.BiometricPrompt（需 FragmentActivity 承载）。
 * 无 biometrics 认证能力时给出提示，不崩溃。
 */
@Composable
fun VaultScreen(onBack: () -> Unit) {
    val palette = neoColors()
    val context = LocalContext.current
    val keeper = remember { VaultKeeper(context) }
    var labels by remember { mutableStateOf(keeper.labels()) }
    var label by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }
    var revealed by remember { mutableStateOf<Pair<String, String>?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    val biometricAvailable = remember {
        runCatching {
            BiometricManager.from(context).canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_STRONG,
            ) == BiometricManager.BIOMETRIC_SUCCESS
        }.getOrDefault(false)
    }

    fun authenticate(
        cryptoObject: BiometricPrompt.CryptoObject?,
        onSuccess: (BiometricPrompt.CryptoObject) -> Unit,
    ) {
        val activity = context as? androidx.fragment.app.FragmentActivity ?: run {
            message = "当前界面不支持生物识别"
            return
        }
        val executor = Executors.newSingleThreadExecutor()
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    executor.shutdown()
                    result.cryptoObject?.let(onSuccess)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    executor.shutdown()
                    message = "认证失败：$errString"
                }
            },
        )
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("保险库验证")
            .setSubtitle("验证身份后访问加密内容")
            .setNegativeButtonText("取消")
            .build()
        if (cryptoObject != null) prompt.authenticate(promptInfo, cryptoObject)
        else prompt.authenticate(promptInfo)
    }

    Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NeoIconButton(icon = Icons.Rounded.ArrowBack, description = "返回", onClick = onBack, tint = palette.title)
            Text("保险库", color = palette.title, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp))
        }

        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = NeoDimens.screenPadding).padding(bottom = 40.dp),
        ) {
            Text(
                text = "条目由设备生物识别保护的密钥加密，密钥不离开安全硬件。",
                color = palette.secondaryText, fontSize = 12.sp,
            )
            Spacer(Modifier.height(16.dp))

            OutlinedTextField(
                value = label, onValueChange = { label = it },
                label = { Text("名称") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = secret, onValueChange = { secret = it },
                label = { Text("要保存的内容") }, modifier = Modifier.fillMaxWidth(), minLines = 3,
            )
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                    .background(if (biometricAvailable) Color(0xFF2B5ACF) else Color(0xFFB9C3D6))
                    .clickable(enabled = biometricAvailable && label.isNotBlank() && secret.isNotBlank()) {
                        // 认证成功后才生成/使用加密 cipher（密钥需用户认证才可解）
                        authenticate(BiometricPrompt.CryptoObject(keeper.cipherForEncrypt())) { crypto ->
                            runCatching {
                                val cipher = crypto.cipher ?: error("未获得加密 cipher")
                                val payload = keeper.encryptWith(cipher, secret)
                                keeper.put(label.trim(), payload)
                                labels = keeper.labels()
                                label = ""; secret = ""; message = "已加密保存"
                            }.onFailure { message = "加密失败：${it.message}" }
                        }
                    }.padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("生物识别加密保存", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }

            message?.let {
                Spacer(Modifier.height(10.dp))
                Text(it, color = if (it == "已加密保存") Color(0xFF2E7D32) else Color(0xFFC0392B), fontSize = 13.sp)
            }

            Spacer(Modifier.height(20.dp))
            Text("已保存条目（${labels.size}）", color = palette.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            if (labels.isEmpty()) {
                Text("暂无条目", color = palette.secondaryText, fontSize = 13.sp)
            } else {
                labels.forEach { item ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color.White)
                            .clickable {
                                val payload = keeper.get(item) ?: return@clickable
                                authenticate(BiometricPrompt.CryptoObject(keeper.cipherForDecrypt(payload))) { crypto ->
                                    runCatching {
                                        val cipher = crypto.cipher ?: error("未获得解密 cipher")
                                        revealed = item to keeper.decryptWith(cipher, payload)
                                    }.onFailure { message = "解密失败：${it.message}" }
                                }
                            }.padding(horizontal = 12.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(item, color = palette.title, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Text("点击解密", color = Color(0xFF2B5ACF), fontSize = 12.sp)
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
            revealed?.let { (name, text) ->
                Spacer(Modifier.height(14.dp))
                Text("解密结果 · $name", color = Color(0xFF2E7D32), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(text, color = palette.title, fontSize = 13.sp)
            }
        }
    }
}
