package dev.bintier.android

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

/** 连接详情：流量曲线、节点列表、事件流。 */
@Composable
@OptIn(ExperimentalSharedTransitionApi::class)
fun DetailScreen(
    modifier: Modifier,
    networkName: String,
    connection: ConnectionUiState,
    sharedScope: SharedTransitionScope? = null,
    animatedScope: AnimatedVisibilityScope? = null,
) {
    val nav = LocalNavController.current
    val fallbackTitle = stringResource(R.string.detail_connection_fallback_title)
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
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.detail_back), tint = TextPrimary)
            }
            IconBubble(
                networkName.take(1).uppercase().ifEmpty { "B" },
                Tints.of(networkName),
                32,
                modifier = avatarModifier,
            )
            Spacer(Modifier.width(10.dp))
            Text(
                networkName.ifEmpty { fallbackTitle },
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
                modifier = Modifier.weight(1f),
            )
            Text(
                connection.detail,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
            )
        }

        // 大屏两栏：左流量 + 事件，右设备 + 服务器；两栏各自滚动，窄屏保持单栏顺序。
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val twoPane = maxWidth >= WindowLayout.expandedMinWidth
            if (twoPane) {
                Row(Modifier.fillMaxSize()) {
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                            .padding(
                                start = LocalPageHorizontalPadding.current,
                                end = 8.dp,
                            ),
                    ) {
                        TrafficCard(connection)
                        Spacer(Modifier.height(20.dp))
                        EventsSection(connection.events)
                        Spacer(Modifier.height(28.dp))
                    }
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                            .padding(
                                start = 8.dp,
                                end = LocalPageHorizontalPadding.current,
                            ),
                    ) {
                        DevicesSection(connection.nodes)
                        Spacer(Modifier.height(8.dp))
                        ServersSection(connection.nodes)
                        Spacer(Modifier.height(28.dp))
                    }
                }
            } else {
                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp),
                ) {
                    TrafficCard(connection)

                    Spacer(Modifier.height(20.dp))
                    DevicesSection(connection.nodes)

                    Spacer(Modifier.height(8.dp))
                    ServersSection(connection.nodes)

                    Spacer(Modifier.height(14.dp))
                    EventsSection(connection.events)

                    Spacer(Modifier.height(28.dp))
                }
            }
        }
    }
}

@Composable
private fun DevicesSection(nodes: List<NodeRow>) {
    val devices = nodes.filter { !it.isServer }
    Text(stringResource(R.string.detail_devices_title, devices.count { !it.isSelf }), style = MaterialTheme.typography.titleMedium, color = TextSecondary, modifier = Modifier.padding(start = 4.dp, bottom = 10.dp))
    if (devices.isEmpty()) {
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                stringResource(R.string.detail_devices_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                modifier = Modifier.padding(18.dp),
            )
        }
    } else {
        devices.forEach { n -> NodeCard(n); Spacer(Modifier.height(10.dp)) }
    }
}

@Composable
private fun ServersSection(nodes: List<NodeRow>) {
    val servers = nodes.filter { it.isServer }
    Text(stringResource(R.string.detail_servers_title, servers.size), style = MaterialTheme.typography.titleMedium, color = TextSecondary, modifier = Modifier.padding(start = 4.dp, bottom = 10.dp))
    if (servers.isEmpty()) {
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                stringResource(R.string.detail_servers_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                modifier = Modifier.padding(18.dp),
            )
        }
    } else {
        servers.forEach { n -> NodeCard(n); Spacer(Modifier.height(10.dp)) }
    }
}

