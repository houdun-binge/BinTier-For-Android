@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package dev.bintier.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

// 基础组件与整页的静态画廊：页面已是参数化组件，预览无需启动 Activity。

private val previewApp = AppUiState(
    tab = Tab.Home,
    themeMode = "dark",
    networks = listOf(
        Net("n1", "家庭网络", """[network_identity]
network_name = "家庭网络"
"""),
        Net("n2", "工作室", """[network_identity]
network_name = "工作室"
"""),
    ),
    selectedId = "n1",
    networkName = "家庭网络",
    services = listOf(
        ServiceItem("s1", "路由器", "http://10.126.126.1", "", "http"),
        ServiceItem("s2", "开发机 SSH", "10.126.126.5:22", "", "ssh"),
    ),
    servers = listOf(ServerItem("sv1", "tcp://relay.example.com:11010", "示例中继")),
    members = listOf(MemberItem("m1", "张三", "家人"), MemberItem("m2", "李四", "同事")),
    perAppMode = "selected",
    allowedApps = setOf("com.example.a", "com.example.b"),
    logsExpanded = false,
    serverStatus = mapOf("tcp://relay.example.com:11010" to ProbeResult.Reachable(38)),
)

private val previewConnection = ConnectionUiState(
    state = ConnState.Connected,
    detail = "10.126.126.2/24",
    nodes = listOf(
        NodeRow("手机", "10.126.126.2", 8, "p2p", 0f, true, false),
        NodeRow("MacBook", "10.126.126.3", 24, "relay", 0.01f, false, false),
        NodeRow("公共中继", "—", 42, "relay", 0f, false, true),
    ),
    events = listOf("12:00:01  已连接 10.126.126.2/24", "12:00:03  MacBook 加入"),
    rxRate = 1_240_000,
    txRate = 320_000,
    rxHistory = List(30) { 400_000L + it * 25_000L },
    txHistory = List(30) { 120_000L + it * 6_000L },
    serviceStatus = mapOf("s1" to true, "s2" to false),
    logs = listOf("12:00:00  已连接 10.126.126.2/24"),
)

@Preview(showBackground = true, widthDp = 390, heightDp = 844, name = "深色 · 首页")
@Composable
private fun HomeScreenPreview() {
    BinTierTheme(darkTheme = true) {
        HomeScreen(
            modifier = Modifier,
            connection = previewConnection,
            hasConfig = true,
            networkName = previewApp.networkName,
            onConnect = {},
            onDisconnect = {},
            onOpenLogs = {},
            onGoNetworks = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844, name = "浅色 · 网络")
@Composable
private fun NetworksScreenPreview() {
    BinTierTheme(darkTheme = false) {
        NetworksScreen(
            modifier = Modifier,
            networks = previewApp.networks,
            selectedId = previewApp.selectedId,
            members = previewApp.members,
            onImport = {},
            onSelect = {},
            onShare = {},
            onRemove = {},
            onScan = {},
            onAddMember = { _, _ -> },
            onRemoveMember = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844, name = "浅色 · 远程桌面")
@Composable
private fun RemoteDesktopScreenPreview() {
    BinTierTheme(darkTheme = false) {
        RemoteDesktopScreen(
            modifier = Modifier,
            prefs = RemoteDesktopPrefs(fpsCap = 60, dataSaver = false),
            onPrefsChange = {},
            onConnect = {},
            onOpenHost = {},
            lanScope = RemoteDesktop.lanScope(
                "10.126.126.2/24",
                listOf("desktop"),
                listOf("10.126.126.1"),
            ),
        )
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844, name = "浅色 · 屏幕共享")
@Composable
private fun RemoteDesktopHostPreview() {
    BinTierTheme(darkTheme = false) {
        RemoteDesktopHostScreen(
            modifier = Modifier,
            state = ScreenShareState(
                active = true,
                port = 7444,
                token = "ABC234",
                addresses = listOf(
                    RemoteShareAddress("tun0", "10.126.126.2"),
                    RemoteShareAddress("wlan0", "192.168.1.23"),
                ),
                accessibilityEnabled = true,
                viewers = 1,
            ),
            lanScope = RemoteDesktop.lanScope("10.126.126.2/24", emptyList(), emptyList()),
            onStart = {},
            onStop = {},
            onSetControl = {},
            onOpenAccessibility = {},
            onRefresh = {},
            onCopyLink = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844, name = "深色 · 详情")
@Composable
private fun DetailScreenPreview() {
    BinTierTheme(darkTheme = true) {
        DetailScreen(
            modifier = Modifier,
            networkName = previewApp.networkName,
            connection = previewConnection,
        )
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844, name = "浅色 · 设置")
@Composable
private fun SettingsScreenPreview() {
    BinTierTheme(darkTheme = false) {
        SettingsScreen(
            modifier = Modifier,
            themeMode = "light",
            language = AppLanguage.ZH,
            perAppMode = previewApp.perAppMode,
            allowedCount = previewApp.allowedApps.size,
            logsExpanded = true,
            logs = previewConnection.logs,
            onTheme = {},
            onLanguage = {},
            onToggleLogs = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 375, name = "浅色 · 基础组件")
@Composable
private fun ComponentsGalleryLightPreview() {
    BinTierTheme(darkTheme = false) {
        ComponentsGallery()
    }
}

@Preview(showBackground = true, widthDp = 375, name = "深色 · 基础组件")
@Composable
private fun ComponentsGalleryDarkPreview() {
    BinTierTheme(darkTheme = true) {
        ComponentsGallery()
    }
}

@Composable
private fun ComponentsGallery() {
    Column(
        Modifier
            .background(MaterialTheme.colorScheme.background)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AppCard {
            Column(Modifier.padding(18.dp)) {
                Text("BinTier", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                Spacer(Modifier.height(4.dp))
                Text(
                    "AppCard 与文本层级",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            }
        }
        GhostButton("添加成员记录", Icons.Outlined.PersonAdd) {}
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconBubble("B", Tints.blue)
            IconBubble(Icons.Outlined.Dns, Tints.purple)
            IconBubble("网", Tints.green, size = 40)
        }
    }
}
