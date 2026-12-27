package dev.bintier.android

import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.net.InetAddress
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteShareTest {

    @Test
    fun `tokens and session ids are URL safe and unpredictable in length`() {
        val token = RemoteShareToken.generate()
        val session = RemoteShareAuth.generateSessionId()

        assertEquals(6, token.length)
        assertTrue(token.all { it.isDigit() || it in 'A'..'Z' })
        assertTrue(session.length >= 40)
        assertTrue(session.all { it.isLetterOrDigit() || it == '-' || it == '_' })
    }

    @Test
    fun `share links put the one-time token in a short path`() {
        assertEquals(
            "http://10.126.126.2:7444/t/ABC234",
            RemoteShareLinks.link("10.126.126.2", 7444, "ABC234"),
        )
    }

    @Test
    fun `session cookie is HttpOnly and not persisted`() {
        val cookie = RemoteShareAuth.setCookieHeader("session-value")

        assertTrue(cookie.contains("bintier_share=session-value"))
        assertTrue(cookie.contains("HttpOnly"))
        assertFalse(cookie.contains("Max-Age"))
        assertFalse(cookie.contains("Expires"))
        assertTrue(
            RemoteShareAuth.hasValidSession(
                "other=1; bintier_share=session-value; another=2",
                "session-value",
            ),
        )
        assertFalse(RemoteShareAuth.hasValidSession("bintier_share=wrong", "session-value"))
    }

    @Test
    fun `request parser reads headers and body and rejects oversized bodies`() {
        val body = """{"type":"tap","x":0.5,"y":0.5}"""
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        val raw = (
            "POST /api/input HTTP/1.1\r\n" +
                "Host: phone\r\n" +
                "Content-Length: ${bytes.size}\r\n\r\n" +
                body
            ).toByteArray(StandardCharsets.UTF_8)
        val request = RemoteShareProtocol.readRequest(ByteArrayInputStream(raw))

        assertNotNull(request)
        assertEquals("POST", request!!.method)
        assertEquals("/api/input", request.path)
        assertEquals(body, String(request.body, StandardCharsets.UTF_8))

        val tooLarge = (
            "POST / HTTP/1.1\r\n" +
                "Content-Length: ${RemoteShareProtocol.MAX_BODY_BYTES + 1}\r\n\r\n"
            ).toByteArray(StandardCharsets.UTF_8)
        val error = runCatching {
            RemoteShareProtocol.readRequest(ByteArrayInputStream(tooLarge))
        }.exceptionOrNull()
        assertTrue(error is RemoteShareHttpException)
        assertEquals(413, (error as RemoteShareHttpException).status)
    }

    @Test
    fun `input parser validates normalized coordinates and clamps swipe duration`() {
        assertEquals(
            RemoteControlAction.Tap(0.25f, 0.75f),
            RemoteShareProtocol.parseInput("""{"type":"tap","x":0.25,"y":0.75}"""),
        )
        assertNull(RemoteShareProtocol.parseInput("""{"type":"tap","x":1.01,"y":0.5}"""))
        assertNull(RemoteShareProtocol.parseInput("""{"type":"tap","x":"0.5","y":0.5}"""))
        assertEquals(
            RemoteControlAction.Swipe(0.1f, 0.2f, 0.8f, 0.9f, 2_000),
            RemoteShareProtocol.parseInput(
                """{"type":"swipe","x1":0.1,"y1":0.2,"x2":0.8,"y2":0.9,"durationMs":99999}""",
            ),
        )
        assertEquals(
            RemoteControlAction.Global(RemoteControlAction.GlobalAction.Back),
            RemoteShareProtocol.parseInput("""{"type":"key","action":"back"}"""),
        )
        assertNull(RemoteShareProtocol.parseInput("""{"type":"key","action":"power"}"""))
        assertNull(
            RemoteShareProtocol.parseInput(
                """{"type":"swipe","x1":0.1,"y1":0.1,"x2":0.2,"y2":0.2,"durationMs":1e999}""",
            ),
        )
    }

    @Test
    fun `input parser accepts text and ime enter while rejecting malformed text`() {
        assertEquals(
            RemoteControlAction.Text("你好，BinTier 👋\n第二行"),
            RemoteShareProtocol.parseInput("""{"type":"text","value":"你好，BinTier 👋\n第二行"}"""),
        )
        assertEquals(
            RemoteControlAction.Text(""),
            RemoteShareProtocol.parseInput("""{"type":"text","value":""}"""),
        )
        assertEquals(
            RemoteControlAction.ImeEnter,
            RemoteShareProtocol.parseInput("""{"type":"key","action":"enter"}"""),
        )
        assertNull(RemoteShareProtocol.parseInput("""{"type":"text","value":123}"""))
        assertNull(RemoteShareProtocol.parseInput("""{"type":"text","value":true}"""))
        assertNull(RemoteShareProtocol.parseInput("""{"type":"text","value":null}"""))
        assertNull(RemoteShareProtocol.parseInput("""{"type":"text"}"""))
        assertNull(RemoteShareProtocol.parseInput("{\"type\":\"text\",\"value\":\"\\u0000\"}"))

        val emojiLimit = "😀".repeat(RemoteShareText.MAX_CODE_POINTS)
        assertEquals(
            RemoteControlAction.Text(emojiLimit),
            RemoteShareProtocol.parseInput("""{"type":"text","value":"$emojiLimit"}"""),
        )
        val tooLong = "😀".repeat(RemoteShareText.MAX_CODE_POINTS + 1)
        assertNull(RemoteShareProtocol.parseInput("""{"type":"text","value":"$tooLong"}"""))
    }

    @Test
    fun `capture size keeps aspect ratio and never upscales`() {
        assertEquals(RemoteShareCaptureSize(864, 1920), RemoteShareCaptureSizes.fit(1440, 3200))
        assertEquals(RemoteShareCaptureSize(800, 600), RemoteShareCaptureSizes.fit(800, 600))
    }

    @Test
    fun `address policy accepts only loopback private CGNAT and IPv6 ULA hosts`() {
        listOf("127.0.0.1", "10.126.126.2", "172.20.1.5", "192.168.1.9", "100.64.0.1", "fd00::1")
            .forEach { assertTrue(it, RemoteShareAddressPolicy.allows(InetAddress.getByName(it))) }
        listOf("8.8.8.8", "203.0.114.10", "2001:4860:4860::8888")
            .forEach { assertFalse(it, RemoteShareAddressPolicy.allows(InetAddress.getByName(it))) }
    }

    @Test
    fun `share addresses are empty until an easy tier lan is connected`() {
        assertTrue(RemoteShareNetwork.localIpv4Addresses().isEmpty())
        assertTrue(RemoteShareNetwork.localIpv4Addresses(null).isEmpty())
    }

    @Test
    fun `server rejects peers outside the easy tier virtual lan`() {
        val rejected = CountDownLatch(1)
        val server = RemoteShareServer(
            token = "ABC234",
            preferredPort = 0,
            controlSink = RemoteShareControlSink { true },
            allowClient = { _, remote ->
                val allowed = RemoteDesktop.lanScope("10.126.126.2/24", emptyList(), emptyList())
                    ?.contains(remote) == true
                if (!allowed) rejected.countDown()
                allowed
            },
        )
        server.start()
        try {
            val response = runCatching {
                rawHttp(server.port, "GET / HTTP/1.1\r\nHost: phone\r\n\r\n")
            }.getOrDefault("")
            assertTrue(response.isEmpty())
            assertTrue(rejected.await(2, TimeUnit.SECONDS))
        } finally {
            server.close()
        }
    }

    @Test
    fun `server authenticates then gates input and streams the latest frame`() {
        val actions = mutableListOf<RemoteControlAction>()
        val viewerLatch = CountDownLatch(1)
        val closedViewerLatch = CountDownLatch(1)
        val viewers = AtomicInteger(0)
        val server = RemoteShareServer(
            token = "ABC234",
            preferredPort = 0,
            controlSink = RemoteShareControlSink { action ->
                actions += action
                true
            },
            onViewersChanged = { count ->
                viewers.set(count)
                if (count > 0) viewerLatch.countDown()
                if (count == 0) closedViewerLatch.countDown()
            },
        )
        server.start()
        try {
            val port = server.port
            assertTrue(rawHttp(port, "GET / HTTP/1.1\r\nHost: phone\r\n\r\n").startsWith("HTTP/1.1 401"))
            assertTrue(
                rawHttp(port, "GET /t/WRONG1 HTTP/1.1\r\nHost: phone\r\n\r\n")
                    .startsWith("HTTP/1.1 401"),
            )

            val auth = rawHttp(port, "GET /t/ABC234 HTTP/1.1\r\nHost: phone\r\n\r\n")
            assertTrue(auth.startsWith("HTTP/1.1 302"))
            val cookie = auth.lines()
                .first { it.startsWith("Set-Cookie:", ignoreCase = true) }
                .substringAfter(':')
                .trim()
                .substringBefore(';')

            val root = rawHttp(
                port,
                "GET / HTTP/1.1\r\nHost: phone\r\nCookie: $cookie\r\n\r\n",
            )
            assertTrue(root.startsWith("HTTP/1.1 200"))
            assertTrue(root.contains("BinTier"))
            assertFalse(root.contains("ABC234"))

            val body = """{"type":"tap","x":0.5,"y":0.5}"""
            val denied = rawHttp(
                port,
                "POST /api/input HTTP/1.1\r\nHost: phone\r\nCookie: $cookie\r\n" +
                    "Content-Type: application/json\r\n" +
                    "Content-Length: ${body.toByteArray(StandardCharsets.UTF_8).size}\r\n\r\n$body",
            )
            assertTrue(denied.startsWith("HTTP/1.1 403"))
            assertTrue(actions.isEmpty())

            server.setControlEnabled(true)
            val accepted = rawHttp(
                port,
                "POST /api/input HTTP/1.1\r\nHost: phone\r\nCookie: $cookie\r\n" +
                    "Content-Type: application/json\r\n" +
                    "Content-Length: ${body.toByteArray(StandardCharsets.UTF_8).size}\r\n\r\n$body",
            )
            assertTrue(accepted.startsWith("HTTP/1.1 202"))
            assertEquals(listOf(RemoteControlAction.Tap(0.5f, 0.5f)), actions)

            val textBody = """{"type":"text","value":"hello BinTier"}"""
            val textAccepted = rawHttp(
                port,
                "POST /api/input HTTP/1.1\r\nHost: phone\r\nCookie: $cookie\r\n" +
                    "Content-Type: application/json\r\n" +
                    "Content-Length: ${textBody.toByteArray(StandardCharsets.UTF_8).size}\r\n\r\n$textBody",
            )
            assertTrue(textAccepted.startsWith("HTTP/1.1 202"))
            assertEquals(
                listOf(
                    RemoteControlAction.Tap(0.5f, 0.5f),
                    RemoteControlAction.Text("hello BinTier"),
                ),
                actions,
            )

            server.publishFrame(byteArrayOf(1, 2, 3), 100, 200)
            Socket("127.0.0.1", port).use { socket ->
                socket.soTimeout = 3_000
                socket.getOutputStream().write(
                    "GET /stream HTTP/1.1\r\nHost: phone\r\nCookie: $cookie\r\n\r\n"
                        .toByteArray(StandardCharsets.ISO_8859_1),
                )
                socket.getOutputStream().flush()
                val input = BufferedInputStream(socket.getInputStream())
                val streamHeaders = readThrough(input, "\r\n\r\n")
                assertTrue(streamHeaders.contains("multipart/x-mixed-replace"))
                val partHeaders = readThrough(input, "\r\n\r\n")
                assertTrue(partHeaders.contains("Content-Type: image/jpeg"))
                assertTrue(partHeaders.contains("Content-Length: 3"))
                assertEquals(1, input.read())
                assertEquals(2, input.read())
                assertEquals(3, input.read())
                assertTrue(viewerLatch.await(2, TimeUnit.SECONDS))
            }
        } finally {
            server.close()
        }
        assertTrue(closedViewerLatch.await(2, TimeUnit.SECONDS))
        assertEquals(0, viewers.get())
    }

    private fun rawHttp(port: Int, request: String): String {
        Socket("127.0.0.1", port).use { socket ->
            socket.soTimeout = 3_000
            socket.getOutputStream().write(request.toByteArray(StandardCharsets.ISO_8859_1))
            socket.getOutputStream().flush()
            return socket.getInputStream().readBytes().toString(StandardCharsets.UTF_8)
        }
    }

    private fun readThrough(input: BufferedInputStream, marker: String): String {
        val out = StringBuilder()
        while (!out.endsWith(marker)) {
            val value = input.read()
            if (value < 0) break
            out.append(value.toChar())
        }
        return out.toString()
    }
}
