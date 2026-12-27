package dev.bintier.android

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.annotation.StringRes
import com.easytier.jni.EasyTierJNI
import org.json.JSONObject
import java.util.Locale

/**
 * EasyTier 跑在本进程里：内核先起，拿到虚拟地址后再建 TUN，把 fd 交回内核。
 * 只接管组网网段，不接管全网流量。
 *
 * 断线由两层兜底：内核实例消失会触发整体重建；系统网络一变化就提前重连。
 */
class EasyTierVpnService : VpnService() {

    companion object {
        const val ACTION_START = "dev.bintier.android.START"
        const val ACTION_STOP = "dev.bintier.android.STOP"
        const val ACTION_RESTART = "dev.bintier.android.RESTART"
        const val ACTION_REFRESH_NOTIFICATION = "dev.bintier.android.REFRESH_NOTIFICATION"
        private const val CHANNEL_ID = "bintier_vpn"
        private const val NOTI_ID = 1001
        private const val MAX_BACKOFF_MS = 30_000L
    }

    private var tun: ParcelFileDescriptor? = null
    private var worker: Thread? = null

    @Volatile
    private var probeThread: Thread? = null

    /** 会话代号：每次 start/stop/restart 递增；旧 worker 看到代号过期就立即退出。 */
    @Volatile
    private var session = 0

    /** 串行化「停止内核、绑定 TUN fd、提交连接状态」：STOP/RESTART 与 worker 不会交错操作同一个 fd。 */
    private val sessionLock = Any()

    @Volatile
    private var running = false

    @Volatile
    private var networkName: String = ""

    @Volatile
    private var virtualAddr: String = ""

    /** 系统网络变化时置位，让等待循环提前发起重连。 */
    @Volatile
    private var networkChanged = false

    /** 当前默认网络。onAvailable 在首次就绪时也会回调，只有它真的换了才算“网络变化”。 */
    @Volatile
    private var defaultNetwork: Network? = null

