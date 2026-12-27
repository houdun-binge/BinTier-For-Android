package dev.bintier.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteDesktopTest {

    private fun parse(input: String, token: String = ""): RemoteDesktopTarget =
        (RemoteDesktop.parseTarget(input, token) as RemoteDesktopParseResult.Success).target

    private fun error(input: String, token: String = ""): RemoteDesktopError =
        (RemoteDesktop.parseTarget(input, token) as RemoteDesktopParseResult.Failure).error

    @Test
    fun `bare IP gets HTTP and the default direct port`() {
        val target = parse("192.168.1.20")
        assertEquals("http://192.168.1.20:7444/", target.url)
        assertEquals("192.168.1.20", target.host)
        assertEquals(7444, target.port)
        assertNull(target.token)
    }

    @Test
    fun `explicit port is preserved`() {
        assertEquals("http://192.168.1.20:17444/", parse("192.168.1.20:17444").url)
    }

    @Test
    fun `short token share links keep their path`() {
        val target = parse("http://192.168.1.20:7444/t/A3K9M7")
        assertEquals("http://192.168.1.20:7444/t/A3K9M7", target.url)
        assertEquals("A3K9M7", target.token)
    }

    @Test
    fun `long token share links use the query parameter`() {
        val token = "0123456789abcdef0123456789abcdef"
        val target = parse("http://192.168.1.20:7444/?token=$token")
        assertEquals("http://192.168.1.20:7444/?token=$token", target.url)
        assertEquals(token, target.token)
    }

    @Test
    fun `https without a port defaults to 7443`() {
        val target = parse("https://machine.ts.net")
        assertEquals("https://machine.ts.net:7443/", target.url)
        assertEquals(7443, target.port)
    }

    @Test
    fun `manual short token becomes a path token`() {
        val target = parse("192.168.1.20", "A3K9M7")
        assertEquals("http://192.168.1.20:7444/t/A3K9M7", target.url)
        assertEquals("A3K9M7", target.token)
    }

    @Test
    fun `manual long token becomes a query token`() {
        val token = "0123456789abcdef0123456789abcdef"
        assertEquals(
            "https://machine.ts.net:7443/?token=$token",
            parse("https://machine.ts.net:7443", token).url,
        )
    }

    @Test
    fun `display path is kept and receives a query token`() {
        assertEquals(
            "http://192.168.1.20:7444/display/living-room?token=A3K9M7",
            parse("http://192.168.1.20:7444/display/living-room", "A3K9M7").url,
        )
    }

    @Test
    fun `typed token replaces an existing token and preserves other parameters`() {
        val target = parse(
            "http://192.168.1.20:7444/display/living-room?quality=high&token=OLD123",
            "NEW123",
        )
        assertEquals(
            "http://192.168.1.20:7444/display/living-room?quality=high&token=NEW123",
            target.url,
        )
        assertEquals("NEW123", target.token)
    }

    @Test
    fun `explicit standard port is not overwritten`() {
        val target = parse("http://192.168.1.20:80")
        assertEquals("http://192.168.1.20/", target.url)
        assertEquals(80, target.port)
        assertEquals("http://192.168.1.20", target.origin)
    }

    @Test
    fun `IPv6 hosts keep brackets in URLs and origins`() {
        val target = parse("http://[fe80::1]:7444/t/ABC123")
        assertEquals("fe80::1", target.host)
        assertEquals("http://[fe80::1]:7444/t/ABC123", target.url)
        assertEquals("http://[fe80::1]:7444", target.origin)
        assertTrue(target.allows("http://[fe80::1]:7444/display/1"))
    }

    @Test
    fun `blank input is rejected`() {
        assertEquals(RemoteDesktopError.EmptyInput, error("   "))
    }

    @Test
    fun `non-http schemes are rejected`() {
        assertEquals(RemoteDesktopError.InvalidAddress, error("javascript:alert(1)"))
        assertEquals(RemoteDesktopError.UnsupportedScheme, error("file:///C:/Windows/win.ini"))
        assertEquals(RemoteDesktopError.UnsupportedScheme, error("ftp://host/x"))
    }

    @Test
    fun `credentials are rejected`() {
        assertEquals(
            RemoteDesktopError.CredentialsNotAllowed,
            error("http://user:pass@192.168.1.20:7444"),
        )
    }

    @Test
    fun `invalid ports and tokens are rejected`() {
        assertEquals(RemoteDesktopError.InvalidPort, error("http://192.168.1.20:99999"))
        assertEquals(RemoteDesktopError.InvalidToken, error("192.168.1.20", "bad token!"))
    }

    @Test
    fun `viewer may stay on the same origin only`() {
        val target = parse("http://192.168.1.20:7444/t/ABC123")
        assertTrue(target.allows("http://192.168.1.20:7444/"))
        assertTrue(target.allows("http://192.168.1.20:7444/display/desk"))
        assertTrue(target.allows("about:blank"))
        assertFalse(target.allows("https://192.168.1.20:7444/"))
        assertFalse(target.allows("http://192.168.1.20:7445/"))
        assertFalse(target.allows("http://192.168.1.21:7444/"))
        assertFalse(target.allows("file:///sdcard/index.html"))
    }

    @Test
    fun `viewer preferences normalize unsupported frame caps`() {
        assertEquals(RemoteDesktopPrefs(0, false), RemoteDesktopPrefs.normalized(45, false))
        assertEquals(RemoteDesktopPrefs(60, true), RemoteDesktopPrefs.normalized(60, true))
        assertEquals(RemoteDesktopPrefs(120, false), RemoteDesktopPrefs.normalized(120, false))
    }

    @Test
    fun `init script carries prefs and hides the upstream brand`() {
        val script = RemoteDesktop.viewerInitScript(RemoteDesktopPrefs(60, true))
        assertTrue(script.contains("fpsCap: 60"))
        assertTrue(script.contains("dataSaver: true"))
        assertTrue(script.contains(".connectionBrand"))
        assertTrue(script.contains("tailremote.display."))
        assertTrue(script.contains("dialog{max-height:calc(100% - 80px) !important;}"))
    }

    @Test
    fun `target and session string forms do not expose the access code`() {
        val token = "A3K9M7"
        val target = parse("http://192.168.1.20:7444/t/$token")
        val session = RemoteDesktopSession(target, RemoteDesktopPrefs(60, false))

        assertFalse(target.toString().contains(token))
        assertFalse(target.toString().contains("7444/t/"))
        assertFalse(session.toString().contains(token))
        assertFalse(session.toString().contains("7444/t/"))
    }

    @Test
    fun `lan scope rejects missing, invalid, or zero-length tunnel prefixes`() {
        assertNull(RemoteDesktop.lanScope("", emptyList(), emptyList()))
        assertNull(RemoteDesktop.lanScope("10.126.126.2", emptyList(), emptyList()))
        assertNull(RemoteDesktop.lanScope("10.126.126.2/33", emptyList(), emptyList()))
        assertNull(RemoteDesktop.lanScope("0.0.0.0/0", emptyList(), emptyList()))
        assertNull(RemoteDesktop.lanScope("10.126.126.999/24", emptyList(), emptyList()))
        assertNull(RemoteDesktop.lanScope("10.126.126.2/24/24", emptyList(), emptyList()))
    }

    @Test
    fun `lan scope exposes the network cidr and matches only its ipv4 range`() {
        val scope = RemoteDesktop.lanScope("10.126.126.2/24", emptyList(), emptyList())
        assertNotNull(scope)
        assertEquals("10.126.126.0/24", scope!!.cidr)
        assertTrue(scope.contains(java.net.InetAddress.getByName("10.126.126.1")))
        assertTrue(scope.contains(java.net.InetAddress.getByName("10.126.126.254")))
        assertFalse(scope.contains(java.net.InetAddress.getByName("10.126.127.1")))
        assertFalse(scope.contains(java.net.InetAddress.getByName("192.168.1.5")))
        assertFalse(scope.contains(java.net.InetAddress.getByName("fd00::1")))
    }

    @Test
    fun `target check requires a connected scope and an address in the virtual lan`() {
        val scope = RemoteDesktop.lanScope(
            localCidr = "10.126.126.2/24",
            nodeNames = listOf("desktop"),
            nodeIps = listOf("10.126.126.1"),
        )
        assertEquals(
            RemoteDesktopError.NotConnected,
            RemoteDesktop.checkTarget(parse("http://10.126.126.1:7444/t/ABC123"), null),
        )
        assertNull(RemoteDesktop.checkTarget(parse("http://10.126.126.9:7444/t/ABC123"), scope))
        assertNull(RemoteDesktop.checkTarget(parse("http://desktop"), scope))
        assertEquals(
            RemoteDesktopError.NotInNetwork,
            RemoteDesktop.checkTarget(parse("http://10.126.127.9"), scope),
        )
        assertEquals(
            RemoteDesktopError.NotInNetwork,
            RemoteDesktop.checkTarget(parse("http://192.168.1.20"), scope),
        )
        assertEquals(
            RemoteDesktopError.NotInNetwork,
            RemoteDesktop.checkTarget(parse("http://8.8.8.8"), scope),
        )
        assertEquals(
            RemoteDesktopError.NotInNetwork,
            RemoteDesktop.checkTarget(parse("http://other-host"), scope),
        )
        assertEquals(
            RemoteDesktopError.NotInNetwork,
            RemoteDesktop.checkTarget(parse("http://[fd00::1]:7444"), scope),
        )
    }

    @Test
    fun `session node addresses outside the subnet remain valid targets`() {
        val scope = RemoteDesktop.lanScope(
            localCidr = "10.126.126.2/24",
            nodeNames = emptyList(),
            nodeIps = listOf("192.168.50.10"),
        )
        assertNull(RemoteDesktop.checkTarget(parse("http://192.168.50.10"), scope))
        assertEquals(
            RemoteDesktopError.NotInNetwork,
            RemoteDesktop.checkTarget(parse("http://192.168.50.11"), scope),
        )
    }
}
