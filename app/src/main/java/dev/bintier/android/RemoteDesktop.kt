package dev.bintier.android

import java.net.Inet4Address
import java.net.InetAddress
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale

/** 远程桌面地址或口令校验失败的原因，由界面层映射到本地化提示。 */
enum class RemoteDesktopError {
    EmptyInput,
    UnsupportedScheme,
    InvalidAddress,
    MissingHost,
    CredentialsNotAllowed,
    InvalidPort,
    InvalidToken,
    NotConnected,
    NotInNetwork,
}

/**
 * 当前已连接 EasyTier 会话的虚拟局域网范围。
 *
 * 远程桌面只允许访问这个范围内的地址，或本会话节点列表里出现过的节点，
 * 避免手机在连着 EasyTier 时顺手连到公网或别的局域网。
 */
data class RemoteLanScope(
    val localIp: String,
    val prefixLength: Int,
    val network: Long,
    val mask: Long,
    val hostNames: Set<String> = emptySet(),
    val hostIps: Set<String> = emptySet(),
) {
    fun containsIpv4(ip: Long): Boolean = (ip and mask) == network

    /** 供被控端套接字过滤：只接受 EasyTier 虚拟网段内的 IPv4 对端。 */
    fun contains(address: InetAddress): Boolean {
        if (address !is Inet4Address) return false
        val bytes = address.address
        val value = ((bytes[0].toLong() and 0xFF) shl 24) or
            ((bytes[1].toLong() and 0xFF) shl 16) or
            ((bytes[2].toLong() and 0xFF) shl 8) or
            (bytes[3].toLong() and 0xFF)
        return containsIpv4(value)
    }

    /** 网段可读形式，例如 `10.126.126.0/24`。 */
    val cidr: String get() = "${ipv4Text(network)}/$prefixLength"

    override fun toString(): String =
        "RemoteLanScope(cidr=$localIp/$prefixLength, nodes=${hostIps.size + hostNames.size})"
}

sealed interface RemoteDesktopParseResult {
    data class Success(val target: RemoteDesktopTarget) : RemoteDesktopParseResult
    data class Failure(val error: RemoteDesktopError) : RemoteDesktopParseResult
}

/** 已校验的 TailRemote 查看器目标。口令只保存在内存中，不进入路由或持久化存储。 */
data class RemoteDesktopTarget(
    val url: String,
    val scheme: String,
    val host: String,
    val port: Int,
    val token: String?,
) {
    override fun toString(): String =
        "RemoteDesktopTarget(host=$host, port=$port)"

    val origin: String
        get() = remoteOrigin(scheme, host, port)

    val displayAddress: String
        get() {
            val authority = if (host.contains(':')) "[$host]" else host
            val portPart = if (port == standardPort(scheme)) "" else ":$port"
            return authority + portPart
        }

    /** 查看器只允许停留在目标源；WebView 初始化时的 about:blank 也放行。 */
    fun allows(candidate: String): Boolean {
        val uri = runCatching { URI(candidate) }.getOrNull() ?: return false
        val candidateScheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        if (candidateScheme == "about") return uri.schemeSpecificPart.equals("blank", ignoreCase = true)
        if (candidateScheme != scheme) return false
        val candidateHost = uri.host
            ?.removePrefix("[")
            ?.removeSuffix("]")
            ?.lowercase(Locale.ROOT)
            ?: return false
        if (candidateHost != host) return false
        val candidatePort = if (uri.port != -1) uri.port else standardPort(candidateScheme)
        return candidatePort == port
    }
}

/** 一次查看器会话；离开查看器即丢弃，口令和目标地址不进入持久化存储。 */
data class RemoteDesktopSession(
    val target: RemoteDesktopTarget,
    val prefs: RemoteDesktopPrefs,
) {
    override fun toString(): String =
        "RemoteDesktopSession(target=$target, prefs=$prefs)"
}

data class RemoteDesktopPrefs(
    val fpsCap: Int = 0,
    val dataSaver: Boolean = false,
) {
    companion object {
        val FPS_CAPS = listOf(0, 60, 90, 120)

        fun normalized(fpsCap: Int, dataSaver: Boolean): RemoteDesktopPrefs =
            RemoteDesktopPrefs(
                fpsCap = if (fpsCap in FPS_CAPS) fpsCap else 0,
                dataSaver = dataSaver,
            )
    }
}

/**
 * 桌面端 TailRemote 地址与查看器偏好的安卓镜像。
 *
 * 解析规则与桌面端 `ui/src/field/remoteDesktop.ts` 保持一致：默认补 http 与
 * 7444 端口，https 缺省 7443；短口令走 `/t/`，其余放查询参数；拒绝非 http(s)、
 * 带用户名密码的地址和非法口令。
 */
