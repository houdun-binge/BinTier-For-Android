package dev.bintier.android

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

enum class ScreenShareError {
    NotConnected,
    ProjectionDenied,
    PortUnavailable,
    CaptureFailed,
    ServiceStartFailed,
}

/** 本机屏幕共享的进程内状态。口令只活到本次共享结束，不写入配置或日志。 */
data class ScreenShareState(
    val active: Boolean = false,
    val port: Int = 0,
    val token: String = "",
    val addresses: List<RemoteShareAddress> = emptyList(),
    val controlEnabled: Boolean = false,
    val accessibilityEnabled: Boolean = false,
    val viewers: Int = 0,
    val error: ScreenShareError? = null,
) {
    override fun toString(): String =
        "ScreenShareState(active=$active, port=$port, controlEnabled=$controlEnabled, " +
            "accessibilityEnabled=$accessibilityEnabled, viewers=$viewers, error=$error)"

    fun links(): List<RemoteShareLink> =
        addresses.map { RemoteShareLink(it, RemoteShareLinks.link(it.ip, port, token)) }
}

data class RemoteShareAddress(
    val interfaceName: String,
    val ip: String,
)

data class RemoteShareLink(
    val address: RemoteShareAddress,
    val url: String,
) {
    override fun toString(): String =
        "RemoteShareLink(interface=${address.interfaceName}, portUrlHidden=true)"
}

object RemoteShareToken {
    private const val LENGTH = 6
    private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    fun generate(random: SecureRandom = SecureRandom()): String = buildString(LENGTH) {
        repeat(LENGTH) {
            append(ALPHABET[random.nextInt(ALPHABET.length)])
        }
    }

    fun constantTimeEquals(expected: String, actual: String): Boolean =
        MessageDigest.isEqual(
            expected.toByteArray(StandardCharsets.UTF_8),
            actual.toByteArray(StandardCharsets.UTF_8),
        )
}

object RemoteShareAuth {
    const val COOKIE_NAME = "bintier_share"
    private const val SESSION_BYTES = 32

    fun generateSessionId(random: SecureRandom = SecureRandom()): String {
        val bytes = ByteArray(SESSION_BYTES)
        random.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun setCookieHeader(sessionId: String): String =
        "$COOKIE_NAME=$sessionId; Path=/; HttpOnly; SameSite=Lax"

    fun hasValidSession(cookieHeader: String?, sessionId: String): Boolean {
        val value = cookieValue(cookieHeader, COOKIE_NAME) ?: return false
        return RemoteShareToken.constantTimeEquals(sessionId, value)
    }

    fun cookieValue(cookieHeader: String?, name: String): String? {
        if (cookieHeader.isNullOrBlank()) return null
        val prefix = "$name="
        return cookieHeader.split(';')
            .map { it.trim() }
            .firstOrNull { it.startsWith(prefix) }
            ?.substring(prefix.length)
            ?.takeIf { it.isNotEmpty() }
    }
}

object RemoteShareLinks {
    fun link(host: String, port: Int, token: String): String {
        val authority = if (host.contains(':')) "[$host]" else host
        return "http://$authority:$port/t/$token"
    }
}

/** 只为局域网 / EasyTier 私有地址提供共享，拒绝意外落到公网网卡上的连接。 */
object RemoteShareAddressPolicy {
    fun allows(address: InetAddress): Boolean = when (address) {
        is Inet4Address -> {
            val bytes = address.address
            val first = bytes[0].toInt() and 0xFF
            val second = bytes[1].toInt() and 0xFF
            when {
                first == 127 -> true
                first == 10 -> true
                first == 172 && second in 16..31 -> true
                first == 192 && second == 168 -> true
                first == 100 && second in 64..127 -> true
                else -> false
            }
        }
        is Inet6Address -> address.isLoopbackAddress || (address.address[0].toInt() and 0xFE) == 0xFC
        else -> false
    }
}

class RemoteShareHttpException(
    val status: Int,
    message: String,
) : Exception(message)

data class RemoteShareRequest(
    val method: String,
    val path: String,
    val query: String?,
    val headers: Map<String, String>,
    val body: ByteArray,
) {
    fun header(name: String): String? = headers[name.lowercase(Locale.ROOT)]
}

/** 自有的最小 HTTP/1.1 请求解析器：一条连接只处理一个请求，拒绝分块传输和超大正文。 */
object RemoteShareProtocol {
    const val MAX_HEADER_BYTES = 16 * 1024
    const val MAX_BODY_BYTES = 16 * 1024

