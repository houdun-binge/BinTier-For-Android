package dev.bintier.android

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.FolderShared
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

// ---------------------------------------------------------------- 服务

@Composable
fun ServicesScreen(
    modifier: Modifier,
    services: List<ServiceItem>,
    serviceStatus: Map<String, Boolean>,
    onOpenRemoteDesktop: () -> Unit,
    onOpenService: (ServiceItem) -> Unit,
    onAddService: (String, String, String) -> Unit,
    onRemoveService: (String) -> Unit,
) {
    var adding by remember { mutableStateOf(false) }
    var pendingRemove by remember { mutableStateOf<ServiceItem?>(null) }

    PageScaffoldLazy(
        modifier,
        stringResource(R.string.services_title),
        stringResource(R.string.services_subtitle),
    ) {
        item {
            CardSurface(
                Modifier
                    .pressScale()
                    .clickable(
                        onClickLabel = stringResource(R.string.remote_desktop_entry_action),
                        role = Role.Button,
                        onClick = onOpenRemoteDesktop,
                    )
                    .testTag("remote_desktop_entry"),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBubble(Icons.Outlined.DesktopWindows, Tints.blue)
                    Column(
                        Modifier
                            .padding(start = 14.dp)
                            .weight(1f),
                    ) {
                        Text(
                            stringResource(R.string.remote_desktop_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                        )
                        Text(
                            stringResource(R.string.remote_desktop_entry_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        if (services.isEmpty()) {
            item {
                CardSurface {
                    Text(
                        stringResource(R.string.services_empty_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        stringResource(R.string.services_empty_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                }
            }
        } else {
            items(services, key = { it.id }) { s ->
                CardSurface(
                    Modifier
                        .pressScale()
                        .clickable(
                            onClickLabel = stringResource(R.string.services_open_action, s.name),
                            role = Role.Button,
                        ) { onOpenService(s) }
                        .testTag("service_row"),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBubble(typeIcon(s), Tints.of(s.name))
                        Column(
                            Modifier
                                .padding(start = 14.dp)
                                .weight(1f),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(s.name, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    typeLabel(s),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                )
                            }
                            Text(s.url, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        }
                        StatusDot(serviceStatus[s.id])
                        Spacer(Modifier.width(8.dp))
                        IconButton(onClick = { pendingRemove = s }) {
                            Icon(
                                Icons.Outlined.DeleteOutline,
                                contentDescription = stringResource(R.string.services_remove_content_desc, s.name),
                                tint = TextSecondary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = TextSecondary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
        item { GhostButton(stringResource(R.string.services_add), Icons.Outlined.Add) { adding = true } }
    }

    pendingRemove?.let { s ->
        AlertDialog(
            onDismissRequest = { pendingRemove = null },
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text(stringResource(R.string.services_remove_title), style = MaterialTheme.typography.titleLarge)
            },
            text = {
                Text(
                    stringResource(R.string.services_remove_message, s.name),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingRemove = null
                    onRemoveService(s.id)
                }) { Text(stringResource(R.string.services_remove_confirm), color = Danger) }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemove = null }) {
                    Text(stringResource(R.string.services_cancel), color = TextSecondary)
                }
            },
        )
    }

    if (adding) {
        ServiceDialog(
            onDismiss = { adding = false },
            onConfirm = { name, url, type ->
                adding = false
                if (name.isNotBlank() && url.isNotBlank()) onAddService(name, url, type)
            },
        )
    }
}

@Composable
private fun typeLabel(s: ServiceItem): String = when (s.type) {
    "rdp" -> stringResource(R.string.services_type_rdp)
    "ssh" -> "SSH"
    "smb" -> stringResource(R.string.services_type_smb)
    "http" -> stringResource(R.string.services_type_http)
    "https" -> stringResource(R.string.services_type_https)
    else -> when {
        s.url.startsWith("https") -> stringResource(R.string.services_type_https)
        s.url.startsWith("rdp") -> stringResource(R.string.services_type_rdp)
        s.url.startsWith("ssh") -> "SSH"
        s.url.startsWith("smb") -> stringResource(R.string.services_type_smb)
        else -> stringResource(R.string.services_type_http)
    }
}

private fun typeIcon(s: ServiceItem): ImageVector = when (s.type) {
    "rdp" -> Icons.Outlined.DesktopWindows
    "ssh" -> Icons.Outlined.Terminal
    "smb" -> Icons.Outlined.FolderShared
    "http", "https" -> Icons.Outlined.Language
    else -> when {
        s.url.startsWith("https") -> Icons.Outlined.Language
        s.url.startsWith("rdp") -> Icons.Outlined.DesktopWindows
        s.url.startsWith("ssh") -> Icons.Outlined.Terminal
        s.url.startsWith("smb") -> Icons.Outlined.FolderShared
        else -> Icons.Outlined.Language
    }
}

@Composable
private fun StatusDot(online: Boolean?) {
    val (color, label) = when (online) {
        true -> OkGreen to stringResource(R.string.services_status_online)
        false -> Danger to stringResource(R.string.services_status_offline)
        null -> TextSecondary to stringResource(R.string.services_status_unknown)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color),
        )
        Spacer(Modifier.width(5.dp))
        Text(label, style = MaterialTheme.typography.bodySmall, color = color)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ServiceDialog(onDismiss: () -> Unit, onConfirm: (String, String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("auto") }
    val options = listOf(
        "auto" to stringResource(R.string.services_type_auto),
        "http" to stringResource(R.string.services_type_http),
        "rdp" to stringResource(R.string.services_type_rdp),
        "ssh" to "SSH",
        "smb" to stringResource(R.string.services_type_smb),
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(stringResource(R.string.services_add), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.services_name_label)) },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(stringResource(R.string.services_url_label)) },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    stringResource(R.string.services_type_label),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    options.forEach { (value, label) ->
                        val active = type == value
                        Surface(
                            color = if (active) Accent else MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.selectable(
                                selected = active,
                                role = Role.RadioButton,
                            ) { type = value },
                        ) {
                            Text(
                                label,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (active) OnAccent else TextPrimary,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name.trim(), url.trim(), type) }) {
                Text(stringResource(R.string.services_save), color = Accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.services_cancel), color = TextSecondary)
            }
        },
    )
}
