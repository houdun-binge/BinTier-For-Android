package dev.bintier.android

import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI

/**
 * 地址簿探测结果。
 * - Reachable：tcp 建连成功，延迟为毫秒
 * - Unreachable：tcp 建连失败
 * - Unsupported：这个协议没法用建连测试判断（udp/wg/ws 等），不代表服务器有问题
 */
sealed interface ProbeResult {
    data class Reachable(val latencyMs: Int) : ProbeResult
    data object Unreachable : ProbeResult
    data object Unsupported : ProbeResult
}

/** 地址簿探测：只对 tcp:// 做建连测试，其它协议明确标为“不可探测”而不是假装失败。 */
object Probe {
    fun server(uri: String): ProbeResult {
        val text = uri.trim()
        if (!text.startsWith("tcp://", ignoreCase = true)) return ProbeResult.Unsupported
        val parsed = runCatching { URI(text) }.getOrNull() ?: return ProbeResult.Unsupported
        val host = parsed.host ?: return ProbeResult.Unsupported
        val port = if (parsed.port > 0) parsed.port else 11010
        val started = System.currentTimeMillis()
        return try {
            Socket().use { it.connect(InetSocketAddress(host, port), 1500) }
            ProbeResult.Reachable((System.currentTimeMillis() - started).toInt())
        } catch (e: Exception) {
            ProbeResult.Unreachable
        }
    }
}