    private val json = Json { ignoreUnknownKeys = true }
    private val allowedMethods = setOf("GET", "POST")

    fun readRequest(input: InputStream): RemoteShareRequest? {
        val headerBytes = readHeader(input) ?: return null
        val headerText = String(headerBytes, StandardCharsets.ISO_8859_1)
        val lines = headerText.split("\r\n")
        val requestLine = lines.firstOrNull().orEmpty()
        val parts = requestLine.split(' ')
        if (parts.size != 3 || !parts[2].startsWith("HTTP/")) {
            throw RemoteShareHttpException(400, "Malformed request line")
        }
        val method = parts[0].uppercase(Locale.ROOT)
        if (method !in allowedMethods) {
            throw RemoteShareHttpException(405, "Method not allowed")
        }
        val target = parts[1]
        if (!target.startsWith('/') || target.any { it.code < 0x20 }) {
            throw RemoteShareHttpException(400, "Invalid request target")
        }

        val headers = linkedMapOf<String, String>()
        for (line in lines.drop(1)) {
            if (line.isEmpty()) continue
            val colon = line.indexOf(':')
            if (colon <= 0) throw RemoteShareHttpException(400, "Malformed header")
            val name = line.substring(0, colon).trim().lowercase(Locale.ROOT)
            if (name.isEmpty() || name.any { !(it in 'a'..'z' || it in '0'..'9' || it == '-') }) {
                throw RemoteShareHttpException(400, "Malformed header name")
            }
            val value = line.substring(colon + 1).trim()
            headers[name] = headers[name]?.let { "$it, $value" } ?: value
        }
        if (headers.containsKey("transfer-encoding")) {
            throw RemoteShareHttpException(400, "Chunked bodies are not supported")
        }
        val contentLength = headers["content-length"]?.let {
            it.toIntOrNull() ?: throw RemoteShareHttpException(400, "Invalid Content-Length")
        } ?: 0
        if (contentLength < 0) {
            throw RemoteShareHttpException(400, "Invalid Content-Length")
        }
        if (contentLength > MAX_BODY_BYTES) {
            throw RemoteShareHttpException(413, "Request body too large")
        }
        val body = if (contentLength == 0) ByteArray(0) else readExact(input, contentLength)
        val queryIndex = target.indexOf('?')
        val path = if (queryIndex >= 0) target.substring(0, queryIndex) else target
        val query = if (queryIndex >= 0) target.substring(queryIndex + 1) else null
        return RemoteShareRequest(method, path, query, headers, body)
    }

    fun parseInput(raw: String): RemoteControlAction? {
        val obj = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return null
        return when (obj["type"]?.jsonPrimitive?.contentOrNull) {
            "tap" -> {
                val x = numericField(obj, "x") ?: return null
                val y = numericField(obj, "y") ?: return null
                if (!x.isFinite() || !y.isFinite()) return null
                if (x !in 0.0..1.0 || y !in 0.0..1.0) return null
                RemoteControlAction.Tap(x.toFloat(), y.toFloat())
            }
            "swipe" -> {
                val x1 = numericField(obj, "x1") ?: return null
                val y1 = numericField(obj, "y1") ?: return null
                val x2 = numericField(obj, "x2") ?: return null
                val y2 = numericField(obj, "y2") ?: return null
                if (!listOf(x1, y1, x2, y2).all { it.isFinite() && it in 0.0..1.0 }) return null
                val duration = if (obj["durationMs"] == null) {
                    240
                } else {
                    numericField(obj, "durationMs")
                        ?.takeIf { it.isFinite() }
                        ?.roundToInt()
                        ?.coerceIn(20, 2_000)
                        ?: return null
                }
                RemoteControlAction.Swipe(
                    x1 = x1.toFloat(),
                    y1 = y1.toFloat(),
                    x2 = x2.toFloat(),
                    y2 = y2.toFloat(),
                    durationMs = duration,
                )
            }
            "key" -> when (obj["action"]?.jsonPrimitive?.contentOrNull) {
                "back" -> RemoteControlAction.Global(RemoteControlAction.GlobalAction.Back)
                "home" -> RemoteControlAction.Global(RemoteControlAction.GlobalAction.Home)
                "recents" -> RemoteControlAction.Global(RemoteControlAction.GlobalAction.Recents)
                "enter" -> RemoteControlAction.ImeEnter
                else -> null
            }
            "text" -> {
                val primitive = obj["value"] as? JsonPrimitive ?: return null
                if (!primitive.isString) return null
                val value = primitive.content
                if (!RemoteShareText.isAllowed(value)) return null
                RemoteControlAction.Text(value)
            }
            else -> null
        }
    }