object RemoteDesktop {
    private const val HTTP_VIEWER_PORT = 7444
    private const val HTTPS_VIEWER_PORT = 7443

    private val EXPLICIT_SCHEME = Regex("""^[a-z][a-z0-9+.-]*://""", RegexOption.IGNORE_CASE)
    private val BLOCKED_BARE_SCHEME =
        Regex("""^(javascript|data|file|blob|about|ftp|mailto|tel|ws|wss):""", RegexOption.IGNORE_CASE)
    private val HTTP_COLON_ONLY = Regex("""^https?:""", RegexOption.IGNORE_CASE)
    private val WINDOWS_DRIVE = Regex("""^[a-z]:[\\/]""", RegexOption.IGNORE_CASE)
    private val SHORT_TOKEN = Regex("""^[a-z0-9]{6}$""", RegexOption.IGNORE_CASE)
    private val TOKEN_CHARS = Regex("""^[a-z0-9._~-]+$""", RegexOption.IGNORE_CASE)
    private val PATH_TOKEN = Regex("""^/t/[^/]+/?$""", RegexOption.IGNORE_CASE)
    private val READ_PATH_TOKEN = Regex("""^/t/([^/]+)/?$""", RegexOption.IGNORE_CASE)

    fun parseTarget(input: String, token: String = ""): RemoteDesktopParseResult {
        val raw = input.trim()
        if (raw.isEmpty()) return RemoteDesktopParseResult.Failure(RemoteDesktopError.EmptyInput)

        val candidate = if (EXPLICIT_SCHEME.containsMatchIn(raw)) {
            val scheme = raw.substringBefore(':').lowercase(Locale.ROOT)
            if (scheme != "http" && scheme != "https") {
                return RemoteDesktopParseResult.Failure(RemoteDesktopError.UnsupportedScheme)
            }
            raw
        } else {
            if (BLOCKED_BARE_SCHEME.containsMatchIn(raw) ||
                WINDOWS_DRIVE.containsMatchIn(raw) ||
                HTTP_COLON_ONLY.containsMatchIn(raw)
            ) {
                return RemoteDesktopParseResult.Failure(RemoteDesktopError.InvalidAddress)
            }
            "http://$raw"
        }

        val parsed = runCatching { URI(candidate) }.getOrNull()
            ?: return RemoteDesktopParseResult.Failure(RemoteDesktopError.InvalidAddress)
        val scheme = parsed.scheme?.lowercase(Locale.ROOT)
        if (scheme != "http" && scheme != "https") {
            return RemoteDesktopParseResult.Failure(RemoteDesktopError.UnsupportedScheme)
        }
        if (!parsed.rawUserInfo.isNullOrEmpty()) {
            return RemoteDesktopParseResult.Failure(RemoteDesktopError.CredentialsNotAllowed)
        }
        val parsedHost = parsed.host
        if (parsedHost.isNullOrBlank()) {
            val error = if (parsed.rawAuthority.isNullOrBlank()) {
                RemoteDesktopError.MissingHost
            } else {
                RemoteDesktopError.InvalidAddress
            }
            return RemoteDesktopParseResult.Failure(error)
        }
        val host = parsedHost.removePrefix("[").removeSuffix("]").lowercase(Locale.ROOT)
        val explicitPort = parsed.port != -1
        if (explicitPort && parsed.port !in 1..65535) {
            return RemoteDesktopParseResult.Failure(RemoteDesktopError.InvalidPort)
        }
        val port = if (explicitPort) parsed.port else viewerPort(scheme)

        val typedToken = token.trim()
        if (typedToken.isNotEmpty() && !TOKEN_CHARS.matches(typedToken)) {
            return RemoteDesktopParseResult.Failure(RemoteDesktopError.InvalidToken)
        }

        var path = parsed.rawPath.orEmpty().ifEmpty { "/" }
        var query = parsed.rawQuery
        if (typedToken.isNotEmpty()) {
            if (PATH_TOKEN.matches(path)) {
                path = "/t/${encodePathToken(typedToken)}"
                query = removeQueryParam(query, "token")
            } else if (path == "/" && SHORT_TOKEN.matches(typedToken)) {
                path = "/t/${encodePathToken(typedToken)}"
                query = removeQueryParam(query, "token")
            } else {
                query = setQueryParam(query, "token", typedToken)
            }
        }

        val finalToken = readToken(path, query)
        val url = buildUrl(scheme, host, port, path, query)
        return RemoteDesktopParseResult.Success(
            RemoteDesktopTarget(
                url = url,
                scheme = scheme,
                host = host,
                port = port,
                token = finalToken,
            ),
        )
    }

