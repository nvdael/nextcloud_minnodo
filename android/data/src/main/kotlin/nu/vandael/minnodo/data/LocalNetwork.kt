package nu.vandael.minnodo.data

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress

/**
 * Android 17's protection of the local network: an app that targets Android 17 reaches addresses
 * on the local network, such as 192.168.1.10, only with [PERMISSION]. Minnodo asks for it only when
 * the user's server is there (docs/android.md#permissions).
 */
class LocalNetwork internal constructor(
    private val context: Context,
) {
    private val applies = Build.VERSION.SDK_INT >= ANDROID_17 && context.applicationInfo.targetSdkVersion >= ANDROID_17
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)

    /** Whether the app may reach the local network. */
    val isAllowed: Boolean
        get() = !applies || ContextCompat.checkSelfPermission(context, PERMISSION) == PackageManager.PERMISSION_GRANTED

    /**
     * Whether the app must be allowed to reach the local network before it can reach [server]: it
     * may not yet, and the server's name leads to an address there. Looks the name up.
     */
    suspend fun isNeededFor(server: String): Boolean {
        if (isAllowed) return false
        val host = server.toHttpUrlOrNull()?.host ?: return false
        return withContext(Dispatchers.IO) {
            try {
                val network = connectivity?.activeNetwork
                val vpn = connectivity?.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
                // A VPN's own addresses are not on the local network.
                val onLink =
                    if (vpn) {
                        emptyList()
                    } else {
                        connectivity?.getLinkProperties(network)?.linkAddresses.orEmpty().map { LocalAddresses.Prefix(it.address, it.prefixLength) }
                    }
                InetAddress.getAllByName(host).any { LocalAddresses.isLocal(it, onLink, vpn) }
            } catch (_: IOException) {
                // The name is not known here; the connection will say what is wrong.
                false
            } catch (_: SecurityException) {
                false
            }
        }
    }

    companion object {
        /** `Manifest.permission.ACCESS_LOCAL_NETWORK`, which exists from Android 17. */
        const val PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"

        private const val ANDROID_17 = 37
    }
}

/**
 * The addresses Android counts as the local network:
 * https://developer.android.com/privacy-and-security/local-network-definition
 */
internal object LocalAddresses {
    /** The addresses whose first [length] bits are those of [address]. */
    data class Prefix(
        val address: InetAddress,
        val length: Int,
    ) {
        fun contains(other: InetAddress): Boolean {
            val mine = address.address
            val theirs = other.address
            if (mine.size != theirs.size) return false
            val whole = length / Byte.SIZE_BITS
            for (i in 0 until whole) if (mine[i] != theirs[i]) return false
            val rest = length % Byte.SIZE_BITS
            if (rest == 0) return true
            val mask = (0xff shl (Byte.SIZE_BITS - rest)) and 0xff
            return (mine[whole].toInt() and mask) == (theirs[whole].toInt() and mask)
        }
    }

    private fun prefix(
        address: String,
        length: Int,
    ) = Prefix(InetAddress.getByName(address), length)

    /** Carrier-grade NAT, which VPNs such as Tailscale use for their own addresses too. */
    private val sharedAddresses = prefix("100.64.0.0", 10)

    private val ipv4 =
        listOf(
            prefix("10.0.0.0", 8),
            prefix("172.16.0.0", 12),
            prefix("192.168.0.0", 16),
            prefix("169.254.0.0", 16),
            prefix("224.0.0.0", 4),
            prefix("255.255.255.255", 32),
        )

    private val ipv6 =
        listOf(
            prefix("fe80::", 10),
            prefix("fc00::", 7),
            prefix("ff00::", 8),
        )

    /**
     * Whether [address] is on the local network.
     *
     * @param onLink the prefixes of the network the phone is on, whose addresses are local as well
     * @param vpn whether the phone uses a VPN, which then has the shared addresses (100.64.0.0/10)
     */
    fun isLocal(
        address: InetAddress,
        onLink: List<Prefix>,
        vpn: Boolean,
    ): Boolean {
        if (address.isLoopbackAddress) return false
        val ranges = if (address is Inet4Address) ipv4 else ipv6
        return ranges.any { it.contains(address) } ||
            (!vpn && sharedAddresses.contains(address)) ||
            onLink.any { it.contains(address) }
    }
}