    private fun readHeader(input: InputStream): ByteArray? {
        val out = ByteArrayOutputStream(512)
        var matched = 0
        val delimiter = byteArrayOf('\r'.code.toByte(), '\n'.code.toByte(), '\r'.code.toByte(), '\n'.code.toByte())
        while (true) {
            val value = input.read()
            if (value < 0) {
                if (out.size() == 0) return null
                throw RemoteShareHttpException(400, "Incomplete headers")
            }
            out.write(value)
            if (out.size() > MAX_HEADER_BYTES) {
                throw RemoteShareHttpException(431, "Request headers too large")
            }
            if (value == delimiter[matched].toInt()) {
                matched += 1
                if (matched == delimiter.size) return out.toByteArray()
            } else {
                matched = if (value == '\r'.code) 1 else 0
            }
        }
    }

    private fun numericField(obj: JsonObject, name: String): Double? {
        val primitive = obj[name] as? JsonPrimitive ?: return null
        if (primitive.isString) return null
        return primitive.doubleOrNull
    }

    private fun readExact(input: InputStream, length: Int): ByteArray {
        val out = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val read = input.read(out, offset, length - offset)
            if (read < 0) throw RemoteShareHttpException(400, "Incomplete request body")
            offset += read
        }
        return out
    }
}

/** 远程文字输入只做内存传递，不写入日志或配置。 */
object RemoteShareText {
    const val MAX_CODE_POINTS = 2048

    fun isAllowed(value: String): Boolean {
        if (value.codePointCount(0, value.length) > MAX_CODE_POINTS) return false
        return value.none { it == '\u0000' }
    }
}

sealed interface RemoteControlAction {
    data class Tap(val x: Float, val y: Float) : RemoteControlAction

    data class Swipe(
        val x1: Float,
        val y1: Float,
        val x2: Float,
        val y2: Float,
        val durationMs: Int,
    ) : RemoteControlAction

    data class Global(val action: GlobalAction) : RemoteControlAction

    /** 覆盖写入当前焦点输入框；空字符串用于清空。 */
    data class Text(val value: String) : RemoteControlAction {
        override fun toString(): String = "Text(length=${value.length})"
    }

    /** 触发当前焦点输入框的输入法动作（回车/发送/搜索）。 */
    data object ImeEnter : RemoteControlAction

    enum class GlobalAction {
        Back,
        Home,
        Recents,
    }
}

data class RemoteShareCaptureSize(
    val width: Int,
    val height: Int,
)

object RemoteShareCaptureSizes {
    const val MAX_LONG_SIDE = 1920

    fun fit(width: Int, height: Int, maxLongSide: Int = MAX_LONG_SIDE): RemoteShareCaptureSize {
        require(width > 0 && height > 0) { "width and height must be positive" }
        require(maxLongSide > 0) { "maxLongSide must be positive" }
        val scale = minOf(1.0, maxLongSide.toDouble() / max(width, height))
        return RemoteShareCaptureSize(
            width = max(1, (width * scale).roundToInt()),
            height = max(1, (height * scale).roundToInt()),
        )
    }
}
