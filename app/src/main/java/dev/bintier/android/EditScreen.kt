package dev.bintier.android

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

private data class FlagSpec(val key: String, @StringRes val labelRes: Int)

private val TRANSPORT_FLAGS = listOf(
    FlagSpec("enable_kcp_proxy", R.string.edit_flag_enable_kcp_proxy),
    FlagSpec("disable_kcp_input", R.string.edit_flag_disable_kcp_input),
    FlagSpec("enable_quic_proxy", R.string.edit_flag_enable_quic_proxy),
    FlagSpec("disable_quic_input", R.string.edit_flag_disable_quic_input),
    FlagSpec("disable_relay_quic", R.string.edit_flag_disable_relay_quic),
    FlagSpec("enable_relay_foreign_network_kcp", R.string.edit_flag_relay_foreign_kcp),
    FlagSpec("enable_relay_foreign_network_quic", R.string.edit_flag_relay_foreign_quic),
)

private val P2P_FLAGS = listOf(
    FlagSpec("p2p_only", R.string.edit_flag_p2p_only),
    FlagSpec("need_p2p", R.string.edit_flag_need_p2p),
    FlagSpec("lazy_p2p", R.string.edit_flag_lazy_p2p),
    FlagSpec("disable_p2p", R.string.edit_flag_disable_p2p),
    FlagSpec("disable_udp_hole_punching", R.string.edit_flag_disable_udp_hole_punching),
    FlagSpec("disable_tcp_hole_punching", R.string.edit_flag_disable_tcp_hole_punching),
    FlagSpec("disable_upnp", R.string.edit_flag_disable_upnp),
    FlagSpec("disable_sym_hole_punching", R.string.edit_flag_disable_sym_hole_punching),
    FlagSpec("relay_all_peer_rpc", R.string.edit_flag_relay_all_peer_rpc),
    FlagSpec("bind_device", R.string.edit_flag_bind_device),
)

private fun isIpv4(value: String): Boolean {
    val parts = value.trim().split('.')
    return parts.size == 4 && parts.all { part ->
        val number = part.toIntOrNull()
        part.isNotEmpty() && part.all { it.isDigit() } && number != null && number in 0..255
    }
}

private data class DraftIssue(val key: String, @StringRes val messageRes: Int)

private fun validateDraft(d: Draft): List<DraftIssue> = buildList {
    if (d.hostname.isBlank()) add(DraftIssue("hostname", R.string.edit_err_name_required))
    if (d.networkName.isBlank()) add(DraftIssue("network_name", R.string.edit_err_network_required))
    if (!d.dhcp) {
        if (d.ipv4.isBlank()) add(DraftIssue("ipv4", R.string.edit_err_ip_required))
        else if (!isIpv4(d.ipv4)) add(DraftIssue("ipv4", R.string.edit_err_ip_invalid))
    }
    fun checkPort(key: String, value: Int?, allowZero: Boolean) {
        if (value == null) return
        val range = if (allowZero) 0..65535 else 1..65535
        if (value !in range) {
            add(
                DraftIssue(
                    key,
                    if (allowZero) R.string.edit_err_port_range_optional else R.string.edit_err_port_range_required,
                ),
            )
        }
    }
    checkPort("tcp", d.tcpPort, allowZero = false)
    checkPort("udp", d.udpPort, allowZero = false)
    checkPort("wg", d.wgPort, allowZero = true)
    // wsPort 没有独立输入框，只在导入的 TOML 里出现；不校验，避免保存被无法修改的值挡住。
    if (d.kind == "proxy") checkPort("socks5", d.socks5Port, allowZero = false)
    if (d.mtu !in 576..1500) add(DraftIssue("mtu", R.string.edit_err_mtu_range))
}

/**
 * 草稿以 Keystore 密文写进保存态：旋转/重建不丢密钥编辑，也不把明文密钥交给系统 Bundle。
 * 加密失败时返回空串，恢复时退回原始 toml，宁可丢未保存修改也不泄露明文。
 */
private fun draftForBundle(d: Draft): String =
    runCatching { Secure.encrypt(InstanceToml.render(d)) }.getOrDefault("")