    /**
     * 由当前会话的本机虚拟地址（`ip/prefix`）构造可访问范围。
     * 未连接、地址或前缀非法、或前缀为 0（等于放行全网）时返回 null。
     */
    fun lanScope(
        localCidr: String,
        nodeNames: Collection<String>,
        nodeIps: Collection<String>,
    ): RemoteLanScope? {
        val raw = localCidr.trim()
        val slash = raw.indexOf('/')
        if (slash <= 0 || slash != raw.lastIndexOf('/')) return null
        val prefix = raw.substring(slash + 1).toIntOrNull() ?: return null
        if (prefix !in 1..32) return null
        val ip = parseIpv4(raw.substring(0, slash)) ?: return null
        val mask = (0xFFFFFFFFL shl (32 - prefix)) and 0xFFFFFFFFL
        val names = nodeNames.asSequence()
            .map { it.trim().trimEnd('.').lowercase(Locale.ROOT) }
            .filter { it.isNotEmpty() }
            .toSet()
        val ips = nodeIps.asSequence()
            .mapNotNull { parseIpv4(it.trim()) }
            .map { ipv4Text(it) }
            .toSet()
        return RemoteLanScope(
            localIp = ipv4Text(ip),
            prefixLength = prefix,
            network = ip and mask,
            mask = mask,
            hostNames = names,
            hostIps = ips,
        )
    }

    /** 只保留本会话的真实设备节点（公共中继没有虚拟地址，不作为远程桌面目标）。 */
    fun lanScope(localCidr: String, nodes: List<NodeRow>): RemoteLanScope? =
        lanScope(
            localCidr = localCidr,
            nodeNames = nodes.filterNot { it.isServer }.map { it.name },
            nodeIps = nodes.map { it.ip },
        )

    /**
     * 校验远程桌面目标是否属于当前 EasyTier 网络。
     * `scope == null` 表示未连接（或只是 SOCKS5 代理模式），一律拒绝。
     */
    fun checkTarget(target: RemoteDesktopTarget, scope: RemoteLanScope?): RemoteDesktopError? {
        if (scope == null) return RemoteDesktopError.NotConnected
        val host = target.host.trimEnd('.').lowercase(Locale.ROOT)
        val ipv4 = parseIpv4(host)
        if (ipv4 != null) {
            if (scope.containsIpv4(ipv4) || host in scope.hostIps) return null
            return RemoteDesktopError.NotInNetwork
        }
        // EasyTier 虚拟网络是 IPv4；IPv6 字面量不在任何虚拟网段内。
        if (host.isEmpty() || host.contains(':')) return RemoteDesktopError.NotInNetwork
        return if (host in scope.hostNames) null else RemoteDesktopError.NotInNetwork
    }

    /**
     * 在页面脚本运行前写入查看器偏好，并隐藏第三方查看器品牌。
     *
     * 懒加载脚本必须通过 WebViewCompat.addDocumentStartJavaScript 注入；不支持该
     * 能力时由 WebViewClient.onPageStarted 做降级注入。
     */
    fun viewerInitScript(prefs: RemoteDesktopPrefs): String {
        val normalized = RemoteDesktopPrefs.normalized(prefs.fpsCap, prefs.dataSaver)
        val fps = normalized.fpsCap
        val saver = normalized.dataSaver
        return """
            (() => {
              const prefs = { fpsCap: $fps, dataSaver: $saver };
              const applyUi = () => {
                if (!document.getElementById('bintier-remote-brand')) {
                  const style = document.createElement('style');
                  style.id = 'bintier-remote-brand';
                  style.textContent =
                    '.connectionBrand{display:none !important;}' +
                    // Android WebView 会把 100dvh 算成 0，避免 TailRemote 的弹出面板被压到只剩边框。
                    'dialog{max-height:calc(100% - 80px) !important;}';
                  (document.head || document.documentElement)?.appendChild(style);
                }
              };
              if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', applyUi);
              else applyUi();

              try {
                const origGetItem = Storage.prototype.getItem;
                Storage.prototype.getItem = function (key) {
                  const value = origGetItem.call(this, key);
                  if (this === window.localStorage && typeof key === 'string' && key.indexOf('tailremote.display.') === 0) {
                    let stored = {};
                    try { stored = JSON.parse(value || '{}') || {}; } catch { stored = {}; }
                    stored.dataSaver = prefs.dataSaver;
                    return JSON.stringify(stored);
                  }
                  return value;
                };
              } catch {}

              try {
                const cap = Number(prefs.fpsCap) || 0;
                if (cap > 0) {
                  const origFetch = window.fetch.bind(window);
                  window.fetch = (input, init) => {
                    try {
                      if (init && typeof init.body === 'string') {
                        const rawUrl = typeof input === 'string' ? input : (input && input.url) || '';
                        const path = new URL(rawUrl, location.href).pathname;
                        const parts = path.split('/');
                        const sessionStream =
                          parts.length === 5 &&
                          parts[1] === 'api' &&
                          parts[2] === 'sessions' &&
                          (parts[4] === 'stream' || parts[4] === 'display');
                        if (path === '/api/offer' || sessionStream) {
                          const body = JSON.parse(init.body);
                          if (body && typeof body.fps === 'number' && body.fps > cap) {
                            body.fps = cap;
                            init = Object.assign({}, init, { body: JSON.stringify(body) });
                          }
                        }
                      }
                    } catch {}
                    return origFetch(input, init);
                  };
                }
              } catch {}
            })();
        """.trimIndent()
    }

