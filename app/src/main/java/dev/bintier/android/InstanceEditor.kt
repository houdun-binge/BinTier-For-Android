package dev.bintier.android

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * 实例草稿：字段与桌面端「编辑实例」一一对应。
 *
 * 解析是容错的逐行读取：手机端只要求能读懂自己写出去的和桌面端导出的 TOML，
 * 不追求完整的 TOML 语法支持。
 */
class Draft {
    var instanceName by mutableStateOf("android")
    var hostname by mutableStateOf("android")
    var networkName by mutableStateOf("")
    var secret by mutableStateOf("")
    var dhcp by mutableStateOf(true)
    var ipv4 by mutableStateOf("")
    /** tun / proxy / relay */
    var kind by mutableStateOf("tun")
    var socks5Port by mutableStateOf(1080)
    var peers by mutableStateOf<List<String>>(emptyList())
    var proxies by mutableStateOf<List<String>>(emptyList())
    var tcpPort by mutableStateOf<Int?>(null)
    var udpPort by mutableStateOf<Int?>(null)
    var wgPort by mutableStateOf(0)
    /** WebSocket 监听端口；0 表示不监听。 */
    var wsPort by mutableStateOf(0)
    var flags = mutableStateMapOf<String, Boolean>().apply { putAll(defaultFlags()) }
    var encryption by mutableStateOf("aes-gcm")
    var defaultProtocol by mutableStateOf("tcp")
    var mtu by mutableStateOf(1380)
    var devName by mutableStateOf("")
    var whitelist by mutableStateOf("*")
    var secureMode by mutableStateOf(false)
    var privateKey by mutableStateOf("")

    companion object {
        /** 内核默认值：与内核一致时不写进 TOML，保证 UI 与内核行为一致。 */
        fun defaultFlags(): MutableMap<String, Boolean> = linkedMapOf(
            "enable_encryption" to true,
            "enable_ipv6" to true,
            "multi_thread" to true,
            "bind_device" to true,
            "latency_first" to true,
            "private_mode" to true,
            "enable_kcp_proxy" to true,
            "disable_p2p" to false,
            "p2p_only" to false,
            "need_p2p" to false,
            "lazy_p2p" to false,
            "disable_udp_hole_punching" to false,
            "disable_tcp_hole_punching" to false,
            "disable_upnp" to false,
            "disable_sym_hole_punching" to false,
            "relay_all_peer_rpc" to false,
            "disable_kcp_input" to false,
            "disable_quic_input" to false,
            "enable_quic_proxy" to false,
            "disable_relay_quic" to false,
            "enable_relay_foreign_network_kcp" to false,
            "enable_relay_foreign_network_quic" to false,
            "use_smoltcp" to false,
            "no_tun" to false,
            "enable_exit_node" to false,
            "proxy_forward_by_system" to false,
            "accept_dns" to false,
        )
    }
}

object InstanceToml {
    // 键名允许数字：ipv4、socks5、enable_ipv6 等，否则这些字段会静默读不回来。
    private val RE_STR = Regex("""^\s*([a-z0-9_]+)\s*=\s*"(.*)"\s*$""")
    private val RE_NUM = Regex("""^\s*([a-z0-9_]+)\s*=\s*(-?\d+)\s*$""")
    private val RE_BOOL = Regex("""^\s*([a-z0-9_]+)\s*=\s*(true|false)\s*$""")

