package dev.bintier.android

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ConnState { Idle, Connecting, Connected, Failed }

/** 节点列表的一行：来自内核的 routes + peers。 */
data class NodeRow(
    val name: String,
    val ip: String,
    val latencyMs: Int,
    val tunnel: String,
    val lossRate: Float,
    val isSelf: Boolean,
    /** 公共服务器/中继：内核用 is_public_server 标记，它们通常没有虚拟地址。 */
    val isServer: Boolean,
)

/**
 * 进程内共享状态：VpnService 写运行态，[MainViewModel] 写业务数据并打包成 StateFlow。
 * 页面只消费 StateFlow，不直接读写这里的字段。
 */
object EtState {
    var state by mutableStateOf(ConnState.Idle)
    var detail by mutableStateOf("")
    var networkName by mutableStateOf("")
    var networks by mutableStateOf<List<Net>>(emptyList())
    var selectedId by mutableStateOf<String?>(null)
    /** 是否正在展示「新建网络」向导。这个标志由 NewNetworkScreen 内部管理。 */
    var tab by mutableStateOf(Tab.Home)
    var services by mutableStateOf<List<ServiceItem>>(emptyList())
    /** 服务可达性：id -> 是否连通；没有条目表示还没探测。 */
    var serviceStatus by mutableStateOf<Map<String, Boolean>>(emptyMap())
    var servers by mutableStateOf<List<ServerItem>>(emptyList())
    /** 地址簿探测结果：uri -> ProbeResult */
    var serverStatus by mutableStateOf<Map<String, ProbeResult>>(emptyMap())
    /** 正在探测的 URI 集合。 */
    var serverProbing by mutableStateOf<Set<String>>(emptySet())
    var members by mutableStateOf<List<MemberItem>>(emptyList())
    var perAppMode by mutableStateOf("all")
    var allowedApps by mutableStateOf<Set<String>>(emptySet())
    var nodes by mutableStateOf<List<NodeRow>>(emptyList())
    var events by mutableStateOf<List<String>>(emptyList())
    /**
     * 当前 TUN 会话的本机虚拟地址与前缀（如 `10.126.126.2/24`），由 VpnService 写入；
     * 未连接、等待地址或 SOCKS5 代理模式时为空。远程桌面用它把目标限制在同一虚拟局域网内。
     */
    var virtualCidr by mutableStateOf("")
    /** 最近约 3 分钟的速率采样（字节/秒）。 */
    val rxHistory = mutableStateListOf<Long>()
    val txHistory = mutableStateListOf<Long>()
    /** 外观：system / light / dark，由 AppStore 持久化。 */
    var themeMode by mutableStateOf("system")
    /** 应用内语言：zh（默认中文）/ en，由 AppStore 持久化，不跟随系统。 */
    var language by mutableStateOf(AppLanguage.DEFAULT)
    /** 外部 Intent 带来的邀请链接：等用户在确认弹窗里点「导入」后才写入。 */
    var pendingImport by mutableStateOf<String?>(null)

    /** 设置页的运行日志是否展开；首页失败时可直接打开。 */
    var logsExpanded by mutableStateOf(false)

    /** 远程桌面查看器偏好；地址与口令不落盘。 */
    var remoteDesktopPrefs by mutableStateOf(RemoteDesktopPrefs())

    /** 当前远程桌面会话（仅进程内有效）；离开查看器后立即清空。 */
    var remoteDesktopSession by mutableStateOf<RemoteDesktopSession?>(null)

    /** 本机屏幕共享（仅进程内有效）；口令与访问地址不写入配置。 */
    var screenShare by mutableStateOf(ScreenShareState())

    /** 当前已连接隧道的 EasyTier 虚拟局域网；远程桌面与屏幕共享只在它存在时可用。 */
    val lanScope: RemoteLanScope?
        get() = if (state == ConnState.Connected) {
            RemoteDesktop.lanScope(virtualCidr, nodes)
        } else {
            null
        }

    /** 一条待展示的 Snackbar。带 action 的撤销提示不能被后来者挤掉。 */
    data class Notice(
        val message: String,
        val actionLabel: String? = null,
        val action: (() -> Unit)? = null,
    )

    /** 串行展示的提示队列；相同文案可以重复入队。 */
    val notices = mutableStateListOf<Notice>()

    fun notice(message: String, actionLabel: String? = null, action: (() -> Unit)? = null) {
        notices.add(Notice(message, actionLabel, action))
        // 防止极端情况下提示无限堆积：优先丢掉最旧的无动作提示，保住撤销入口。
        if (notices.size > 5) {
            val drop = notices.indexOfFirst { it.actionLabel == null }
            notices.removeAt(if (drop >= 0) drop else 0)
        }
    }

    fun pushRate(rx: Long, tx: Long) {
        rxHistory.add(rx)
        txHistory.add(tx)
        while (rxHistory.size > 90) rxHistory.removeAt(0)
        while (txHistory.size > 90) txHistory.removeAt(0)
    }

    /** 速率采样曲线随新会话重置，避免跨网络切换残留旧数据。 */
    fun clearRateHistory() {
        rxHistory.clear()
        txHistory.clear()
    }

    /** 实时速率（字节/秒），来自内核连接统计。 */
    var rxRate by mutableStateOf(0L)
    var txRate by mutableStateOf(0L)
    val logs = mutableStateListOf<String>()

    fun log(msg: String) {
        val ts = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        logs.add(0, "$ts  $msg")
        if (logs.size > 300) logs.removeAt(logs.lastIndex)
    }

    fun set(s: ConnState, d: String = "") {
        state = s
        detail = d
    }
}