@Composable
private fun EventsSection(events: List<String>) {
    Text(stringResource(R.string.detail_events_title), style = MaterialTheme.typography.titleMedium, color = TextSecondary, modifier = Modifier.padding(start = 4.dp, bottom = 10.dp))
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            if (events.isEmpty()) {
                Text(stringResource(R.string.detail_events_empty), style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            } else {
                events.forEach { e ->
                    Text(
                        e,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = TextSecondary,
                        modifier = Modifier.padding(vertical = 3.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun NodeCard(n: NodeRow) {
    AppCard(shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (n.isServer) Tints.purple.first else Tints.of(n.name).first)
                    .clearAndSetSemantics {},
                contentAlignment = Alignment.Center,
            ) {
                if (n.isServer) {
                    Icon(
                        Icons.Outlined.Dns,
                        contentDescription = null,
                        tint = Tints.purple.second,
                        modifier = Modifier.size(20.dp),
                    )
                } else {
                    Text(
                        n.name.take(1).uppercase(),
                        color = Tints.of(n.name).second,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            Column(
                Modifier
                    .weight(1f)
                    .padding(start = 12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(n.name, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    if (n.isSelf) {
                        Spacer(Modifier.size(6.dp))
                        Text(stringResource(R.string.detail_badge_self), style = MaterialTheme.typography.bodySmall, color = OkGreen)
                    }
                    if (n.isServer) {
                        Spacer(Modifier.size(6.dp))
                        Text(stringResource(R.string.detail_badge_relay), style = MaterialTheme.typography.bodySmall, color = Tints.purple.second)
                    }
                }
                Text(
                    listOfNotNull(
                        n.ip.takeIf { it != "—" },
                        n.tunnel.uppercase().takeIf { it.isNotEmpty() },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    if (n.latencyMs > 0) "${n.latencyMs} ms" else "—",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    fontFamily = FontFamily.Monospace,
                )
                if (n.lossRate > 0f) {
                    Text(
                        String.format(Locale.US, stringResource(R.string.detail_packet_loss), n.lossRate * 100),
                        style = MaterialTheme.typography.bodySmall,
                        color = Danger,
                    )
                }
            }
        }
    }
}

/** 一屏只取一次历史快照，标题、图例、曲线、时间轴、峰值共享同一份数据。 */
@Composable
private fun TrafficCard(connection: ConnectionUiState) {
    val rx = connection.rxHistory
    val tx = connection.txHistory
    val rxRate = connection.rxRate
    val txRate = connection.txRate
    val stats = trafficStats(rx, tx)

    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.detail_traffic_title), style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Spacer(Modifier.weight(1f))
                Text(
                    stringResource(
                        R.string.detail_traffic_peaks,
                        fmtRate(stats.rxPeak),
                        fmtRate(stats.txPeak),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                LegendItem(OkGreen, Icons.Outlined.ArrowDownward, stringResource(R.string.detail_legend_download), fmtRate(rxRate))
                LegendItem(Accent, Icons.Outlined.ArrowUpward, stringResource(R.string.detail_legend_upload), fmtRate(txRate))
            }
            Spacer(Modifier.height(12.dp))
            TrafficChart(rx, tx, stats, rxRate, txRate)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(historyStartLabel(rx.size), style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                Spacer(Modifier.weight(1f))
                Text(stringResource(R.string.detail_traffic_now), style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
            Spacer(Modifier.height(2.dp))
            Text(stringResource(R.string.detail_traffic_sampling_note), style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
    }
}

@Composable
private fun LegendItem(color: Color, icon: ImageVector, label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        Spacer(Modifier.width(6.dp))
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            color = color,
            fontFamily = FontFamily.Monospace,
        )
    }
}

@Composable
private fun TrafficChart(
    rx: List<Long>,
    tx: List<Long>,
    stats: TrafficStats,
    rxRate: Long,
    txRate: Long,
) {
    // Canvas 的绘制 lambda 不是组合上下文，色值要先取出来。
    val grid = Divider.copy(alpha = 0.60f)
    val surface = MaterialTheme.colorScheme.surface
    val rxColor = OkGreen
    val txColor = Accent
    val description = stringResource(
        R.string.detail_chart_description,
        historyStartLabel(rx.size),
        fmtRate(rxRate),
        fmtRate(txRate),
        fmtRate(stats.peak),
    )

    Canvas(
        Modifier
            .fillMaxWidth()
            .height(120.dp)
            .semantics { contentDescription = description },
    ) {
        val pad = 6.dp.toPx()
        val innerW = (size.width - pad * 2).coerceAtLeast(1f)
        val innerH = (size.height - pad * 2).coerceAtLeast(1f)
        val peak = stats.peak.coerceAtLeast(1L)

        // 网格：5 条横线。
        repeat(5) { i ->
            val y = pad + innerH * i / 4f
            drawLine(grid, Offset(pad, y), Offset(size.width - pad, y), strokeWidth = 1.dp.toPx())
        }

        fun drawSeries(data: List<Long>, color: Color, dashed: Boolean) {
            if (data.size < 2) return
            val path = Path()
            data.forEachIndexed { i, v ->
                val x = pad + innerW * i / (data.size - 1).toFloat()
                val y = pad + innerH - (v.toFloat() / peak) * innerH
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(
                path,
                color,
                style = Stroke(
                    width = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                    // 上传用虚线：色觉障碍或灰度下仍能和下载区分。
                    pathEffect = if (dashed) {
                        PathEffect.dashPathEffect(floatArrayOf(10.dp.toPx(), 8.dp.toPx()))
                    } else {
                        null
                    },
                ),
            )
        }

        drawSeries(tx, txColor, dashed = true)
        drawSeries(rx, rxColor, dashed = false)

        // 峰值处：先铺一圈底色光环，再点一个彩色圆点。
        val peakSeries = if (stats.peakOnRx) rx else tx
        if (stats.peak > 0L && stats.peakIndex >= 0 && peakSeries.size >= 2) {
            val x = pad + innerW * stats.peakIndex / (peakSeries.size - 1).toFloat()
            val y = pad + innerH - (stats.peak.toFloat() / peak) * innerH
            val center = Offset(x, y)
            drawCircle(surface, radius = 4.5.dp.toPx(), center = center)
            drawCircle(if (stats.peakOnRx) rxColor else txColor, radius = 2.5.dp.toPx(), center = center)
        }
    }
}

private const val RATE_HISTORY_CAPACITY = 90
private const val RATE_SAMPLE_SECONDS = 2

private data class TrafficStats(
    val rxPeak: Long,
    val txPeak: Long,
    val peak: Long,
    val peakOnRx: Boolean,
    val peakIndex: Int,
)

private fun trafficStats(rx: List<Long>, tx: List<Long>): TrafficStats {
    val rxPeak = rx.maxOrNull() ?: 0L
    val txPeak = tx.maxOrNull() ?: 0L
    // 峰值并列时取下载曲线。
    val peakOnRx = rxPeak >= txPeak
    val peak = if (peakOnRx) rxPeak else txPeak
    val peakIndex = if (peak > 0L) (if (peakOnRx) rx else tx).indexOf(peak) else -1
    return TrafficStats(rxPeak, txPeak, peak, peakOnRx, peakIndex)
}

@Composable
private fun historyStartLabel(count: Int): String {
    val samples = count.coerceAtMost(RATE_HISTORY_CAPACITY)
    return when {
        samples < 2 -> "—"
        samples * RATE_SAMPLE_SECONDS >= 60 -> stringResource(
            R.string.detail_minutes_ago,
            samples * RATE_SAMPLE_SECONDS / 60,
        )
        else -> stringResource(
            R.string.detail_seconds_ago,
            samples * RATE_SAMPLE_SECONDS,
        )
    }
}

private fun fmtRate(bps: Long): String = when {
    bps >= 1024 * 1024 -> String.format(Locale.US, "%.1f MB/s", bps / 1024.0 / 1024.0)
    bps >= 1024 -> String.format(Locale.US, "%.1f KB/s", bps / 1024.0)
    else -> "$bps B/s"
}
