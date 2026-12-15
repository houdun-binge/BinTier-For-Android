package dev.bintier.android

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Login
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private enum class Scene(
    @StringRes val titleRes: Int,
    @StringRes val descRes: Int,
    @StringRes val badgeRes: Int?,
    val icon: ImageVector,
) {
    Join(R.string.new_network_scene_join_title, R.string.new_network_scene_join_desc, R.string.new_network_scene_join_badge, Icons.AutoMirrored.Outlined.Login),
    Create(R.string.new_network_scene_create_title, R.string.new_network_scene_create_desc, null, Icons.Outlined.AddCircleOutline),
    Server(R.string.new_network_scene_server_title, R.string.new_network_scene_server_desc, null, Icons.Outlined.Dns),
    Proxy(R.string.new_network_scene_proxy_title, R.string.new_network_scene_proxy_desc, R.string.new_network_scene_proxy_badge, Icons.Outlined.SwapHoriz),
}

/**
 * 新建实例：先选场景，再只填这个场景需要的字段。与桌面端的四张卡一一对应。
 */
@Composable
fun NewNetworkScreen(
    modifier: Modifier,
    servers: List<ServerItem>,
    onCreate: (String) -> Unit,
) {
    // 用场景名而不是 Scene 枚举做 saveable，旋转/重建后能回到同一个表单。
    var sceneName by rememberSaveable { mutableStateOf<String?>(null) }
    val current = sceneName?.let { name -> Scene.entries.firstOrNull { it.name == name } }
    val nav = LocalNavController.current
    // 先退回场景选择，再退出「新建网络」页面。
    BackHandler { if (current == null) nav?.popBackStack() else sceneName = null }

    Column(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding(),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = {
                if (current == null) nav?.popBackStack() else sceneName = null
            }) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.new_network_back),
                    tint = TextPrimary,
                )
            }
            Text(
                if (current == null) stringResource(R.string.new_network_title) else stringResource(current.titleRes),
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
            )
        }

        if (current == null) {
            ScenePicker(
                onPick = { sceneName = it.name },
                onCancel = { nav?.popBackStack() },
            )
        } else {
            SceneForm(
                scene = current,
                servers = servers,
                // 导入成功与否由外层决定是否退回；页面本身不重复弹栈。
                onCreate = { onCreate(it) },
            )
        }
    }
}

