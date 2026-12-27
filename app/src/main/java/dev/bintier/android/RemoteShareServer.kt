package dev.bintier.android

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.IOException
import java.net.BindException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadFactory
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

fun interface RemoteShareControlSink {
    fun perform(action: RemoteControlAction): Boolean
}

/** 最新一帧的发布/订阅缓存；慢客户端只拿最新帧，不会累积旧画面。 */
internal class RemoteShareFrameHub {
    data class Frame(
        val sequence: Long,
        val jpeg: ByteArray,
        val width: Int,
        val height: Int,
    )

    private val lock = Object()
    private val closed = AtomicBoolean(false)
    private var latest: Frame? = null
    private var sequence = 0L
    private var subscribers = 0

    fun subscribe(): Long = synchronized(lock) {
        if (closed.get()) return -1L
        subscribers += 1
        val current = latest?.sequence ?: 0L
        if (current > 0L) current - 1L else 0L
    }

    fun unsubscribe() = synchronized(lock) {
        subscribers = (subscribers - 1).coerceAtLeast(0)
        lock.notifyAll()
    }

    fun subscriberCount(): Int = synchronized(lock) { subscribers }

    fun publish(jpeg: ByteArray, width: Int, height: Int) = synchronized(lock) {
        if (closed.get()) return
        sequence += 1
        latest = Frame(sequence, jpeg, width, height)
        lock.notifyAll()
    }

    fun awaitAfter(sequence: Long): Frame? = synchronized(lock) {
        while (!closed.get() && (latest == null || latest!!.sequence <= sequence)) {
            try {
                lock.wait()
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                return null
            }
        }
        if (closed.get()) null else latest
    }

    fun latestSize(): Pair<Int, Int> = synchronized(lock) {
        val frame = latest
        if (frame == null) 0 to 0 else frame.width to frame.height
    }

    fun close() = synchronized(lock) {
        closed.set(true)
        lock.notifyAll()
    }
}

/**
 * 安卓被控端的自有局域网服务。
 *
 * 只提供同源页面、最新帧流、状态查询和受门控的输入接口。口令与 Cookie 仅存在内存中，
 * 服务停止即全部失效。
 */