    fun parse(toml: String): Draft {
        val d = Draft()
        var section = ""
        val peers = mutableListOf<String>()
        val proxies = mutableListOf<String>()
        var wgPort = 0
        var wsPort = 0
        var secure = false
        var key = ""

        // listeners 数组条目统一从这里写入：多行数组的行首引号、单行数组、逗号前置都能处理。
        fun takeListener(url: String) {
            val u = url.trim().trim('"', ',')
            val port = portOf(u) ?: return
            when {
                u.startsWith("tcp://") -> d.tcpPort = port
                u.startsWith("udp://") -> d.udpPort = port
                u.startsWith("wg://") -> wgPort = port
                u.startsWith("ws://") -> wsPort = port
            }
        }

        toml.lines().forEach { raw ->
            // 数组里逗号可能写在下一条的行首（TOML 合法写法），先剥掉再匹配。
            val line = raw.trim().removePrefix(",").trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEach
            when {
                line.startsWith("[[peer]]") -> { section = "peer"; return@forEach }
                line.startsWith("[[proxy_network]]") -> { section = "proxy"; return@forEach }
                line.startsWith("[network_identity]") -> { section = "identity"; return@forEach }
                line.startsWith("[flags]") -> { section = "flags"; return@forEach }
                line.startsWith("[secure_mode]") -> { section = "secure"; return@forEach }
                line.startsWith("[") -> { section = "other"; return@forEach }
                line.startsWith("listeners") -> {
                    // 单行数组：listeners = ["tcp://0.0.0.0:11010", "udp://..."]
                    Regex("\"([^\"]+)\"").findAll(line).forEach { m -> takeListener(m.groupValues[1]) }
                    return@forEach
                }
                // listeners 数组元素是带引号的字符串行，必须在这里先解析；
                // 之前放在循环末尾，永远被上面的提前 return 跳过，保存时监听端口被清空。
                line.startsWith("\"tcp://") || line.startsWith("\"udp://") ||
                    line.startsWith("\"wg://") || line.startsWith("\"ws://") -> {
                    takeListener(line)
                    return@forEach
                }
                line.startsWith("\"") || line.startsWith("]") -> return@forEach
            }

            RE_STR.matchEntire(line)?.let { m ->
                val k = m.groupValues[1]
                val v = m.groupValues[2]
                when (section) {
                    "peer" -> if (k == "uri") peers.add(v)
                    "proxy" -> if (k == "cidr") proxies.add(v)
                    "identity" -> if (k == "network_name") d.networkName = v else if (k == "network_secret") d.secret = v
                    "secure" -> if (k == "local_private_key") key = v
                    "other", "" -> when (k) {
                        "instance_name" -> d.instanceName = v
                        "hostname" -> d.hostname = v
                        "ipv4" -> d.ipv4 = v
                        "encryption_algorithm", "default_protocol", "dev_name", "relay_network_whitelist" -> Unit
                    }
                    "flags" -> when (k) {
                        "encryption_algorithm" -> d.encryption = v
                        "default_protocol" -> d.defaultProtocol = v
                        "dev_name" -> d.devName = v
                        "relay_network_whitelist" -> d.whitelist = v
                    }
                }
                when (k) {
                    "listeners" -> Unit
                }
                if (k == "uri" && section == "other") Unit
            }

            RE_NUM.matchEntire(line)?.let { m ->
                val k = m.groupValues[1]
                val v = m.groupValues[2].toIntOrNull() ?: return@let
                when (k) {
                    "socks5" -> { d.socks5Port = v; d.kind = "proxy" }
                    "mtu" -> d.mtu = v
                }
            }

            RE_BOOL.matchEntire(line)?.let { m ->
                val k = m.groupValues[1]
                val v = m.groupValues[2] == "true"
                when (section) {
                    "flags" -> d.flags[k] = v
                    "secure" -> if (k == "enabled") secure = v
                    // 只有顶层（"" 或 "other" 段）的 dhcp 才是实例级开关；
                    // 以前这里不看 section，会把 [flags] 里同名的键也误当成顶层字段。
                    "", "other" -> when (k) {
                        "dhcp" -> d.dhcp = v
                        "no_tun" -> d.flags["no_tun"] = v
                    }
                }
            }

            }

        d.peers = peers
        d.proxies = proxies
        d.wgPort = wgPort
        d.wsPort = wsPort
        d.secureMode = secure
        d.privateKey = key
        if (d.flags["no_tun"] == true && d.kind != "proxy") d.kind = "relay"
        return d
    }

