package dev.bintier.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ScreenShare
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

@Composable
fun RemoteDesktopHostScreen(
    modifier: Modifier,
    state: ScreenShareState,
    lanScope: RemoteLanScope?,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onSetControl: (Boolean) -> Unit,
    onOpenAccessibility: () -> Unit,
    onRefresh: () -> Unit,
    onCopyLink: (String) -> Unit,
) {
    val nav = LocalNavController.current
    Column(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { nav?.popBackStack() }) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.screen_share_back),
                    tint = TextPrimary,
                )
            }
            Text(
                stringResource(R.string.screen_share_title),
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
            )
        }

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 4.dp),
        ) {
            Text(
                stringResource(R.string.screen_share_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
            Spacer(Modifier.height(12.dp))
            CardSurface {
                if (lanScope == null) {
                    Text(
                        stringResource(R.string.screen_share_requires_lan),
                        style = MaterialTheme.typography.bodySmall,
                        color = Warn,
                        modifier = Modifier.testTag("screen_share_requires_lan"),
                    )
                } else {
                    Text(
                        stringResource(R.string.screen_share_lan_ready, lanScope.cidr),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        modifier = Modifier.testTag("screen_share_lan_ready"),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))

            if (state.active) {
                ActiveShareCard(state, onStop)
                state.error?.let {
                    Spacer(Modifier.height(10.dp))
                    ShareErrorCard(it)
                }
                Spacer(Modifier.height(12.dp))
                ShareLinksCard(state, onRefresh, onCopyLink)
                Spacer(Modifier.height(12.dp))
                RemoteControlCard(state, onSetControl, onOpenAccessibility)
            } else {
                StartShareCard()
                state.error?.let {
                    Spacer(Modifier.height(10.dp))
                    ShareErrorCard(it)
                }
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = onStart,
                    enabled = lanScope != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("screen_share_start"),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Accent,
                        contentColor = OnAccent,
                    ),
                ) {
                    Text(stringResource(R.string.screen_share_start))
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.screen_share_start_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }

            Spacer(Modifier.height(12.dp))
            CardSurface {
                Text(
                    stringResource(R.string.screen_share_cleartext_warning),
                    style = MaterialTheme.typography.bodySmall,
                    color = Warn,
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun StartShareCard() {
    CardSurface {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBubble(Icons.AutoMirrored.Outlined.ScreenShare, Tints.green)
            Column(
                Modifier
                    .padding(start = 14.dp)
                    .weight(1f),
            ) {
                Text(
                    stringResource(R.string.screen_share_steps_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
                Text(
                    stringResource(R.string.screen_share_entry_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            stringResource(R.string.screen_share_step_one),
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary,
        )
        Spacer(Modifier.height(7.dp))
        Text(
            stringResource(R.string.screen_share_step_two),
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary,
        )
        Spacer(Modifier.height(7.dp))
        Text(
            stringResource(R.string.screen_share_step_three),
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary,
        )
    }
}

@Composable
private fun ActiveShareCard(state: ScreenShareState, onStop: () -> Unit) {
    CardSurface {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBubble(Icons.AutoMirrored.Outlined.ScreenShare, Tints.green)
            Column(
                Modifier
                    .padding(start = 14.dp)
                    .weight(1f),
            ) {
                Text(
                    stringResource(R.string.screen_share_active_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
                Text(
                    stringResource(R.string.screen_share_viewers, state.viewers),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
            val control = state.controlEnabled
            Surface(
                color = if (control) OkSoft else AccentSoft,
                shape = RoundedCornerShape(50),
            ) {
                Text(
                    stringResource(
                        if (control) {
                            R.string.screen_share_active_control
                        } else {
                            R.string.screen_share_active_readonly
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (control) OkGreen else OnAccentSoft,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Button(
            onClick = onStop,
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .testTag("screen_share_stop"),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = DangerSoft,
                contentColor = Danger,
            ),
        ) {
            Text(stringResource(R.string.screen_share_stop))
        }
    }
}

@Composable
private fun ShareLinksCard(
    state: ScreenShareState,
    onRefresh: () -> Unit,
    onCopyLink: (String) -> Unit,
) {
    val links = state.links()
    CardSurface {
        Text(
            stringResource(R.string.screen_share_address_title),
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(R.string.screen_share_address_hint),
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
        )
        Spacer(Modifier.height(10.dp))
        if (links.isEmpty()) {
            Text(
                stringResource(R.string.screen_share_no_address),
                style = MaterialTheme.typography.bodyMedium,
                color = Warn,
            )
        } else {
            links.forEachIndexed { index, link ->
                if (index > 0) Spacer(Modifier.height(10.dp))
                Column {
                    Text(
                        "${link.address.interfaceName} · ${link.address.ip}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            link.url,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                            ),
                            color = TextPrimary,
                            modifier = Modifier
                                .weight(1f)
                                .background(Track, RoundedCornerShape(8.dp))
                                .padding(horizontal = 9.dp, vertical = 7.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        IconButton(onClick = { onCopyLink(link.url) }) {
                            Icon(
                                Icons.Outlined.ContentCopy,
                                contentDescription = stringResource(R.string.screen_share_copy_link),
                                tint = Accent,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
        TextButton(onClick = onRefresh) {
            Text(stringResource(R.string.screen_share_refresh_addresses), color = Accent)
        }
    }
}

@Composable
private fun RemoteControlCard(
    state: ScreenShareState,
    onSetControl: (Boolean) -> Unit,
    onOpenAccessibility: () -> Unit,
) {
    CardSurface {
        Text(
            stringResource(R.string.screen_share_control_title),
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(R.string.screen_share_control_summary),
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
        )
        Spacer(Modifier.height(14.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.screen_share_accessibility_name),
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextPrimary,
                )
                Text(
                    stringResource(
                        if (state.accessibilityEnabled) {
                            R.string.screen_share_accessibility_on
                        } else {
                            R.string.screen_share_accessibility_off
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (state.accessibilityEnabled) OkGreen else TextSecondary,
                )
            }
            TextButton(onClick = onOpenAccessibility) {
                Text(
                    stringResource(
                        if (state.accessibilityEnabled) {
                            R.string.screen_share_accessibility_manage
                        } else {
                            R.string.screen_share_accessibility_action
                        },
                    ),
                    color = Accent,
                )
            }
        }

        if (!state.accessibilityEnabled) {
            Text(
                stringResource(R.string.screen_share_accessibility_required),
                style = MaterialTheme.typography.bodySmall,
                color = Warn,
            )
            Spacer(Modifier.height(8.dp))
        }

        Row(
            Modifier
                .fillMaxWidth()
                .alpha(if (state.accessibilityEnabled) 1f else 0.55f)
                .toggleable(
                    value = state.controlEnabled,
                    enabled = state.accessibilityEnabled,
                    role = Role.Switch,
                ) { checked -> onSetControl(checked) }
                .testTag("screen_share_control_switch"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.screen_share_control_switch),
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextPrimary,
                )
                Text(
                    stringResource(R.string.screen_share_control_switch_summary),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
            Spacer(Modifier.width(12.dp))
            Switch(
                checked = state.controlEnabled,
                onCheckedChange = null,
                enabled = state.accessibilityEnabled,
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            stringResource(R.string.screen_share_control_warning),
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
        )
    }
}

@Composable
private fun ShareErrorCard(error: ScreenShareError) {
    val message = when (error) {
        ScreenShareError.NotConnected -> R.string.screen_share_error_not_connected
        ScreenShareError.ProjectionDenied -> R.string.screen_share_error_denied
        ScreenShareError.PortUnavailable -> R.string.screen_share_error_port
        ScreenShareError.CaptureFailed -> R.string.screen_share_error_capture
        ScreenShareError.ServiceStartFailed -> R.string.screen_share_error_start
    }
    CardSurface {
        Text(
            stringResource(message),
            style = MaterialTheme.typography.bodyMedium,
            color = Danger,
            modifier = Modifier.testTag("screen_share_error"),
        )
    }
}
