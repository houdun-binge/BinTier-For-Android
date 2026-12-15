package dev.bintier.android

import android.content.ClipboardManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ---------------------------------------------------------------- 网络

@Composable
fun NetworksScreen(
    modifier: Modifier,
    networks: List<Net>,
    selectedId: String?,
    members: List<MemberItem>,
    onImport: (String) -> Unit,
    onSelect: (String) -> Unit,
    onShare: (String) -> Unit,
    onRemove: (String) -> Unit,
    onScan: () -> Unit,
    onAddMember: (String, String) -> Unit,
    onRemoveMember: (String) -> Unit,
) {
    var importing by remember { mutableStateOf(false) }
    var pendingRemove by remember { mutableStateOf<Net?>(null) }
    var addingMember by remember { mutableStateOf(false) }
    var pendingRemoveMember by remember { mutableStateOf<MemberItem?>(null) }
    var membersOpen by remember { mutableStateOf(false) }
    val nav = LocalNavController.current

    PageScaffoldLazy(
        modifier,
        stringResource(R.string.networks_title),
        stringResource(R.string.networks_subtitle),
    ) {
        item { SectionLabel(stringResource(R.string.networks_my_networks)) }

        items(networks, key = { it.id }) { net ->
            val tint = Tints.of(net.name)
            val isCurrent = net.id == selectedId
            CardSurface(
                Modifier
                    .pressScale()
                    .selectable(
                        selected = isCurrent,
                        role = Role.RadioButton,
                        onClick = { onSelect(net.id) },
                    )
                    .testTag("network_card"),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBubble(net.name.take(1).uppercase(), tint)
                    Column(
                        Modifier
                            .padding(start = 14.dp)
                            .weight(1f),
                    ) {
                        Text(net.name, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text(
                            if (isCurrent) {
                                stringResource(R.string.networks_current)
                            } else {
                                stringResource(R.string.networks_tap_to_switch)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isCurrent) OkGreen else TextSecondary,
                        )
                    }
                    if (isCurrent) {
                        Icon(
                            Icons.Filled.Check,
                            contentDescription = null,
                            tint = OkGreen,
                            modifier = Modifier.size(20.dp),
                        )
                    } else {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = TextSecondary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = {
                        nav?.navigatePage(EditRoute(net.id))
                    }) { Text(stringResource(R.string.networks_edit), color = Accent, fontSize = 13.sp) }
                    TextButton(onClick = { onShare(net.id) }) {
                        Text(stringResource(R.string.networks_share), color = Accent, fontSize = 13.sp)
                    }
                    TextButton(onClick = { pendingRemove = net }) {
                        Text(stringResource(R.string.networks_remove), color = TextSecondary, fontSize = 13.sp)
                    }
                }
            }
        }

        item {
            Column {
                Button(
                    onClick = { importing = true },
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = OnAccent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("import_network"),
                ) {
                    Icon(
                        Icons.Outlined.ContentPaste,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.networks_import), style = MaterialTheme.typography.labelLarge)
                }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { onScan() },
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, TextSecondary),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Accent),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                ) {
                    Icon(
                        Icons.Outlined.QrCodeScanner,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.networks_scan_join), style = MaterialTheme.typography.labelLarge)
                }
                Spacer(Modifier.height(10.dp))
                TextButton(
                    onClick = { nav?.navigatePage(NewNetworkRoute) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Icon(
                        Icons.Outlined.Add,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.networks_new), color = Accent, style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        item {
            Column(Modifier.padding(top = 14.dp)) {
                SectionLabel(stringResource(R.string.networks_members))
            }
        }

        item {
            CardSurface {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(
                            onClickLabel = if (membersOpen) {
                                stringResource(R.string.networks_collapse_members)
                            } else {
                                stringResource(R.string.networks_expand_members)
                            },
                            role = Role.Button,
                        ) { membersOpen = !membersOpen },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (members.isEmpty()) {
                                stringResource(R.string.networks_no_members)
                            } else {
                                pluralStringResource(R.plurals.networks_member_count, members.size, members.size)
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                        )
                        Text(
                            stringResource(R.string.networks_members_local_only),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                    Text(
                        if (membersOpen) {
                            stringResource(R.string.networks_collapse)
                        } else {
                            stringResource(R.string.networks_expand)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = Accent,
                    )
                }
                AnimatedVisibility(
                    visible = membersOpen,
                    enter = expandVertically(
                        animationSpec = tween(Motion.ExpandMs, easing = Motion.Standard),
                        expandFrom = Alignment.Top,
                    ) + fadeIn(animationSpec = tween(Motion.ExpandMs, easing = Motion.Standard)),
                    exit = shrinkVertically(
                        animationSpec = tween(Motion.CollapseMs, easing = Motion.Exit),
                        shrinkTowards = Alignment.Top,
                    ) + fadeOut(animationSpec = tween(Motion.CollapseMs, easing = Motion.Exit)),
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        if (members.isEmpty()) {
                            Text(
                                stringResource(R.string.networks_access_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                modifier = Modifier.padding(top = 10.dp),
                            )
                        } else {
                            members.forEachIndexed { index, m ->
                                if (index == 0) {
                                    Spacer(Modifier.height(8.dp))
                                } else {
                                    HorizontalDivider(color = Divider)
                                }
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 56.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    IconBubble(m.name.take(1).uppercase(), Tints.of(m.name), 40)
                                    Column(
                                        Modifier
                                            .padding(start = 12.dp)
                                            .weight(1f),
                                    ) {
                                        Text(m.name, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                        if (m.role.isNotBlank()) {
                                            Text(
                                                stringResource(R.string.networks_member_role_note, memberRoleLabel(m.role)),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = TextSecondary,
                                            )
                                        }
                                    }
                                    IconButton(onClick = { pendingRemoveMember = m }) {
                                        Icon(
                                            Icons.Outlined.DeleteOutline,
                                            contentDescription = stringResource(R.string.networks_remove_member_cd, m.name),
                                            tint = TextSecondary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            GhostButton(stringResource(R.string.networks_add_member), Icons.Outlined.PersonAdd) {
                addingMember = true
            }
        }
    }

    if (pendingRemoveMember != null) {
        val m = pendingRemoveMember!!
        MemberRemoveDialog(
            name = m.name,
            onDismiss = { pendingRemoveMember = null },
            onConfirm = {
                pendingRemoveMember = null
                onRemoveMember(m.id)
            },
        )
    }

    if (addingMember) {
        MemberDialog(
            onDismiss = { addingMember = false },
            onConfirm = { name, role ->
                addingMember = false
                if (name.isNotBlank()) onAddMember(name, role)
            },
        )
    }

    if (importing) {
        ImportDialog(
            onDismiss = { importing = false },
            onConfirm = {
                importing = false
                onImport(it)
            },
        )
    }

    pendingRemove?.let { net ->
        AlertDialog(
            onDismissRequest = { pendingRemove = null },
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(stringResource(R.string.networks_remove_net_title), style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    stringResource(R.string.networks_remove_net_body, net.name),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingRemove = null
                    onRemove(net.id)
                }) { Text(stringResource(R.string.networks_remove), color = Danger) }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemove = null }) {
                    Text(stringResource(R.string.networks_cancel), color = TextSecondary)
                }
            },
        )
    }
}

@Composable
private fun ImportDialog(onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    val ctx = LocalContext.current
    val toml = remember(text) { Invite.toToml(text) }
    val parsedName = remember(toml) { toml?.let { Invite.networkNameOf(it) } }
    val name = parsedName.orEmpty()
    val valid = toml != null && parsedName != null
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(stringResource(R.string.networks_import), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    stringResource(R.string.networks_import_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(stringResource(R.string.networks_invite_label)) },
                    minLines = 3,
                    maxLines = 6,
                    isError = text.isNotBlank() && !valid,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        autoCorrectEnabled = false,
                    ),
                    supportingText = {
                        if (text.isNotBlank() && !valid) {
                            Text(stringResource(R.string.networks_invalid_invite), color = Danger)
                        } else if (valid) {
                            Text(stringResource(R.string.networks_network_name, name))
                        }
                    },
                    shape = RoundedCornerShape(16.dp),
                    textStyle = TextStyle(fontSize = 12.sp, fontFamily = FontFamily.Monospace),
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(onClick = {
                    val clip = ctx.getSystemService(ClipboardManager::class.java)?.primaryClip
                    val value = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()
                    if (!value.isNullOrBlank()) text = value
                }) {
                    Icon(
                        Icons.Outlined.ContentPaste,
                        contentDescription = null,
                        tint = Accent,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.networks_paste_clipboard), color = Accent, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text) }, enabled = valid) {
                Text(stringResource(R.string.networks_import_action), color = if (valid) Accent else TextSecondary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.networks_cancel), color = TextSecondary)
            }
        },
    )
}

