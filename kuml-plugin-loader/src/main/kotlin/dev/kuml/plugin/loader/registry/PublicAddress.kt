package dev.kuml.plugin.loader.registry

import java.net.Inet6Address
import java.net.InetAddress

/**
 * Whether an address is a public unicast address. The block lists are those of the registry check
 * (`plugins.kuml.dev/scripts/lib/net.mjs`).
 */
internal object PublicAddress {
    private class Prefix(
        address: String,
        val bits: Int,
    ) {
        // Literal addresses only: no name is resolved.
        private val base: ByteArray = InetAddress.getByName(address).address

        fun contains(raw: ByteArray): Boolean {
            if (raw.size != base.size) return false
            for (i in 0 until bits) {
                val mask = 0x80 shr (i % 8)
                if ((raw[i / 8].toInt() and mask) != (base[i / 8].toInt() and mask)) return false
            }
            return true
        }
    }

    private val BLOCKED_V4 =
        listOf(
            Prefix(address = "0.0.0.0", bits = 8),
            Prefix(address = "10.0.0.0", bits = 8),
            Prefix(address = "100.64.0.0", bits = 10),
            Prefix(address = "127.0.0.0", bits = 8),
            Prefix(address = "169.254.0.0", bits = 16),
            Prefix(address = "172.16.0.0", bits = 12),
            Prefix(address = "192.0.0.0", bits = 24),
            Prefix(address = "192.0.2.0", bits = 24),
            Prefix(address = "192.88.99.0", bits = 24),
            Prefix(address = "192.168.0.0", bits = 16),
            Prefix(address = "198.18.0.0", bits = 15),
            Prefix(address = "198.51.100.0", bits = 24),
            Prefix(address = "203.0.113.0", bits = 24),
            Prefix(address = "224.0.0.0", bits = 4),
            Prefix(address = "240.0.0.0", bits = 4),
            Prefix(address = "168.63.129.16", bits = 32),
        )

    private val GLOBAL_V6 = Prefix(address = "2000::", bits = 3)

    private val BLOCKED_V6 =
        listOf(
            Prefix(address = "2001::", bits = 23),
            Prefix(address = "2001:db8::", bits = 32),
            Prefix(address = "2002::", bits = 16),
            Prefix(address = "3fff::", bits = 20),
        )

    // DNS64 (RFC 6052 well-known prefix): the last four bytes are the IPv4 address that is really reached.
    private val NAT64 = Prefix(address = "64:ff9b::", bits = 96)

    fun isPublic(address: InetAddress): Boolean {
        if (address is Inet6Address && (address.scopeId != 0 || address.scopedInterface != null)) return false
        return isPublic(address.address)
    }

    private fun isPublic(raw: ByteArray): Boolean =
        when {
            raw.size == 4 -> BLOCKED_V4.none { it.contains(raw) }
            NAT64.contains(raw) -> isPublic(raw.copyOfRange(12, 16))
            else -> GLOBAL_V6.contains(raw) && BLOCKED_V6.none { it.contains(raw) }
        }
}