private fun draftFromBundle(saved: String, toml: String): Draft =
    saved.takeIf { it.isNotEmpty() }
        ?.let { Secure.decrypt(it) }
        ?.let { runCatching { InstanceToml.parse(it) }.getOrNull() }
        ?: InstanceToml.parse(toml)

@Composable
fun EditScreen(
    modifier: Modifier,
    toml: String,
    servers: List<ServerItem>,
    serverStatus: Map<String, ProbeResult>,
    onSave: (String) -> Unit,
) {
    val nav = LocalNavController.current
    // 草稿随 Activity 重建恢复，避免旋转屏幕时未保存的修改被静默丢弃。
    val draft = rememberSaveable(
        toml,
        saver = Saver<Draft, String>(
            save = { draftForBundle(it) },
            restore = { saved -> draftFromBundle(saved, toml) },
        ),
    ) { InstanceToml.parse(toml) }
    var advanced by rememberSaveable { mutableStateOf(false) }
    var pickingServer by remember { mutableStateOf(false) }
    var showErrors by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    // 必须绑定原始 toml：绑定 draft 会在重建后把已修改内容当成初始值，dirty 恒为 false。
    val initialRender = remember(toml) { InstanceToml.render(InstanceToml.parse(toml)) }
    val issues = validateDraft(draft)
    val issueMessages = issues.map { stringResource(it.messageRes) }
    val issueMap = issues.mapIndexed { index, issue -> issue.key to issueMessages[index] }.toMap()
    fun errorOf(key: String): String? = issueMap[key]?.takeIf { showErrors }
    val dirty = InstanceToml.render(draft) != initialRender
    fun requestClose() {
        if (dirty) confirmDiscard = true else nav?.popBackStack()
    }
    BackHandler { requestClose() }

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
            IconButton(onClick = { requestClose() }) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.edit_back),
                    tint = TextPrimary,
                )
            }
            Text(
                stringResource(R.string.edit_title, draft.networkName),
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
            )
        }

        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (showErrors && issues.isNotEmpty()) {
                Surface(
                    color = DangerSoft,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            pluralStringResource(R.plurals.edit_error_summary, issues.size, issues.size),
                            style = MaterialTheme.typography.titleMedium,
                            color = Danger,
                        )
                        issues.forEachIndexed { index, _ ->
                            Text("· ${issueMessages[index]}", style = MaterialTheme.typography.bodySmall, color = Danger)
                        }
                    }
                }
            }

            SectionCard(stringResource(R.string.edit_section_basic)) {
                Field(stringResource(R.string.edit_field_name), draft.hostname, required = true, error = errorOf("hostname")) { draft.hostname = it }
                Field(stringResource(R.string.edit_field_network_name), draft.networkName, required = true, error = errorOf("network_name")) { draft.networkName = it }
                Field(
                    stringResource(R.string.edit_field_network_secret),
                    draft.secret,
                    helper = stringResource(R.string.edit_helper_secret_blank),
                    keyboardType = KeyboardType.Password,
                    masked = true,
                ) { draft.secret = it }
            }

            SectionCard(stringResource(R.string.edit_section_virtual_ip)) {
                Pills(
                    options = listOf(
                        stringResource(R.string.edit_dhcp_auto),
                        stringResource(R.string.edit_dhcp_manual),
                    ),
                    selected = if (draft.dhcp) 0 else 1,
                ) { draft.dhcp = it == 0 }
                if (!draft.dhcp) {
                    Field(
                        stringResource(R.string.edit_field_virtual_ip),
                        draft.ipv4,
                        required = true,
                        keyboardType = KeyboardType.Uri,
                        error = errorOf("ipv4"),
                    ) { draft.ipv4 = it }
                }
            }

            SectionCard(stringResource(R.string.edit_section_mode)) {
                Pills(
                    options = listOf(
                        stringResource(R.string.edit_mode_tun),
                        stringResource(R.string.edit_mode_proxy),
                        stringResource(R.string.edit_mode_relay),
                    ),
                    selected = when (draft.kind) {
                        "proxy" -> 1
                        "relay" -> 2
                        else -> 0
                    },
                ) { draft.kind = listOf("tun", "proxy", "relay")[it] }
                when (draft.kind) {
                    "tun" -> Text(
                        stringResource(R.string.edit_mode_tun_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                    "proxy" -> {
                        Text(
                            stringResource(R.string.edit_mode_proxy_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                        Field(
                            stringResource(R.string.edit_field_socks5_port),
                            draft.socks5Port.toString(),
                            numeric = true,
                            error = errorOf("socks5"),
                        ) { draft.socks5Port = it.toIntOrNull() ?: 1080 }
                    }
                    else -> Text(
                        stringResource(R.string.edit_mode_relay_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                }
            }

            SectionCard(stringResource(R.string.edit_section_servers)) {
                MultiField(stringResource(R.string.edit_field_server_addresses), draft.peers.joinToString("\n")) {
                    draft.peers = it.split('\n').map { s -> s.trim() }.filter { s -> s.isNotEmpty() }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { pickingServer = true }, enabled = servers.isNotEmpty()) {
                        Text(
                            if (servers.isEmpty()) {
                                stringResource(R.string.edit_address_book_empty)
                            } else {
                                stringResource(R.string.edit_pick_from_address_book_count, servers.size)
                            },
                            fontSize = 13.sp,
                            color = if (servers.isEmpty()) TextSecondary else Accent,
                        )
                    }
                    Text(
                        stringResource(R.string.edit_hint_add_relay),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                }
                MultiField(stringResource(R.string.edit_field_proxy_cidrs), draft.proxies.joinToString("\n")) {
                    draft.proxies = it.split('\n').map { s -> s.trim() }.filter { s -> s.isNotEmpty() }
                }
            }

            SectionCard(stringResource(R.string.edit_section_listen)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f)) {
                        Field(
                            stringResource(R.string.edit_field_tcp_listen),
                            draft.tcpPort?.toString() ?: "",
                            numeric = true,
                            error = errorOf("tcp"),
                        ) { draft.tcpPort = it.toIntOrNull() }
                    }
                    Column(Modifier.weight(1f)) {
                        Field(
                            stringResource(R.string.edit_field_udp_listen),
                            draft.udpPort?.toString() ?: "",
                            numeric = true,
                            error = errorOf("udp"),
                        ) { draft.udpPort = it.toIntOrNull() }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f)) {
                        Field(
                            stringResource(R.string.edit_field_wireguard),
                            draft.wgPort.toString(),
                            numeric = true,
                            error = errorOf("wg"),
                        ) { draft.wgPort = it.toIntOrNull() ?: 0 }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                        // 记住关闭前的端口（初始取配置里解析出的值），重开时恢复，不会被重置成 11010。
                        var wsLastPort by remember { mutableStateOf(draft.wsPort.takeIf { it > 0 } ?: 11010) }
                        Toggle(stringResource(R.string.edit_toggle_ws_listen), draft.wsPort > 0) { on ->
                            if (on) {
                                draft.wsPort = wsLastPort
                            } else {
                                wsLastPort = draft.wsPort.takeIf { it > 0 } ?: wsLastPort
                                draft.wsPort = 0
                            }
                        }
                    }
                }
                Toggle(stringResource(R.string.edit_toggle_latency_first), draft.flags["latency_first"] == true) { draft.flags["latency_first"] = it }
                Toggle(stringResource(R.string.edit_toggle_private_mode), draft.flags["private_mode"] == true) { draft.flags["private_mode"] = it }
            }

            val advancedStateLabel = stringResource(
                if (advanced) R.string.edit_state_expanded else R.string.edit_state_collapsed,
            )
            AppCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        onClickLabel = stringResource(
                            if (advanced) R.string.edit_action_collapse_advanced else R.string.edit_action_expand_advanced,
                        ),
                        role = Role.Button,
                    ) { advanced = !advanced }
                    .semantics { stateDescription = advancedStateLabel },
            ) {
                Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.edit_more_advanced),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        stringResource(if (advanced) R.string.edit_collapse else R.string.edit_expand),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Accent,
                    )
                }
            }

            AnimatedVisibility(
                visible = advanced,
                enter = expandVertically(
                    animationSpec = tween(Motion.ExpandMs, easing = Motion.Standard),
                    expandFrom = Alignment.Top,
                ) + fadeIn(animationSpec = tween(Motion.ExpandMs, easing = Motion.Standard)),
                exit = shrinkVertically(
                    animationSpec = tween(Motion.CollapseMs, easing = Motion.Exit),
                    shrinkTowards = Alignment.Top,
                ) + fadeOut(animationSpec = tween(Motion.CollapseMs, easing = Motion.Exit)),
            ) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionCard(stringResource(R.string.edit_section_transport)) {
                        Toggle(stringResource(R.string.edit_toggle_enable_encryption), draft.flags["enable_encryption"] == true) { draft.flags["enable_encryption"] = it }
                        Field(
                            stringResource(R.string.edit_field_encryption),
                            draft.encryption,
                            keyboardType = KeyboardType.Ascii,
                        ) { draft.encryption = it }
                        Field(
                            stringResource(R.string.edit_field_default_protocol),
                            draft.defaultProtocol,
                            keyboardType = KeyboardType.Ascii,
                        ) { draft.defaultProtocol = it }
                        TRANSPORT_FLAGS.forEach { f ->
                            Toggle(stringResource(f.labelRes), draft.flags[f.key] == true) { draft.flags[f.key] = it }
                        }
                    }
                    SectionCard(stringResource(R.string.edit_section_p2p)) {
                        P2P_FLAGS.forEach { f ->
                            Toggle(stringResource(f.labelRes), draft.flags[f.key] == true) { draft.flags[f.key] = it }
                        }
                    }
                    SectionCard(stringResource(R.string.edit_section_perf)) {
                        Toggle(stringResource(R.string.edit_toggle_multi_thread), draft.flags["multi_thread"] == true) { draft.flags["multi_thread"] = it }
                        Toggle(stringResource(R.string.edit_toggle_smoltcp), draft.flags["use_smoltcp"] == true) { draft.flags["use_smoltcp"] = it }
                        Toggle(stringResource(R.string.edit_toggle_ipv6), draft.flags["enable_ipv6"] == true) { draft.flags["enable_ipv6"] = it }
                        Field(
                            stringResource(R.string.edit_field_mtu),
                            draft.mtu.toString(),
                            numeric = true,
                            error = errorOf("mtu"),
                        ) { draft.mtu = it.toIntOrNull() ?: 1380 }
                        Field(
                            stringResource(R.string.edit_field_tun_dev_name),
                            draft.devName,
                            helper = stringResource(R.string.edit_helper_random_if_blank),
                            keyboardType = KeyboardType.Ascii,
                        ) { draft.devName = it }
                    }
                    SectionCard(stringResource(R.string.edit_section_network_services)) {
                        Toggle(stringResource(R.string.edit_toggle_exit_node), draft.flags["enable_exit_node"] == true) { draft.flags["enable_exit_node"] = it }
                        Toggle(stringResource(R.string.edit_toggle_system_forward), draft.flags["proxy_forward_by_system"] == true) { draft.flags["proxy_forward_by_system"] = it }
                        Toggle(stringResource(R.string.edit_toggle_magic_dns), draft.flags["accept_dns"] == true) { draft.flags["accept_dns"] = it }
                        Field(
                            stringResource(R.string.edit_field_whitelist),
                            draft.whitelist,
                            helper = stringResource(R.string.edit_helper_whitelist),
                        ) { draft.whitelist = it }
                    }
                    SectionCard(stringResource(R.string.edit_section_security)) {
                        Toggle(stringResource(R.string.edit_toggle_secure_mode), draft.secureMode) { draft.secureMode = it }
                        Field(
                            stringResource(R.string.edit_field_private_key),
                            draft.privateKey,
                            helper = stringResource(R.string.edit_helper_private_key),
                            keyboardType = KeyboardType.Password,
                            masked = true,
                        ) { draft.privateKey = it }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }

        Surface(color = MaterialTheme.colorScheme.surface) {
            Column {
                HorizontalDivider(color = Divider, thickness = 1.dp)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = { requestClose() }) {
                        Text(stringResource(R.string.edit_cancel), color = TextSecondary)
                    }
                    Button(
                        onClick = {
                            if (issues.isNotEmpty()) {
                                showErrors = true
                                // MTU 等错误藏在折叠区：先展开，再把汇总滚回视口。
                                if (issues.any { it.key == "mtu" }) advanced = true
                                scope.launch { scrollState.animateScrollTo(0) }
                                return@Button
                            }
                            nav?.popBackStack()
                            onSave(InstanceToml.render(draft))
                        },
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = OnAccent),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("save_edit"),
                    ) {
                        Text(
                            if (showErrors && issues.isNotEmpty()) {
                                pluralStringResource(R.plurals.edit_fix_count, issues.size, issues.size)
                            } else {
                                stringResource(R.string.edit_save)
                            },
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(stringResource(R.string.edit_discard_title), style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    stringResource(R.string.edit_discard_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDiscard = false
                    nav?.popBackStack()
                }) { Text(stringResource(R.string.edit_discard_confirm), color = Danger) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) {
                    Text(stringResource(R.string.edit_continue_editing), color = TextSecondary)
                }
            },
        )
    }

    if (pickingServer) {
        ServerPickerDialog(
            existing = draft.peers,
            servers = servers,
            serverStatus = serverStatus,
            onDismiss = { pickingServer = false },
            onPick = { picked ->
                pickingServer = false
                draft.peers = (draft.peers + picked).distinct()
            },
        )
    }
}

