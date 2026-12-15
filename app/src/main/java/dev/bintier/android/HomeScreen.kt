package dev.bintier.android

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Locale

// ---------------------------------------------------------------- 首页

/** 连接状态文案：失败时整行用危险色，AnimatedContent 以整行作为切换目标。 */
private data class StatusLine(val text: String, val failed: Boolean)

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun HomeScreen(
    modifier: Modifier,
    connection: ConnectionUiState,
    hasConfig: Boolean,
    networkName: String,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onOpenLogs: () -> Unit,
    onGoNetworks: () -> Unit,
    sharedScope: SharedTransitionScope? = null,
    animatedScope: AnimatedVisibilityScope? = null,
) {
    val state = connection.state
    val connected = state == ConnState.Connected
    val connecting = state == ConnState.Connecting
    val failed = state == ConnState.Failed
    val nav = LocalNavController.current
    val avatarModifier = if (sharedScope != null && animatedScope != null) {
        with(sharedScope) {
            Modifier.sharedElement(
                rememberSharedContentState(key = "network_avatar"),
                animatedVisibilityScope = animatedScope,
            )
        }
    } else {
        Modifier
    }

    PageScaffold(modifier, "BinTier", stringResource(R.string.home_subtitle)) {
        if (!hasConfig) {
            CardSurface {
                Text(stringResource(R.string.home_no_network_title), style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.home_no_network_body), style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = onGoNetworks,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = OnAccent),
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                ) { Text(stringResource(R.string.home_import), style = MaterialTheme.typography.labelLarge) }
            }
            return@PageScaffold
        }

        CardSurface(
            if (connected) {
                Modifier.clickable(onClickLabel = stringResource(R.string.home_view_details), role = Role.Button) {
                    nav?.navigatePage(DetailRoute)
                }
            } else {
                Modifier
            },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBubble(
                    networkName.take(1).uppercase().ifEmpty { "B" },
                    Tints.of(networkName),
                    46,
                    modifier = avatarModifier,
                )
                Column(
                    Modifier
                        .padding(start = 14.dp)
                        .weight(1f),
                ) {
                    Text(networkName, style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                    val line = StatusLine(
                        text = when (state) {
                            ConnState.Connected -> connection.detail
                            ConnState.Connecting -> connection.detail.ifBlank { stringResource(R.string.home_connecting_ellipsis) }
                            ConnState.Failed -> connection.detail.ifBlank { stringResource(R.string.home_connect_failed) }
                            ConnState.Idle -> stringResource(R.string.home_idle_hint)
                        },
                        failed = failed,
                    )
                    AnimatedContent(
                        targetState = line,
                        transitionSpec = {
                            fadeIn(animationSpec = tween(Motion.FeedbackMs, easing = Motion.Standard)) togetherWith
                                fadeOut(animationSpec = tween(Motion.FeedbackMs / 2, easing = Motion.Exit))
                        },
                        modifier = Modifier.clearAndSetSemantics {
                            liveRegion = LiveRegionMode.Polite
                            contentDescription = line.text
                        },
                        label = "connStatus",
                    ) { current ->
                        Text(
                            current.text,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (current.failed) Danger else TextSecondary,
                        )
                    }
                }
                StatusChip(state)
                if (connected) {
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            if (connected) {
                val deviceCount = connection.nodes.count { !it.isServer && !it.isSelf }
                val relayCount = connection.nodes.count { it.isServer }
                Spacer(Modifier.height(18.dp))
                Text(
                    stringResource(
                        R.string.home_devices_relays_separator,
                        pluralStringResource(R.plurals.home_device_count, deviceCount, deviceCount),
                        pluralStringResource(R.plurals.home_relay_count, relayCount, relayCount),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    Metric(stringResource(R.string.home_metric_down), rate(connection.rxRate))
                    Metric(stringResource(R.string.home_metric_up), rate(connection.txRate))
                }
            }

            if (failed) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onOpenLogs) {
                        Text(stringResource(R.string.home_view_logs), color = Accent, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
            if (connecting) {
                Button(
                    onClick = {},
                    enabled = false,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        disabledContainerColor = AccentSoft,
                        disabledContentColor = OnAccentSoft,
                    ),
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = OnAccentSoft,
                        strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.home_connecting), style = MaterialTheme.typography.labelLarge)
                }
                TextButton(
                    onClick = onDisconnect,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.home_cancel_connect), color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
                }
            } else {
                Button(
                    onClick = if (connected) onDisconnect else onConnect,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (connected) MaterialTheme.colorScheme.surfaceVariant else Accent,
                        contentColor = if (connected) TextPrimary else OnAccent,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("connect"),
                ) {
                    Text(
                        when {
                            connected -> stringResource(R.string.home_disconnect)
                            failed -> stringResource(R.string.home_retry)
                            else -> stringResource(R.string.home_connect)
                        },
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

@Composable
private fun Metric(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        Spacer(Modifier.height(2.dp))
        Text(value, style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontFamily = FontFamily.Monospace)
    }
}

@Composable
private fun StatusChip(state: ConnState) {
    val (bg, fg, text) = when (state) {
        ConnState.Connected -> Triple(OkSoft, OkGreen, stringResource(R.string.home_status_connected))
        ConnState.Connecting -> Triple(AccentSoft, OnAccentSoft, stringResource(R.string.home_status_connecting))
        ConnState.Failed -> Triple(DangerSoft, Danger, stringResource(R.string.home_status_failed))
        ConnState.Idle -> Triple(Track, TextSecondary, stringResource(R.string.home_status_idle))
    }
    val bgColor by animateColorAsState(
        targetValue = bg,
        animationSpec = tween(Motion.FeedbackMs, easing = Motion.Standard),
        label = "statusChipBg",
    )
    val fgColor by animateColorAsState(
        targetValue = fg,
        animationSpec = tween(Motion.FeedbackMs, easing = Motion.Standard),
        label = "statusChipFg",
    )
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(bgColor)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        // 只对文案做交叉淡入淡出，整块 chip 不缩放。
        AnimatedContent(
            targetState = text,
            transitionSpec = {
                fadeIn(animationSpec = tween(Motion.FeedbackMs, easing = Motion.Standard)) togetherWith
                    fadeOut(animationSpec = tween(Motion.FeedbackMs / 2, easing = Motion.Exit))
            },
            label = "statusChipText",
        ) { current ->
            Text(current, style = MaterialTheme.typography.bodySmall, color = fgColor, fontWeight = FontWeight.Medium)
        }
    }
}

private fun rate(bps: Long): String = when {
    bps >= 1024 * 1024 -> String.format(Locale.US, "%.1f MB/s", bps / 1024.0 / 1024.0)
    bps >= 1024 -> String.format(Locale.US, "%.1f KB/s", bps / 1024.0)
    else -> "$bps B/s"
}