package dev.bintier.android

/**
 * 页面只消费这两份不可变状态：
 * - [AppUiState]：业务数据与 UI 偏好，变化频率低。
 * - [ConnectionUiState]：VpnService 写入的运行态，速率采样会让它频繁变化。
 *
 * 分开是为了避免每 2 秒的速率刷新把所有 Tab 一起重组。
 */
data class AppUiState(
    val tab: Tab = Tab.Home,
    val themeMode: String = "system",
    val language: String = AppLanguage.DEFAULT,
    val networks: List<Net> = emptyList(),
    val selectedId: String? = null,
    val networkName: String = "",
    val services: List<ServiceItem> = emptyList(),
    val servers: List<ServerItem> = emptyList(),
    val members: List<MemberItem> = emptyList(),
    val perAppMode: String = "all",
    val allowedApps: Set<String> = emptySet(),
    val logsExpanded: Boolean = false,
    val serverStatus: Map<String, ProbeResult> = emptyMap(),
    val serverProbing: Set<String> = emptySet(),
    val remoteDesktopPrefs: RemoteDesktopPrefs = RemoteDesktopPrefs(),
    val remoteDesktopSession: RemoteDesktopSession? = null,
    val screenShare: ScreenShareState = ScreenShareState(),
) {
    val hasConfig: Boolean get() = networks.isNotEmpty()
}

data class ConnectionUiState(
    val state: ConnState = ConnState.Idle,
    val detail: String = "",
    val nodes: List<NodeRow> = emptyList(),
    val events: List<String> = emptyList(),
    val rxRate: Long = 0L,
    val txRate: Long = 0L,
    val rxHistory: List<Long> = emptyList(),
    val txHistory: List<Long> = emptyList(),
    val serviceStatus: Map<String, Boolean> = emptyMap(),
    val logs: List<String> = emptyList(),
    /** 已连接 EasyTier TUN 的 `ip/prefix`；未连接或 SOCKS5 代理模式为空串。 */
    val virtualCidr: String = "",
)