    private fun portOf(url: String): Int? {
        val host = url.trim().trim('"', ',').substringAfter("://", "")
        if (host.isEmpty()) return null
        val lastColon = host.lastIndexOf(':')
        if (lastColon < 0) return null
        // "[::1]:11010"：冒号必须在 ] 之后才是端口；"[::1]" 无端口。
        if (host.startsWith("[") && lastColon < host.indexOf(']')) return null
        return host.substring(lastColon + 1).toIntOrNull()
    }

    fun render(d: Draft): String {
        val sb = StringBuilder()
        sb.appendLine("instance_name = \"${esc(d.instanceName.ifBlank { "android" })}\"")
        sb.appendLine("hostname = \"${esc(d.hostname.ifBlank { "android" })}\"")
        if (d.dhcp) sb.appendLine("dhcp = true") else if (d.ipv4.isNotBlank()) sb.appendLine("ipv4 = \"${esc(d.ipv4)}\"")

        val items = mutableListOf<String>()
        d.tcpPort?.let { items.add("tcp://0.0.0.0:$it") }
        d.udpPort?.let { items.add("udp://0.0.0.0:$it") }
        if (d.wgPort > 0) items.add("wg://0.0.0.0:${d.wgPort}")
        if (d.wsPort > 0) items.add("ws://0.0.0.0:${d.wsPort}")
        if (items.isEmpty()) {
            sb.appendLine("listeners = []")
        } else {
            sb.appendLine("listeners = [")
            items.forEach { sb.appendLine("    \"$it\",") }
            sb.appendLine("]")
        }
        if (d.kind == "proxy") sb.appendLine("socks5 = ${d.socks5Port}")
        sb.appendLine()

        d.peers.filter { it.isNotBlank() }.forEach {
            sb.appendLine("[[peer]]")
            sb.appendLine("uri = \"${esc(it)}\"")
            sb.appendLine()
        }
        d.proxies.filter { it.isNotBlank() }.forEach {
            sb.appendLine("[[proxy_network]]")
            sb.appendLine("cidr = \"${esc(it)}\"")
            sb.appendLine()
        }

        sb.appendLine("[network_identity]")
        sb.appendLine("network_name = \"${esc(d.networkName)}\"")
        if (d.secret.isNotBlank()) sb.appendLine("network_secret = \"${esc(d.secret)}\"")
        sb.appendLine()

        sb.appendLine("[flags]")
        val defaults = Draft.defaultFlags()
        // no_tun 单独在下面按 kind 统一决定，避免循环里再写一次导致 TOML 出现重复 key。
        d.flags.forEach { (k, v) ->
            if (k == "no_tun") return@forEach
            val def = defaults[k] ?: false
            if (v != def) sb.appendLine("$k = $v")
        }
        if (d.kind != "tun") sb.appendLine("no_tun = true")
        if (d.encryption != "aes-gcm") sb.appendLine("encryption_algorithm = \"${esc(d.encryption)}\"")
        if (d.defaultProtocol != "tcp") sb.appendLine("default_protocol = \"${esc(d.defaultProtocol)}\"")
        if (d.mtu != 1380) sb.appendLine("mtu = ${d.mtu}")
        if (d.devName.isNotBlank()) sb.appendLine("dev_name = \"${esc(d.devName)}\"")
        if (d.whitelist != "*" && d.whitelist.isNotBlank()) sb.appendLine("relay_network_whitelist = \"${esc(d.whitelist)}\"")

        if (d.secureMode || d.privateKey.isNotBlank()) {
            sb.appendLine()
            sb.appendLine("[secure_mode]")
            sb.appendLine("enabled = ${d.secureMode}")
            if (d.privateKey.isNotBlank()) sb.appendLine("local_private_key = \"${esc(d.privateKey)}\"")
        }
        return sb.toString()
    }

    private fun esc(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"")
}
