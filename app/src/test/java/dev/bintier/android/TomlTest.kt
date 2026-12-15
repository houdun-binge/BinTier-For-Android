package dev.bintier.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 配置生成/解析是纯逻辑，放在 JVM 测试里守住邀请分享与编辑保存的往返。 */
class TomlTest {

    @Test
    fun `renderToml keeps identity peers and proxy mode`() {
        val toml = Invite.renderToml(
            hostname = "phone",
            networkName = "家庭网络",
            secret = "s3cret",
            dhcp = true,
            ipv4 = "",
            peers = listOf("tcp://relay.example.com:11010"),
            listenPort = null,
            proxies = emptyList(),
            socks5Port = 1080,
        )

        assertTrue(toml.contains("network_name = \"家庭网络\""))
        assertTrue(toml.contains("network_secret = \"s3cret\""))
        assertTrue(toml.contains("socks5 = 1080"))
        assertTrue(toml.contains("uri = \"tcp://relay.example.com:11010\""))
        assertEquals(1080, Invite.socks5Port(toml))
    }

    @Test
    fun `render then parse round trips editable fields`() {
        val toml = Invite.renderToml(
            hostname = "phone",
            networkName = "工作室",
            secret = "abc",
            dhcp = false,
            ipv4 = "10.126.126.8",
            peers = listOf("udp://relay.example.com:11010"),
            listenPort = 11223,
            proxies = listOf("192.168.1.0/24"),
        )

        val draft = InstanceToml.parse(toml)
        assertEquals("phone", draft.hostname)
        assertEquals("工作室", draft.networkName)
        assertEquals("abc", draft.secret)
        assertEquals("10.126.126.8", draft.ipv4)
        assertEquals(listOf("udp://relay.example.com:11010"), draft.peers)
        assertEquals(listOf("192.168.1.0/24"), draft.proxies)
        assertEquals(11223, draft.udpPort)

        val reparsed = InstanceToml.parse(InstanceToml.render(draft))
        assertEquals(draft.hostname, reparsed.hostname)
        assertEquals(draft.networkName, reparsed.networkName)
        assertEquals(draft.secret, reparsed.secret)
        assertEquals(draft.peers, reparsed.peers)
        assertEquals(draft.proxies, reparsed.proxies)
    }

    @Test
    fun `network name is extracted from rendered toml`() {
        val toml = Invite.renderToml(
            hostname = "phone",
            networkName = "测试网络",
            secret = "",
            dhcp = true,
            ipv4 = "",
            peers = emptyList(),
            listenPort = null,
            proxies = emptyList(),
        )
        assertEquals("测试网络", Invite.networkNameOf(toml))
        assertNotNull(InstanceToml.parse(toml))
    }

    @Test
    fun `network name is null when missing or blank and literal placeholder is preserved`() {
        assertNull(Invite.networkNameOf("instance_name = \"android\""))
        assertNull(Invite.networkNameOf("[network_identity]\nnetwork_name = \"\""))
        // 用户真的把网络起名为「未知网络」时，名字必须原样返回而不是被当成缺失。
        val toml = Invite.renderToml(
            hostname = "phone",
            networkName = "未知网络",
            secret = "",
            dhcp = true,
            ipv4 = "",
            peers = emptyList(),
            listenPort = null,
            proxies = emptyList(),
        )
        assertEquals("未知网络", Invite.networkNameOf(toml))
    }

    @Test
    fun `import and share reject blank network names`() {
        assertNull(Invite.toToml("[network_identity]\nnetwork_name = \"\""))
        assertNull(Invite.toToml("[network_identity]\nnetwork_name = \"   \""))
        assertNull(Invite.toLink("[network_identity]\nnetwork_name = \"\""))
        assertNotNull(Invite.toToml("[network_identity]\nnetwork_name = \"未知网络\""))
    }

    @Test
    fun `parse reads keys containing digits`() {
        val toml = """
            instance_name = "android"
            ipv4 = "10.126.126.8"
            socks5 = 1081
            mtu = 1400
            [network_identity]
            network_name = "n"
            [flags]
            enable_ipv6 = true
        """.trimIndent()

        val draft = InstanceToml.parse(toml)
        assertEquals("10.126.126.8", draft.ipv4)
        assertEquals("proxy", draft.kind)
        assertEquals(1081, draft.socks5Port)
        assertEquals(1400, draft.mtu)
        assertEquals(true, draft.flags["enable_ipv6"])
    }
}