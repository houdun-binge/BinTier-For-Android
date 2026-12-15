package dev.bintier.android

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

// ---------------------------------------------------------------- 服务器

@Composable
fun ServersScreen(
    modifier: Modifier,
    servers: List<ServerItem>,
    serverStatus: Map<String, ProbeResult>,
    serverProbing: Set<String>,
    onStartProbe: () -> Unit,
    onStopProbe: () -> Unit,
    onAddServer: (String, String) -> Unit,
    onRemoveServer: (ServerItem) -> Unit,
    onCopyServer: (String) -> Unit,
) {
    var adding by remember { mutableStateOf(false) }

    // 页面处于前台可见时探测（主线程驱动，IO 在 ViewModel 内切换）；
    // 退到后台或离开页面自动停止，不能只靠组合销毁（Activity 停靠时壳层仍保留组合）。
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> onStartProbe()
                Lifecycle.Event.ON_STOP -> onStopProbe()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            onStopProbe()
        }
    }

    PageScaffoldLazy(
        modifier,
        stringResource(R.string.servers_title),
        stringResource(R.string.servers_subtitle),
    ) {
        if (servers.isEmpty()) {
            item {
                CardSurface {
                    Text(
                        stringResource(R.string.servers_empty_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        stringResource(R.string.servers_empty_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                }
            }
        } else {
            items(servers, key = { it.id }) { srv ->
                val status = serverStatus[srv.uri]
                CardSurface(
                    Modifier
                        .pressScale()
                        .clickable(
                            onClickLabel = stringResource(R.string.servers_copy_action, srv.uri),
                            role = Role.Button,
                        ) {
                            onCopyServer(srv.uri)
                        },
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBubble(Icons.Outlined.Dns, Tints.purple)
                        Column(
                            Modifier
                                .padding(start = 14.dp)
                                .weight(1f),
                        ) {
                            Text(
                                srv.uri,
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                            if (srv.note.isNotBlank()) {
                                Text(srv.note, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            when {
                                status != null -> {
                                    val (color, label) = when (status) {
                                        is ProbeResult.Reachable -> OkGreen to "${status.latencyMs} ms"
                                        ProbeResult.Unreachable ->
                                            Danger to stringResource(R.string.servers_unreachable)
                                        ProbeResult.Unsupported ->
                                            TextSecondary to stringResource(R.string.servers_unprobeable)
                                    }
                                    Text(label, style = MaterialTheme.typography.bodySmall, color = color)
                                }
                                srv.uri in serverProbing -> Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(12.dp),
                                        color = TextSecondary,
                                        strokeWidth = 1.5.dp,
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        stringResource(R.string.servers_probing),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary,
                                    )
                                }
                                else -> Text("—", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            }
                        }
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            Icons.Outlined.ContentCopy,
                            contentDescription = null,
                            tint = TextSecondary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        IconButton(
                            onClick = { onRemoveServer(srv) },
                            modifier = Modifier.testTag("server_delete"),
                        ) {
                            Icon(
                                Icons.Outlined.DeleteOutline,
                                contentDescription = stringResource(
                                    R.string.servers_remove,
                                    srv.note.ifBlank { srv.uri },
                                ),
                                tint = TextSecondary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
        item {
            GhostButton(
                stringResource(R.string.servers_add_button),
                Icons.Outlined.Add,
            ) { adding = true }
        }
    }

    if (adding) {
        TwoFieldDialog(
            title = stringResource(R.string.servers_add_dialog_title),
            firstLabel = stringResource(R.string.servers_add_dialog_address),
            secondLabel = stringResource(R.string.servers_add_dialog_note),
            numeric = false,
            onDismiss = { adding = false },
            onConfirm = { uri, note ->
                adding = false
                if (uri.isNotBlank()) onAddServer(uri, note)
            },
        )
    }
}