    private var netCallback: ConnectivityManager.NetworkCallback? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopAll()
                stopSelf()
                return START_NOT_STICKY
            }
            // 切网络：先停干净旧实例，再按新配置启动，全部在服务线程上串行完成，
            // 避免 UI 层定时器与内核 stop 竞争。
            ACTION_RESTART -> {
                restartAll()
                return START_STICKY
            }
            ACTION_REFRESH_NOTIFICATION -> {
                if (!running) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                refreshNotification()
                return START_STICKY
            }
        }
        startAll()
        return START_STICKY
    }

    private fun restartAll() {
        val wasRunning = running || EtState.state == ConnState.Connecting || EtState.state == ConnState.Connected
        if (!wasRunning) return
        // 先停内核与 TUN，但不把自己降级成普通服务：在整个重启窗口里保持前台，
        // 否则 stopForeground 与 startForeground 之间服务可能被系统回收。
        stopAll(keepForeground = true)
        EtState.set(ConnState.Connecting, localized(R.string.service_detail_switching_network))
        startAll()
    }

    private fun startAll() {
        if (running) return
        running = true
        createChannel()
        startForeground(NOTI_ID, buildNotification(localized(R.string.service_notif_connecting)))
        EtState.virtualCidr = ""
        EtState.set(ConnState.Connecting, localized(R.string.service_detail_starting_kernel))
        EtState.log("VpnService 启动")
        watchNetworks()
        val gen = synchronized(sessionLock) { ++session }
        worker = Thread({ supervise(gen) }, "bintier-tunnel").also { it.start() }
    }

    /** 当前 worker 是否仍是有效会话：被 STOP/RESTART 取代后代号过期，旧循环应立即退出。 */
    private fun isActive(gen: Int) = running && session == gen && !Thread.currentThread().isInterrupted

    /** 断线重建的主循环：连上 → 盯着 → 断了就退避重试。gen 过期（切网/断开）即退出。 */
    private fun supervise(gen: Int) {
        var attempt = 0
        while (isActive(gen)) {
            attempt += 1
            val connected = try {
                attemptConnect(gen)
            } catch (t: Throwable) {
                EtState.log("异常: ${t.message}")
                false
            }
            if (!isActive(gen)) return
            if (connected) {
                attempt = 0
                watchConnection(gen)
            } else if (attempt > 1) {
                val delay = minOf(MAX_BACKOFF_MS, 2000L * attempt)
                EtState.log("第 $attempt 次失败，${delay / 1000}s 后重试")
                sleepBackoff(gen, delay)
            }
        }
    }

    /** 可被 interrupt 立刻打断的退避等待。 */
    private fun sleepBackoff(gen: Int, delayMs: Long) {
        val until = System.currentTimeMillis() + delayMs
        while (isActive(gen)) {
            val left = until - System.currentTimeMillis()
            if (left <= 0) return
            try {
                Thread.sleep(minOf(200L, left))
            } catch (_: InterruptedException) {
                return
            }
        }
    }

    private fun attemptConnect(gen: Int): Boolean {
        networkChanged = false
        val cfg = ConfigStore.current(this)?.toml
        if (cfg == null) {
            synchronized(sessionLock) {
                if (!isActive(gen)) return false
                fail(localized(R.string.service_detail_no_config))
            }
            return false
        }
        // networkName 属于会话状态：锁内复核后写，过期 worker 不能覆盖新会话的网络名。
        synchronized(sessionLock) {
            if (!isActive(gen)) return false
            networkName = Invite.networkNameOf(cfg).orEmpty()
        }

        // 内核启停在会话锁内完成并复核代号：STOP/RESTART 先递增 session 再拿锁，
        // 过期 worker 不会再拉起内核，也不会碰 TUN fd。
        val rc = synchronized(sessionLock) {
            if (!isActive(gen)) return false
            try {
                EasyTierJNI.stopAllInstances()
            } catch (_: Exception) {
            }
            val r = EasyTierJNI.runNetworkInstance(cfg)
            if (r == 0 && !isActive(gen)) {
                runCatching { EasyTierJNI.stopAllInstances() }
                return false
            }
            r
        }
        if (rc != 0) {
            synchronized(sessionLock) {
                if (!isActive(gen)) return false
                EtState.log("内核启动失败: ${EasyTierJNI.getLastError()}")
                EtState.set(ConnState.Connecting, localized(R.string.service_detail_kernel_retry))
            }
            return false
        }

        val inst = resolveInstanceName(cfg)
        // 代理型：不建 TUN，不接管流量，只在本机开 SOCKS5。
        val socks5 = Invite.socks5Port(cfg)
        if (socks5 != null) {
            val committed = synchronized(sessionLock) {
                if (!isActive(gen)) return false
                virtualAddr = "127.0.0.1:$socks5"
                EtState.virtualCidr = ""
                EtState.set(ConnState.Connected, "SOCKS5 127.0.0.1:$socks5")
                EtState.log("代理模式：SOCKS5 监听 $socks5")
                updateNotification(localized(R.string.service_notif_socks5_proxy, "127.0.0.1:$socks5"))
                true
            }
            if (!committed) return false
            startProbing(gen)
            return true
        }
        val addr = waitForAddress(gen, inst) ?: return false
        val (ip, plen, routes) = addr

        val builder = Builder()
            .setSession("BinTier")
            // 与配置里的 [flags] mtu 保持一致：内核按这个值决定封包大小，TUN 层必须对上，
            // 否则内核发 1420 字节而 TUN 只收 1380，大包会被静默丢掉。
            .setMtu(configMtu(cfg))
            .addAddress(ip, plen)
        builder.addRoute(networkAddress(ip, plen), plen)
        routes.forEach { (a, p) -> builder.addRoute(a, p) }
        // 分应用代理：选中模式下只把这些 App 的流量接进 TUN。
        // BinTier 自身必须留在 VPN 内：应用内 WebView（远程桌面）和服务探测与 VPN 同进程，
        // 若排除自身，它们会绑定到默认网络而绕过 EasyTier 虚拟网段。
        val mode = AppStore.perAppMode(this)
        val allowed = AppStore.allowedApps(this)
        if (mode == "selected" && allowed.isNotEmpty()) {
            var ok = 0
            allowed.forEach { pkg ->
                if (pkg == packageName) return@forEach
                runCatching { builder.addAllowedApplication(pkg) }.onSuccess { ok += 1 }
            }
            runCatching { builder.addAllowedApplication(packageName) }
            EtState.log("分应用代理：仅 $ok 个 App 走内网")
        }

        val bound = synchronized(sessionLock) {
            if (!isActive(gen)) return false
            val fd = builder.establish()
            if (fd == null) {
                EtState.log("establish 失败")
                return false
            }
            closeTun()
            tun = fd
            EasyTierJNI.setTunFd(inst, fd.fd)
        }
        if (bound != 0) {
            EtState.log("绑定 TUN 失败: ${EasyTierJNI.getLastError()}")
            return false
        }

        synchronized(sessionLock) {
            if (!isActive(gen)) return false
            virtualAddr = ip
            EtState.virtualCidr = "$ip/$plen"
            EtState.set(ConnState.Connected, "$ip/$plen")
            EtState.log("已连接 $ip/$plen")
            updateNotification(localized(R.string.service_notif_connected, ip))
        }
        startProbing(gen)
        return true
    }

    /**
     * 服务可达性探测：连上组网后每 20 秒对每个服务做一次 TCP 连接测试。
     * 只测端口通不通，不发应用层数据，所以对 SSH/RDP 这类协议也安全。
     */
    private fun startProbing(gen: Int) {
        synchronized(sessionLock) {
            if (!isActive(gen)) return
            // 旧会话的探测线程先打断，避免重启后 isAlive 挡住新线程启动。
            probeThread?.interrupt()
            probeThread = Thread({
                while (isActive(gen)) {
                    val list = AppStore.services(this)
                    if (list.isNotEmpty()) {
                        val result = mutableMapOf<String, Boolean>()
                        list.forEach { s ->
                            val hp = hostPortOf(s) ?: return@forEach
                            result[s.id] = runCatching {
                                java.net.Socket().use {
                                    it.connect(java.net.InetSocketAddress(hp.first, hp.second), 1200)
                                }
                                true
                            }.getOrDefault(false)
                        }
                        synchronized(sessionLock) {
                            if (isActive(gen)) EtState.serviceStatus = result
                        }
                    }
                    if (!sleepProbe(gen)) break
                }
            }, "bintier-probe").also { it.start() }
        }
    }

    /** 20 秒探测间隔，按 200ms 切片以便 STOP/RESTART 后立刻退出。 */
    private fun sleepProbe(gen: Int): Boolean {
        val until = System.currentTimeMillis() + 20_000
        while (isActive(gen)) {
            val left = until - System.currentTimeMillis()
            if (left <= 0) return true
            try {
                Thread.sleep(minOf(200L, left))
            } catch (_: InterruptedException) {
                return false
            }
        }
        return false
    }

    private fun hostPortOf(srv: ServiceItem): Pair<String, Int>? {
        val raw = srv.url.trim()
        val withScheme = if (raw.contains("://")) raw else "tcp://$raw"
        val uri = runCatching { java.net.URI(withScheme) }.getOrNull() ?: return null
        val host = uri.host?.takeIf { it.isNotBlank() } ?: return null
        val port = if (uri.port > 0) uri.port else defaultPort(srv.type, uri.scheme)
        return host to port
    }

    private fun defaultPort(type: String, scheme: String?): Int = when (type) {
        "rdp" -> 3389
        "ssh" -> 22
        "smb" -> 445
        "http" -> 80
        "https" -> 443
        else -> when (scheme) {
            "https" -> 443
            "http" -> 80
            "ssh" -> 22
            "rdp" -> 3389
            "smb" -> 445
            else -> 80
        }
    }

    private fun resolveInstanceName(cfg: String): String = runCatching {
        val raw = EasyTierJNI.listInstances(10).orEmpty()
        JSONObject(raw).keys().asSequence().firstOrNull()
    }.getOrNull()
        ?: Regex("""instance_name\s*=\s*"([^"]+)"""").find(cfg)?.groupValues?.get(1)
        ?: "default"

    private data class Addr(val ip: String, val plen: Int, val routes: List<Pair<String, Int>>)

    private fun waitForAddress(gen: Int, inst: String): Addr? {
        EtState.log("实例: $inst，等待地址分配")
        for (i in 0 until 40) {
            if (!isActive(gen)) return null
            if (i > 0) {
                try {
                    Thread.sleep(1000)
                } catch (_: InterruptedException) {
                    return null
                }
            }
            val info = EasyTierJNI.collectNetworkInfos(10) ?: continue
            if (i % 10 == 0) Log.d("BinTier", "network info: " + info.take(1200))
            parseInfo(info, inst)?.let { return it }
        }
        EtState.log("没有拿到虚拟地址")
        return null
    }

    /** 连上之后盯着：内核实例没了、或者系统换了网络，就退出去重连。 */
    private fun watchConnection(gen: Int) {
        val inst = resolveInstanceName("")
        EtState.clearRateHistory()
        var prev: Pair<Long, Long>? = readTraffic(inst)
        var lastAt = System.currentTimeMillis()
        var missCount = 0

        while (isActive(gen)) {
            try {
                Thread.sleep(2000)
            } catch (_: InterruptedException) {
                return
            }
            if (!isActive(gen)) return

            if (networkChanged) {
                EtState.log("网络发生变化，重连")
                // 内核即将重建，别让 UI 继续显示「已连接」或上一会话的节点/事件。
                synchronized(sessionLock) {
                    if (isActive(gen)) {
                        EtState.nodes = emptyList()
                        EtState.events = emptyList()
                        EtState.virtualCidr = ""
                        EtState.set(ConnState.Connecting, localized(R.string.service_detail_network_changed_reconnect))
                    }
                }
                return
            }

            val node = runningNode(inst)
            if (node == null || !node.optBoolean("running", true)) {
                missCount += 1
                if (missCount >= 2) {
                    EtState.log("内核实例已退出，准备重建")
                    EtState.nodes = emptyList()
                    EtState.events = emptyList()
                    EtState.virtualCidr = ""
                    EtState.set(ConnState.Connecting, localized(R.string.service_detail_disconnected_reconnect))
                    return
                }
                continue
            }
            missCount = 0
            if (!isActive(gen)) return

            val now = readTraffic(inst)
            val at = System.currentTimeMillis()
            val dt = ((at - lastAt).coerceAtLeast(1)) / 1000.0
            // 写入与 stopAll 的失效段互斥：过期会话不能把速率/通知/节点写回，
            // 否则 STOP 之后可能把「已连接」常驻通知重新贴回来。
            synchronized(sessionLock) {
                if (!isActive(gen)) return
                if (now != null && prev != null) {
                    EtState.rxRate = (((now.first - prev.first).coerceAtLeast(0)) / dt).toLong()
                    EtState.txRate = (((now.second - prev.second).coerceAtLeast(0)) / dt).toLong()
                    EtState.pushRate(EtState.rxRate, EtState.txRate)
                    updateNotification(
                        localized(
                            R.string.service_notif_connected_rates,
                            virtualAddr,
                            rate(EtState.rxRate),
                            rate(EtState.txRate),
                        ),
                    )
                }
                // 节点与事件：每 2 秒随心跳一起刷新，详情页直接用。
                EtState.nodes = parseNodes(node)
                EtState.events = parseEvents(node)
            }
            prev = now
            lastAt = at
        }
    }

    /** routes 提供主机名/地址/路由延迟，peers 提供链路类型与丢包，按 peer_id 合并。 */
    private fun parseNodes(node: JSONObject): List<NodeRow> {
        val selfId = node.optJSONObject("my_node_info")?.optInt("peer_id")
            ?: node.optJSONObject("myNodeInfo")?.optInt("peer_id")
            ?: -1

        val byPeer = mutableMapOf<Int, Triple<String, Float, Int>>()
        val peers = node.optJSONArray("peers")
        if (peers != null) {
            for (i in 0 until peers.length()) {
                val p = peers.optJSONObject(i) ?: continue
                val pid = p.optInt("peer_id")
                val conns = p.optJSONArray("conns") ?: continue
                for (j in 0 until conns.length()) {
                    val c = conns.optJSONObject(j) ?: continue
                    if (c.optBoolean("is_closed")) continue
                    val tunnel = c.optJSONObject("tunnel")?.optString("tunnel_type").orEmpty()
                    val stats = c.optJSONObject("stats")
                    val lat = ((stats?.num("latency_us") ?: 0L) / 1000).toInt()
                    byPeer[pid] = Triple(tunnel, c.optDouble("loss_rate", 0.0).toFloat(), lat)
                    break
                }
            }
        }

        val out = mutableListOf<NodeRow>()
        val routes = node.optJSONArray("routes")
        if (routes != null) {
            for (i in 0 until routes.length()) {
                val r = routes.optJSONObject(i) ?: continue
                val pid = r.optInt("peer_id")
                val addr = r.optJSONObject("ipv4_addr")?.optJSONObject("address")?.optInt("addr") ?: 0
                val s = byPeer[pid]
                val ff = r.optJSONObject("feature_flag") ?: r.optJSONObject("featureFlag")
                val isServer = ff?.optBoolean("is_public_server", false)
                    ?: ff?.optBoolean("isPublicServer", false)
                    ?: false
                out.add(
                    NodeRow(
                        name = r.optString("hostname").ifEmpty { "peer-$pid" },
                        ip = if (addr == 0) "—" else dotted(addr),
                        latencyMs = s?.third?.takeIf { it > 0 } ?: r.optInt("path_latency"),
                        tunnel = s?.first.orEmpty(),
                        lossRate = s?.second ?: 0f,
                        isSelf = pid == selfId,
                        isServer = isServer,
                    ),
                )
            }
        }
        return out.sortedBy { if (it.isSelf) 0 else 1 }
    }

    private fun parseEvents(node: JSONObject): List<String> {
        val arr = node.optJSONArray("events") ?: return emptyList()
        val out = mutableListOf<String>()
        for (i in maxOf(0, arr.length() - 30) until arr.length()) {
            val s = arr.optString(i)
            if (s.isNotEmpty()) out.add(s)
        }
        return out.asReversed()
    }

    private fun runningNode(inst: String): JSONObject? = try {
        val info = EasyTierJNI.collectNetworkInfos(10) ?: return null
        val root = JSONObject(info)
        val map = root.optJSONObject("map") ?: root
        map.optJSONObject(inst)
    } catch (e: Exception) {
        null
    }

    private fun parseInfo(json: String, inst: String): Addr? {
        return try {
            val root = JSONObject(json)
            val map = root.optJSONObject("map") ?: root
            val info = map.optJSONObject(inst) ?: return null
            if (!info.optBoolean("running", true)) return null
            // protobuf JSON 可能用下划线或驼峰，两个都试。
            val node = info.optJSONObject("my_node_info") ?: info.optJSONObject("myNodeInfo") ?: info
            val v4 = node.optJSONObject("virtual_ipv4")
                ?: node.optJSONObject("virtualIpv4")
                ?: node.optJSONObject("ipv4")
                ?: return null
            val addr = v4.optJSONObject("address")?.optInt("addr") ?: 0
            if (addr == 0) return null
            val plen = v4.optInt("network_length", 24)
            val out = mutableListOf<Pair<String, Int>>()
            val arr = node.optJSONArray("proxy_cidrs") ?: node.optJSONArray("proxyCidrs")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val a = o.optJSONObject("address")?.optInt("addr") ?: continue
                    out.add(dotted(a) to o.optInt("network_length", 24))
                }
            }
            Addr(dotted(addr), plen, out)
        } catch (e: Exception) {
            EtState.log("解析网络信息失败: ${e.message}")
            null
        }
    }

    private fun readTraffic(inst: String): Pair<Long, Long>? {
        return try {
            val node = runningNode(inst) ?: return null
            val peers = node.optJSONArray("peers") ?: return 0L to 0L
            var rx = 0L
            var tx = 0L
            for (i in 0 until peers.length()) {
                val conns = peers.optJSONObject(i)?.optJSONArray("conns") ?: continue
                for (j in 0 until conns.length()) {
                    val stats = conns.optJSONObject(j)?.optJSONObject("stats") ?: continue
                    rx += stats.num("rx_bytes")
                    tx += stats.num("tx_bytes")
                }
            }
            rx to tx
        } catch (e: Exception) {
            null
        }
    }

    /** protobuf JSON 里 uint64 是字符串。 */
    private fun JSONObject.num(key: String): Long =
        optString(key).toLongOrNull() ?: optLong(key, 0L)

    private fun rate(bps: Long): String = when {
        bps >= 1024 * 1024 -> String.format(Locale.US, "%.1f MB/s", bps / 1024.0 / 1024.0)
        bps >= 1024 -> String.format(Locale.US, "%.1f KB/s", bps / 1024.0)
        else -> "$bps B/s"
    }

    private fun watchNetworks() {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        // 记下当前默认网络，作为“变化”的基准；它不能是自己建立的 VPN。
        // active 为 null（启动时无网）时显式清空，避免沿用上一会话的基准误报切换。
        runCatching {
            defaultNetwork = cm.activeNetwork?.takeUnless { isVpnNetwork(cm, it) }
        }
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (!running) return
                // 自己建立的 VPN 会成为系统默认网络，这不是“网络切换”：
                // 不排除它的话，连上后 2 秒内就会被自己触发重连，形成无限循环。
                if (isVpnNetwork(cm, network)) return
                val previous = defaultNetwork
                // 首次回调（previous == null）只是拿到默认网络，不算切换；
                // 只有默认网络对象真的变了，才说明运营商/Wi-Fi 发生了切换。
                if (previous != null && previous != network) {
                    EtState.log("默认网络切换，准备重连")
                    networkChanged = true
                }
                defaultNetwork = network
            }

            override fun onLost(network: Network) {
                if (!running) return
                // VPN 自己的网络接口销毁不算断网。
                if (isVpnNetwork(cm, network)) return
                // 掉的正是当前默认网络才算断网；掉别的网络（如某个蜂窝）不影响。
                if (defaultNetwork == network) {
                    // 被本服务的 VPN 顶替（网络本身还活着、当前默认是 VPN）不算断网：
                    // 只清基准，否则连上之后会被自己的 VPN 触发一轮多余重连。
                    val stillAlive = runCatching { cm.getNetworkCapabilities(network) }.getOrNull() != null
                    val defaultIsVpn = runCatching {
                        cm.activeNetwork?.let { isVpnNetwork(cm, it) } == true
                    }.getOrDefault(false)
                    if (stillAlive && defaultIsVpn) {
                        defaultNetwork = null
                        return
                    }
                    EtState.log("默认网络断开，准备重连")
                    networkChanged = true
                    defaultNetwork = null
                }
            }
        }
        runCatching { cm.registerDefaultNetworkCallback(cb) }
        netCallback = cb
    }

    /** 判断网络是不是 VPN 类型（包括本服务自己建立的那一个）。 */
    private fun isVpnNetwork(cm: ConnectivityManager, network: Network): Boolean =
        runCatching {
            cm.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        }.getOrDefault(false)

    private fun dotted(v: Int): String = String.format(
        Locale.US, "%d.%d.%d.%d",
        (v shr 24) and 0xFF, (v shr 16) and 0xFF, (v shr 8) and 0xFF, v and 0xFF,
    )

    /** 从配置的 [flags] 段读 mtu，和内核用同一个值；缺省或越界时退回 1380。 */
    private fun configMtu(cfg: String): Int {
        val m = Regex("""(?m)^\s*mtu\s*=\s*(\d+)\s*$""").find(cfg)?.groupValues?.get(1)?.toIntOrNull()
            ?: return 1380
        return if (m in 576..1500) m else 1380
    }

    private fun networkAddress(ip: String, plen: Int): String {
        val parts = ip.split(".").map { it.toIntOrNull() ?: 0 }
        if (parts.size != 4) return ip
        var v = (parts[0] shl 24) or (parts[1] shl 16) or (parts[2] shl 8) or parts[3]
        val mask = if (plen == 0) 0 else (-1 shl (32 - plen))
        v = v and mask
        return dotted(v)
    }

    private fun closeTun() {
        try {
            tun?.close()
        } catch (_: Exception) {
        }
        tun = null
    }

    private fun fail(msg: String) {
        EtState.virtualCidr = ""
        EtState.set(ConnState.Failed, msg)
        EtState.log("失败: $msg")
        updateNotification(localized(R.string.service_notif_failed))
    }

    private fun stopAll(keepForeground: Boolean = false) {
        if (!running) return
        var old: Thread? = null
        synchronized(sessionLock) {
            // 代号立即作废：还在跑的老 worker 在锁外检查到过期会自行退出，
            // 不会再拉起内核或操作 TUN。
            running = false
            session++
            try {
                EasyTierJNI.stopAllInstances()
            } catch (e: Exception) {
                EtState.log("停止内核出错: ${e.message}")
            }
            closeTun()
            defaultNetwork = null
            old = worker
            worker = null
        }
        old?.interrupt()
        probeThread?.interrupt()
        probeThread = null
        EtState.rxRate = 0
        EtState.txRate = 0
        EtState.clearRateHistory()
        // 节点与事件属于上一次会话：断开后不能留在详情页里假装还在线。
        EtState.nodes = emptyList()
        EtState.events = emptyList()
        EtState.virtualCidr = ""
        EtState.serviceStatus = emptyMap()
        runCatching { netCallback?.let { getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(it) } }
        netCallback = null
        EtState.log("已断开")
        if (EtState.state != ConnState.Failed) EtState.set(ConnState.Idle)
        if (!keepForeground) stopForeground(STOP_FOREGROUND_REMOVE)
    }

    override fun onDestroy() {
        stopAll()
        super.onDestroy()
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                localized(R.string.service_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
    }

    private fun buildNotification(text: String): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this, 0,
            Intent(this, EasyTierVpnService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle(if (networkName.isEmpty()) "BinTier" else "BinTier · $networkName")
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_stat_bintier)
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, localized(R.string.service_notif_disconnect), stop).build())
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(text: String) {
        try {
            getSystemService(NotificationManager::class.java).notify(NOTI_ID, buildNotification(text))
        } catch (_: Exception) {
        }
    }

    private fun refreshNotification() {
        createChannel()
        val message = when (EtState.state) {
            ConnState.Connecting -> localized(R.string.service_notif_connecting)
            ConnState.Connected -> when {
                virtualAddr.startsWith("127.0.0.1:") ->
                    localized(R.string.service_notif_socks5_proxy, virtualAddr)
                EtState.rxRate > 0 || EtState.txRate > 0 ->
                    localized(
                        R.string.service_notif_connected_rates,
                        virtualAddr,
                        rate(EtState.rxRate),
                        rate(EtState.txRate),
                    )
                else -> localized(R.string.service_notif_connected, virtualAddr)
            }
            ConnState.Failed -> localized(R.string.service_notif_failed)
            ConnState.Idle -> return
        }
        updateNotification(message)
    }

    private fun localized(@StringRes resId: Int, vararg args: Any): String =
        AppLanguage.wrap(this).getString(resId, *args)
}