    private fun viewerPort(scheme: String): Int =
        if (scheme == "https") HTTPS_VIEWER_PORT else HTTP_VIEWER_PORT

    private fun readToken(path: String, query: String?): String? {
        val pathMatch = READ_PATH_TOKEN.matchEntire(path)
        if (pathMatch != null) {
            val raw = pathMatch.groupValues[1]
            return runCatching {
                URLDecoder.decode(raw.replace("+", "%2B"), "UTF-8")
            }.getOrDefault(raw).takeIf { it.isNotEmpty() }
        }
        return queryPairs(query)
            .firstOrNull { it.first == "token" }
            ?.second
            ?.takeIf { it.isNotEmpty() }
    }

    private fun queryPairs(rawQuery: String?): List<Pair<String, String>> {
        if (rawQuery.isNullOrEmpty()) return emptyList()
        return rawQuery.split('&')
            .filter { it.isNotEmpty() }
            .map { part ->
                val index = part.indexOf('=')
                val rawKey = if (index >= 0) part.substring(0, index) else part
                val rawValue = if (index >= 0) part.substring(index + 1) else ""
                decodeQueryPart(rawKey) to decodeQueryPart(rawValue)
            }
    }

    private fun removeQueryParam(rawQuery: String?, name: String): String? {
        if (rawQuery.isNullOrEmpty()) return null
        val kept = rawQuery.split('&').filterNot { part ->
            val index = part.indexOf('=')
            val rawKey = if (index >= 0) part.substring(0, index) else part
            decodeQueryPart(rawKey) == name
        }
        return kept.joinToString("&").takeIf { it.isNotEmpty() }
    }

    private fun setQueryParam(rawQuery: String?, name: String, value: String): String? {
        val kept = removeQueryParam(rawQuery, name)
        val encoded = encodeQueryPart(value)
        return if (kept.isNullOrEmpty()) "$name=$encoded" else "$kept&$name=$encoded"
    }

    private fun decodeQueryPart(value: String): String =
        runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)

    private fun encodePathToken(token: String): String =
        URLEncoder.encode(token, "UTF-8").replace("+", "%20")

    private fun encodeQueryPart(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun buildUrl(
        scheme: String,
        host: String,
        port: Int,
        path: String,
        query: String?,
    ): String {
        val authorityHost = if (host.contains(':')) "[$host]" else host
        val authority = if (port == standardPort(scheme)) authorityHost else "$authorityHost:$port"
        return buildString {
            append(scheme).append("://").append(authority).append(path)
            if (!query.isNullOrEmpty()) append('?').append(query)
        }
    }
}

private fun parseIpv4(value: String): Long? {
    val parts = value.split('.')
    if (parts.size != 4) return null
    var result = 0L
    for (part in parts) {
        if (part.isEmpty() || part.length > 3) return null
        if (part.any { it !in '0'..'9' }) return null
        // 拒绝 010 这类前导零写法，避免被系统按八进制解析。
        if (part.length > 1 && part[0] == '0') return null
        val octet = part.toIntOrNull() ?: return null
        if (octet !in 0..255) return null
        result = (result shl 8) or octet.toLong()
    }
    return result
}

private fun ipv4Text(value: Long): String =
    "${(value shr 24) and 0xFF}.${(value shr 16) and 0xFF}.${(value shr 8) and 0xFF}.${value and 0xFF}"

private fun standardPort(scheme: String): Int = if (scheme == "https") 443 else 80

private fun remoteOrigin(scheme: String, host: String, port: Int): String {
    val authorityHost = if (host.contains(':')) "[$host]" else host
    val portPart = if (port == standardPort(scheme)) "" else ":$port"
    return "$scheme://$authorityHost$portPart"
}