@Composable
private fun ScenePicker(onPick: (Scene) -> Unit, onCancel: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Text(
            stringResource(R.string.new_network_picker_prompt),
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
        )
        Spacer(Modifier.height(16.dp))
        Scene.entries.forEach { s ->
            val title = stringResource(s.titleRes)
            val badge = s.badgeRes?.let { stringResource(it) }
            AppCard(
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        onClickLabel = stringResource(R.string.new_network_pick_scene, title),
                        role = Role.Button,
                    ) { onPick(s) },
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(AccentSoft)
                            .clearAndSetSemantics {},
                        contentAlignment = Alignment.Center,
                    ) { Icon(s.icon, contentDescription = null, tint = Accent, modifier = Modifier.size(24.dp)) }
                    Column(
                        Modifier
                            .weight(1f)
                            .padding(start = 14.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            if (badge != null) {
                                Spacer(Modifier.width(8.dp))
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(OkSoft)
                                        .padding(horizontal = 8.dp, vertical = 2.dp),
                                ) {
                                    Text(badge, fontSize = 10.sp, color = OkGreen, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            stringResource(s.descRes),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        Text(
            stringResource(R.string.new_network_picker_hint),
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
            modifier = Modifier.padding(vertical = 4.dp),
        )
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onCancel) {
            Text(stringResource(R.string.new_network_cancel), color = TextSecondary)
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SceneForm(
    scene: Scene,
    servers: List<ServerItem>,
    onCreate: (String) -> Unit,
) {
    var hostname by rememberSaveable { mutableStateOf("android") }
    var network by rememberSaveable { mutableStateOf("") }
    // 密钥与邀请链接不进 Bundle；旋转后需重新输入，避免明文密钥落进系统 saved state。
    var secret by remember { mutableStateOf("") }
    var peer by rememberSaveable { mutableStateOf("") }
    var port by rememberSaveable { mutableStateOf(if (scene == Scene.Proxy) "1080" else "") }
    var link by remember { mutableStateOf("") }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            stringResource(scene.descRes),
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
        )
        Spacer(Modifier.height(2.dp))

        if (scene == Scene.Join) {
            val linkValid = remember(link) { Invite.toToml(link) != null }
            OutlinedTextField(
                value = link,
                onValueChange = { link = it },
                label = {
                    Text(stringResource(R.string.new_network_invite_label), fontSize = 13.sp)
                },
                minLines = 4,
                maxLines = 6,
                isError = link.isNotBlank() && !linkValid,
                shape = RoundedCornerShape(16.dp),
                textStyle = TextStyle(fontSize = 12.sp, fontFamily = FontFamily.Monospace),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    autoCorrectEnabled = false,
                ),
                supportingText = if (link.isNotBlank() && !linkValid) {
                    {
                        Text(
                            stringResource(R.string.new_network_invite_invalid),
                            style = MaterialTheme.typography.bodySmall,
                            color = Danger,
                        )
                    }
                } else {
                    null
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = { onCreate(link) },
                enabled = link.isNotBlank() && linkValid,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Accent,
                    contentColor = OnAccent,
                    disabledContainerColor = Track,
                    disabledContentColor = TextSecondary,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
            ) {
                Text(
                    stringResource(R.string.new_network_paste_join),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            return@Column
        }

        val portNum = port.trim().toIntOrNull()
        val portInvalid = when (scene) {
            Scene.Create -> port.isNotBlank() && (portNum == null || portNum !in 1..65535)
            Scene.Proxy -> portNum == null || portNum !in 1..65535
            else -> false
        }
        Field(stringResource(R.string.new_network_field_device_name), hostname) { hostname = it }
        Field(stringResource(R.string.new_network_field_network_name), network, required = true) { network = it }
        Field(
            stringResource(R.string.new_network_field_network_secret),
            secret,
            helper = stringResource(
                if (scene == Scene.Create) R.string.new_network_helper_secret_create
                else R.string.new_network_helper_secret_optional
            ),
            keyboardType = KeyboardType.Password,
            masked = true,
        ) { secret = it }

        if (scene == Scene.Server || scene == Scene.Proxy) {
            Field(
                stringResource(R.string.new_network_field_server_addr),
                peer,
                required = true,
                helper = stringResource(R.string.new_network_helper_server_addr),
                keyboardType = KeyboardType.Uri,
            ) { peer = it }
        }
        if (scene == Scene.Create) {
            Field(
                stringResource(R.string.new_network_field_listen_port),
                port,
                numeric = true,
                helper = stringResource(R.string.new_network_helper_listen_port),
                error = if (portInvalid) stringResource(R.string.new_network_port_invalid) else null,
            ) { port = it }
        }
        if (scene == Scene.Proxy) {
            Field(
                stringResource(R.string.new_network_field_socks5_port),
                port,
                numeric = true,
                error = if (portInvalid) stringResource(R.string.new_network_port_invalid) else null,
            ) { port = it }
            Text(
                stringResource(R.string.new_network_proxy_note),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
            )
        }
        if (servers.isNotEmpty() && scene != Scene.Create) {
            Text(
                stringResource(R.string.new_network_from_address_book),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
            )
            servers.forEach { srv ->
                TextButton(onClick = { peer = srv.uri }) {
                    Icon(
                        Icons.Outlined.Add,
                        contentDescription = null,
                        tint = Accent,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(srv.uri, fontSize = 12.sp, color = Accent)
                }
            }
        }

        val valid = network.isNotBlank() &&
            (scene == Scene.Create || peer.isNotBlank()) &&
            (scene != Scene.Create || secret.isNotBlank()) &&
            !portInvalid
        Spacer(Modifier.height(4.dp))
        Button(
            onClick = {
                val toml = Invite.renderToml(
                    hostname = hostname,
                    networkName = network.trim(),
                    secret = secret.trim(),
                    dhcp = true,
                    ipv4 = "",
                    peers = if (peer.isBlank()) emptyList() else listOf(peer.trim()),
                    listenPort = if (scene == Scene.Create) port.trim().toIntOrNull() else null,
                    proxies = emptyList(),
                    socks5Port = if (scene == Scene.Proxy) port.trim().toIntOrNull() ?: 1080 else null,
                )
                onCreate(toml)
            },
            enabled = valid,
            shape = RoundedCornerShape(50),
            colors = ButtonDefaults.buttonColors(
                containerColor = Accent,
                contentColor = OnAccent,
                disabledContainerColor = Track,
                disabledContentColor = TextSecondary,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
        ) {
            Text(
                stringResource(
                    if (scene == Scene.Proxy) R.string.new_network_create_proxy
                    else R.string.new_network_create
                ),
                style = MaterialTheme.typography.labelLarge,
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    error: String? = null,
    helper: String? = null,
    required: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    numeric: Boolean = false,
    masked: Boolean = false,
    onChange: (String) -> Unit,
) {
    var revealed by remember { mutableStateOf(false) }
    val supporting: (@Composable () -> Unit)? = when {
        error != null -> {
            { Text(error, style = MaterialTheme.typography.bodySmall, color = Danger) }
        }
        helper != null -> {
            { Text(helper, style = MaterialTheme.typography.bodySmall, color = TextSecondary) }
        }
        else -> null
    }
    OutlinedTextField(
        value = value,
        onValueChange = { raw -> onChange(if (numeric) raw.filter { it.isDigit() } else raw) },
        label = {
            Text(
                if (required) stringResource(R.string.new_network_field_required, label) else label,
                fontSize = 13.sp,
            )
        },
        isError = error != null,
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        keyboardOptions = KeyboardOptions(
            keyboardType = if (numeric) KeyboardType.Number else keyboardType,
            autoCorrectEnabled = false,
        ),
        visualTransformation = if (masked && !revealed) {
            PasswordVisualTransformation()
        } else {
            VisualTransformation.None
        },
        trailingIcon = if (masked) {
            {
                IconButton(onClick = { revealed = !revealed }) {
                    Icon(
                        if (revealed) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        contentDescription = if (revealed) {
                            stringResource(R.string.new_network_hide_field, label)
                        } else {
                            stringResource(R.string.new_network_show_field, label)
                        },
                        tint = TextSecondary,
                    )
                }
            }
        } else {
            null
        },
        supportingText = supporting,
        modifier = Modifier.fillMaxWidth(),
    )
}
