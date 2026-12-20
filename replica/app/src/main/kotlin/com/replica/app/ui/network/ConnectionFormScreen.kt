package com.replica.app.ui.network

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.replica.app.ui.components.NeoDimens
import com.replica.app.ui.components.NeoIconButton
import com.replica.app.ui.theme.neoColors
import com.replica.core.data.local.entity.NetworkProtocols

/**
 * 连接向导。协议用 chip 选择（切协议时联动默认端口），
 * 密码只在提交时送加密 keyStore，界面不回显已保存密码。
 */
@Composable
fun ConnectionFormScreen(
    state: NetworkViewModel.FormState,
    onProtocolChange: (String) -> Unit,
    onTlsChange: (Boolean) -> Unit,
    onEdit: (
        displayName: String?,
        host: String?,
        port: String?,
        username: String?,
        password: String?,
        basePath: String?,
        anonymous: Boolean?,
    ) -> Unit,
    onSubmit: () -> Unit,
    onBack: () -> Unit,
) {
    val form = state.form
    val palette = neoColors()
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
            Text(
                text = "添加网络连接",
                color = palette.title,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f).padding(start = 4.dp),
            )
            Text(
                text = "保存",
                color = MaterialTheme.colorScheme.primary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(enabled = !state.saving) { onSubmit() }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = NeoDimens.screenPadding),
        ) {
            Spacer(Modifier.height(8.dp))

            Text("协议", color = palette.secondaryText, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                NetworkProtocols.ALL.forEach { protocol ->
                    FilterChip(
                        selected = form.protocol == protocol,
                        onClick = { onProtocolChange(protocol) },
                        label = { Text(protocol, fontSize = 13.sp) },
                    )
                }
            }

            Spacer(Modifier.height(20.dp))
            FormField(
                label = "名称（可选）",
                value = form.displayName,
                placeholder = "例如 家里 NAS",
                onValueChange = { onEdit(it, null, null, null, null, null, null) },
            )
            Spacer(Modifier.height(14.dp))
            FormField(
                label = "服务器地址",
                value = form.host,
                placeholder = "nas.local 或 192.168.1.10",
                onValueChange = { onEdit(null, it, null, null, null, null, null) },
            )
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FormField(
                    label = "端口",
                    value = form.port,
                    placeholder = form.effectivePort.toString(),
                    onValueChange = { onEdit(null, null, it, null, null, null, null) },
                    keyboardType = KeyboardType.Number,
                    modifier = Modifier.weight(1f),
                )
                FormField(
                    label = "远程路径",
                    value = form.basePath,
                    placeholder = "/",
                    onValueChange = { onEdit(null, null, null, null, null, it, null) },
                    modifier = Modifier.weight(2f),
                )
            }

            if (form.protocol == NetworkProtocols.WEBDAV || form.protocol == NetworkProtocols.OPENLIST) {
                Spacer(Modifier.height(14.dp))
                SwitchRow(
                    label = "使用 HTTPS",
                    checked = form.useTls,
                    onCheckedChange = onTlsChange,
                    supporting = "勾选后默认端口变为 443",
                )
            }

            Spacer(Modifier.height(14.dp))
            SwitchRow(
                label = "匿名访问",
                checked = form.anonymous,
                onCheckedChange = { onEdit(null, null, null, null, null, null, it) },
                supporting = "FTP 常配匿名；SMB 需服务端开启 guest",
            )

            if (!form.anonymous) {
                Spacer(Modifier.height(14.dp))
                FormField(
                    label = "用户名",
                    value = form.username,
                    placeholder = "viceren",
                    onValueChange = { onEdit(null, null, null, it, null, null, null) },
                )
                Spacer(Modifier.height(14.dp))
                FormField(
                    label = "密码",
                    value = form.password,
                    placeholder = "••••••",
                    onValueChange = { onEdit(null, null, null, null, it, null, null) },
                    isPassword = true,
                    supporting = "保存在系统加密存储，不写入数据库",
                )
            }

            if (state.error != null) {
                Spacer(Modifier.height(16.dp))
                Text(
                    text = state.error!!,
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 13.sp,
                )
            }

            Spacer(Modifier.height(24.dp))
            if (state.saving) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.height(48.dp))
        }
    }
}

@Composable
private fun FormField(
    label: String,
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    isPassword: Boolean = false,
    supporting: String? = null,
) {
    Column(modifier = modifier) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = { Text(placeholder, color = Color(0xFF9AA3B2), fontSize = 14.sp) },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            visualTransformation = if (isPassword) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
            keyboardOptions = KeyboardOptions(
                keyboardType = if (isPassword) KeyboardType.Password else keyboardType,
                imeAction = ImeAction.Next,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        if (supporting != null) {
            Spacer(Modifier.height(4.dp))
            Text(supporting, color = Color(0xFF9AA3B2), fontSize = 11.sp)
        }
    }
}

@Composable
private fun SwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    supporting: String? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, color = MaterialTheme.colorScheme.onBackground, fontSize = 15.sp)
            if (supporting != null) {
                Text(supporting, color = Color(0xFF9AA3B2), fontSize = 11.sp)
            }
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
