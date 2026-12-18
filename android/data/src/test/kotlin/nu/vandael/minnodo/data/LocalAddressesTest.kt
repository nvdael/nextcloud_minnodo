package nu.vandael.minnodo.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

/** Which addresses Android counts as the local network (docs/android.md#permissions). */
class LocalAddressesTest {
    private fun isLocal(
        address: String,
        onLink: List<LocalAddresses.Prefix> = emptyList(),
        vpn: Boolean = false,
    ) = LocalAddresses.isLocal(InetAddress.getByName(address), onLink, vpn)

    @Test
    fun `private and link-local addresses are local`() {
        listOf("10.0.2.2", "172.16.0.1", "172.31.255.254", "192.168.1.10", "169.254.3.4", "100.64.0.1", "100.127.255.254").forEach {
            assertTrue(it, isLocal(it))
        }
        listOf("fe80::1", "fd12:3456:789a::1", "fc00::1").forEach { assertTrue(it, isLocal(it)) }
    }

    @Test
    fun `public addresses and loopback are not`() {
        listOf("8.8.8.8", "172.32.0.1", "172.15.255.255", "192.169.0.1", "100.128.0.1", "127.0.0.1", "::1", "2001:db8::1").forEach {
            assertFalse(it, isLocal(it))
        }
    }

    @Test
    fun `an address on the network the phone is on is local, also a public one`() {
        val onLink = listOf(LocalAddresses.Prefix(InetAddress.getByName("2001:db8:1:2::abcd"), 64))
        assertTrue(isLocal("2001:db8:1:2::10", onLink))
        assertFalse(isLocal("2001:db8:1:3::10", onLink))
    }

    @Test
    fun `the shared addresses are a vpn's when one is on`() {
        assertFalse(isLocal("100.101.102.103", vpn = true))
        assertTrue(isLocal("192.168.1.10", vpn = true))
    }
}