class RemoteShareServer(
    private val token: String,
    private val preferredPort: Int,
    private val controlSink: RemoteShareControlSink,
    private val onViewersChanged: (Int) -> Unit = {},
    /** 只放行 EasyTier 虚拟局域网内的对端；默认沿用私有地址策略。 */
    private val allowClient: (local: InetAddress, remote: InetAddress) -> Boolean =
        { local, _ -> RemoteShareAddressPolicy.allows(local) },
) : Closeable {
    companion object {
        const val DEFAULT_PORT = 7444
        const val PORT_ATTEMPTS = 10
        private const val MAX_CLIENTS = 24
        private const val STREAM_BOUNDARY = "bintierframe"
    }

    private val hub = RemoteShareFrameHub()
    private val sessionId = RemoteShareAuth.generateSessionId()
    private val controlEnabled = AtomicBoolean(false)
    private val running = AtomicBoolean(false)
    private val clients = ConcurrentHashMap.newKeySet<Socket>()
    private val threadNumber = AtomicInteger(0)
    private val executor = Executors.newFixedThreadPool(
        MAX_CLIENTS,
        ThreadFactory { runnable ->
            Thread(runnable, "bintier-share-http-${threadNumber.incrementAndGet()}").apply {
                isDaemon = true
            }
        },
    )

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var acceptThread: Thread? = null

    val port: Int
        get() = serverSocket?.localPort ?: 0

    fun start() {
        val socket = bind(preferredPort)
        serverSocket = socket
        running.set(true)
        acceptThread = Thread({ acceptLoop(socket) }, "bintier-share-accept").apply {
            isDaemon = true
            start()
        }
    }

    fun setControlEnabled(enabled: Boolean) {
        controlEnabled.set(enabled)
    }

    fun hasViewers(): Boolean = hub.subscriberCount() > 0

    fun publishFrame(jpeg: ByteArray, width: Int, height: Int) {
        if (running.get()) hub.publish(jpeg, width, height)
    }

    override fun close() {
        if (!running.getAndSet(false)) return
        hub.close()
        runCatching { serverSocket?.close() }
        serverSocket = null
        clients.forEach { runCatching { it.close() } }
        clients.clear()
        acceptThread?.interrupt()
        acceptThread = null
        executor.shutdownNow()
        runCatching { executor.awaitTermination(1, TimeUnit.SECONDS) }
    }

    private fun bind(preferred: Int): ServerSocket {
        if (preferred == 0) {
            return ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(0))
            }
        }
        var last: BindException? = null
        val end = minOf(65_535, preferred + PORT_ATTEMPTS - 1)
        for (candidate in preferred..end) {
            try {
                return ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(candidate))
                }
            } catch (error: BindException) {
                last = error
            }
        }
        throw last ?: BindException("No free port")
    }

    private fun acceptLoop(socket: ServerSocket) {
        while (running.get()) {
            val client = try {
                socket.accept()
            } catch (_: IOException) {
                if (running.get()) continue else break
            }
            val allowed = runCatching {
                allowClient(client.localAddress, client.inetAddress)
            }.getOrDefault(false)
            if (!allowed) {
                runCatching { client.close() }
                continue
            }
            clients.add(client)
            try {
                executor.execute { handleClient(client) }
            } catch (_: RejectedExecutionException) {
                clients.remove(client)
                runCatching { client.close() }
            }
        }
    }

    private fun handleClient(client: Socket) {
        try {
            client.tcpNoDelay = true
            client.soTimeout = 10_000
            val input = BufferedInputStream(client.getInputStream())
            val output = BufferedOutputStream(client.getOutputStream(), 64 * 1024)
            val request = try {
                RemoteShareProtocol.readRequest(input)
            } catch (error: RemoteShareHttpException) {
                respondText(output, error.status, error.message.orEmpty())
                return
            } ?: return
            route(client, request, output)
            output.flush()
        } catch (_: IOException) {
            // 客户端断开或服务停止：连接级错误不需要泄露到日志。
        } finally {
            clients.remove(client)
            runCatching { client.close() }
        }
    }

    private fun route(client: Socket, request: RemoteShareRequest, output: BufferedOutputStream) {
        if (request.method == "GET" && request.path.startsWith("/t/")) {
            val supplied = request.path.removePrefix("/t/").removeSuffix("/")
            if (!RemoteShareToken.constantTimeEquals(token, supplied)) {
                respondText(output, 401, "Unauthorized")
                return
            }
            writeResponse(
                output = output,
                status = 302,
                contentType = null,
                body = ByteArray(0),
                extraHeaders = listOf(
                    "Location: /" to null,
                    "Set-Cookie: ${RemoteShareAuth.setCookieHeader(sessionId)}" to null,
                ),
            )
            return
        }

        if (request.path == "/favicon.ico") {
            writeResponse(output, 204, null, ByteArray(0))
            return
        }

        if (!RemoteShareAuth.hasValidSession(request.header("cookie"), sessionId)) {
            respondText(output, 401, "Unauthorized")
            return
        }

        when (request.path) {
            "/" -> {
                if (request.method != "GET") {
                    respondText(output, 405, "Method not allowed")
                    return
                }
                val body = RemoteSharePage.html.toByteArray(StandardCharsets.UTF_8)
                writeResponse(
                    output = output,
                    status = 200,
                    contentType = "text/html; charset=utf-8",
                    body = body,
                    extraHeaders = listOf(
                        "Content-Security-Policy" to
                            "default-src 'none'; img-src 'self'; style-src 'unsafe-inline'; " +
                            "script-src 'unsafe-inline'; connect-src 'self'; " +
                            "base-uri 'none'; form-action 'none'; frame-ancestors 'none'",
                    ),
                )
            }
            "/api/status" -> {
                if (request.method != "GET") {
                    respondText(output, 405, "Method not allowed")
                    return
                }
                val (width, height) = hub.latestSize()
                val viewers = hub.subscriberCount()
                val body = (
                    "{\"controlEnabled\":${controlEnabled.get()}," +
                        "\"width\":$width,\"height\":$height,\"viewers\":$viewers}"
                    ).toByteArray(StandardCharsets.UTF_8)
                writeResponse(output, 200, "application/json; charset=utf-8", body)
            }
            "/api/input" -> {
                if (request.method != "POST") {
                    respondText(output, 405, "Method not allowed")
                    return
                }
                if (!controlEnabled.get()) {
                    respondText(output, 403, "Remote control is disabled")
                    return
                }
                val action = RemoteShareProtocol.parseInput(
                    String(request.body, StandardCharsets.UTF_8),
                )
                if (action == null) {
                    respondText(output, 400, "Invalid input")
                    return
                }
                if (!controlSink.perform(action)) {
                    respondText(output, 409, "Remote control is unavailable")
                    return
                }
                respondText(output, 202, "Accepted")
            }
            "/stream" -> {
                if (request.method != "GET") {
                    respondText(output, 405, "Method not allowed")
                    return
                }
                streamFrames(client, output)
            }
            else -> respondText(output, 404, "Not found")
        }
    }

    private fun streamFrames(client: Socket, output: BufferedOutputStream) {
        client.soTimeout = 0
        val cursor = hub.subscribe()
        if (cursor < 0) return
        onViewersChanged(hub.subscriberCount())
        try {
            val header = (
                "HTTP/1.1 200 OK\r\n" +
                    "Content-Type: multipart/x-mixed-replace; boundary=$STREAM_BOUNDARY\r\n" +
                    "Cache-Control: no-store, no-cache, must-revalidate\r\n" +
                    "Pragma: no-cache\r\n" +
                    "X-Content-Type-Options: nosniff\r\n" +
                    "Connection: close\r\n\r\n"
                ).toByteArray(StandardCharsets.ISO_8859_1)
            output.write(header)
            output.flush()

            var last = cursor
            while (running.get()) {
                val frame = hub.awaitAfter(last) ?: break
                last = frame.sequence
                val part = (
                    "--$STREAM_BOUNDARY\r\n" +
                        "Content-Type: image/jpeg\r\n" +
                        "Content-Length: ${frame.jpeg.size}\r\n" +
                        "Cache-Control: no-store\r\n\r\n"
                    ).toByteArray(StandardCharsets.ISO_8859_1)
                output.write(part)
                output.write(frame.jpeg)
                output.write("\r\n".toByteArray(StandardCharsets.ISO_8859_1))
                output.flush()
            }
        } finally {
            hub.unsubscribe()
            onViewersChanged(hub.subscriberCount())
        }
    }

    private fun respondText(output: BufferedOutputStream, status: Int, message: String) {
        writeResponse(
            output,
            status,
            "text/plain; charset=utf-8",
            message.toByteArray(StandardCharsets.UTF_8),
        )
    }

    private fun writeResponse(
        output: BufferedOutputStream,
        status: Int,
        contentType: String?,
        body: ByteArray,
        extraHeaders: List<Pair<String, String?>> = emptyList(),
    ) {
        val head = buildString {
            append("HTTP/1.1 ").append(status).append(' ').append(statusText(status)).append("\r\n")
            if (contentType != null) append("Content-Type: ").append(contentType).append("\r\n")
            append("Content-Length: ").append(body.size).append("\r\n")
            append("Cache-Control: no-store\r\n")
            append("X-Content-Type-Options: nosniff\r\n")
            append("Referrer-Policy: no-referrer\r\n")
            append("X-Frame-Options: DENY\r\n")
            append("Connection: close\r\n")
            extraHeaders.forEach { (name, value) ->
                append(name)
                if (value != null) append(": ").append(value)
                append("\r\n")
            }
            append("\r\n")
        }.toByteArray(StandardCharsets.ISO_8859_1)
        output.write(head)
        if (body.isNotEmpty()) output.write(body)
        output.flush()
    }

    private fun statusText(status: Int): String = when (status) {
        200 -> "OK"
        202 -> "Accepted"
        204 -> "No Content"
        302 -> "Found"
        400 -> "Bad Request"
        401 -> "Unauthorized"
        403 -> "Forbidden"
        404 -> "Not Found"
        405 -> "Method Not Allowed"
        409 -> "Conflict"
        413 -> "Payload Too Large"
        431 -> "Request Header Fields Too Large"
        else -> "Error"
    }
}