private val memberRoleOptions = listOf("负责人", "家人", "同事", "访客")

@Composable
private fun memberRoleLabel(role: String): String = when (role) {
    "管理员", "负责人" -> stringResource(R.string.networks_role_owner)
    "家人" -> stringResource(R.string.networks_role_family)
    "同事" -> stringResource(R.string.networks_role_colleague)
    "访客" -> stringResource(R.string.networks_role_guest)
    else -> role
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MemberDialog(onDismiss: () -> Unit, onConfirm: (String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var role by remember { mutableStateOf("家人") }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(stringResource(R.string.networks_add_member), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                Text(
                    stringResource(R.string.networks_add_member_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.networks_name_label)) },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    stringResource(R.string.networks_role_label),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    memberRoleOptions.forEach { r ->
                        val active = role == r
                        Surface(
                            color = if (active) Accent else MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.selectable(
                                selected = active,
                                role = Role.RadioButton,
                            ) { role = r },
                        ) {
                            Text(
                                memberRoleLabel(r),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (active) OnAccent else TextPrimary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name.trim(), role) }) {
                Text(stringResource(R.string.networks_save), color = Accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.networks_cancel), color = TextSecondary)
            }
        },
    )
}

@Composable
private fun MemberRemoveDialog(name: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(stringResource(R.string.networks_remove_member_title), style = MaterialTheme.typography.titleLarge) },
        text = {
            Text(
                stringResource(R.string.networks_remove_member_body, name),
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.networks_remove), color = Danger)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.networks_cancel), color = TextSecondary)
            }
        },
    )
}