@Composable
private fun ServerPickerDialog(
    existing: List<String>,
    servers: List<ServerItem>,
    serverStatus: Map<String, ProbeResult>,
    onDismiss: () -> Unit,
    onPick: (List<String>) -> Unit,
) {
    val chosen = remember { mutableStateMapOf<String, Boolean>() }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(stringResource(R.string.edit_pick_from_address_book), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                servers.forEach { srv ->
                    val already = srv.uri in existing
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !already) { chosen[srv.uri] = !(chosen[srv.uri] ?: false) }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = already || (chosen[srv.uri] ?: false),
                            onCheckedChange = { if (!already) chosen[srv.uri] = it },
                            enabled = !already,
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                srv.uri,
                                style = MaterialTheme.typography.bodyMedium,
                                fontFamily = FontFamily.Monospace,
                                color = if (already) TextSecondary else TextPrimary,
                            )
                            if (srv.note.isNotBlank()) {
                                Text(srv.note, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            }
                        }
                        serverStatus[srv.uri]?.let { st ->
                            val (label, color) = when (st) {
                                is ProbeResult.Reachable -> "${st.latencyMs} ms" to OkGreen
                                ProbeResult.Unreachable -> stringResource(R.string.edit_unreachable) to Danger
                                ProbeResult.Unsupported -> stringResource(R.string.edit_unprobeable) to TextSecondary
                            }
                            Text(label, style = MaterialTheme.typography.bodySmall, color = color)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onPick(chosen.filterValues { it }.keys.toList())
            }) { Text(stringResource(R.string.edit_add), color = Accent) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.edit_cancel), color = TextSecondary) }
        },
    )
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            content()
        }
    }
}

@Composable
private fun Pills(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        options.forEachIndexed { i, label ->
            val active = i == selected
            Surface(
                color = if (active) Accent else MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .weight(1f)
                    .selectable(
                        selected = active,
                        role = Role.RadioButton,
                    ) { onSelect(i) },
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (active) OnAccent else TextPrimary,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                )
            }
        }
    }
}

@Composable
private fun Toggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = TextPrimary, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedThumbColor = OnAccent, checkedTrackColor = Accent),
        )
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
                if (required) stringResource(R.string.edit_field_required, label) else label,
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
                            stringResource(R.string.edit_hide_field, label)
                        } else {
                            stringResource(R.string.edit_show_field, label)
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

@Composable
private fun MultiField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label, fontSize = 13.sp) },
        minLines = 2,
        maxLines = 6,
        shape = RoundedCornerShape(16.dp),
        textStyle = TextStyle(fontSize = 13.sp, fontFamily = FontFamily.Monospace),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
        modifier = Modifier.fillMaxWidth(),
    )
}
