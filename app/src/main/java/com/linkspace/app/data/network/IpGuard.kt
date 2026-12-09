package com.linkspace.app.data.network

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

/** Says whether an address is a normal public internet address. Used to stop SSRF. */
object IpGuard {
    fun isPublic(address: InetAddress): Boolean = when (address) {
        is Inet4Address -> isPublicV4(address.address)
        is Inet6Address -> isPublicV6(address.address)
        else -> false
    }

    private fun isPublicV4(b: ByteArray): Boolean {
        val a = b[0].toInt() and 0xFF
        val c = b[1].toInt() and 0xFF
        val d = b[2].toInt() and 0xFF
        return when {
            a == 0 -> false                                    // "this network"
            a == 10 -> false                                   // private
            a == 100 && c in 64..127 -> false                  // carrier-grade NAT
            a == 127 -> false                                  // loopback
            a == 169 && c == 254 -> false                      // link-local, cloud metadata
            a == 172 && c in 16..31 -> false                   // private
            a == 192 && c == 0 && (d == 0 || d == 2) -> false  // IETF protocol and TEST-NET-1
            a == 192 && c == 88 && d == 99 -> false            // 6to4 relay
            a == 192 && c == 168 -> false                      // private
            a == 198 && (c == 18 || c == 19) -> false          // benchmarking
            a == 198 && c == 51 && d == 100 -> false           // TEST-NET-2
            a == 203 && c == 0 && d == 113 -> false            // TEST-NET-3
            a >= 224 -> false                                  // multicast, reserved, broadcast
            else -> true
        }
    }

    private fun isPublicV6(b: ByteArray): Boolean {
        fun u(i: Int) = b[i].toInt() and 0xFF
        val first12Zero = (0 until 12).all { b[it].toInt() == 0 }
        val firstEightZero = (0 until 8).all { b[it].toInt() == 0 }
        return when {
            first12Zero -> false                                   // ::, ::1 and IPv4-compatible
            firstEightZero && u(8) == 0 && u(9) == 0 && u(10) == 0xFF && u(11) == 0xFF ->
                isPublicV4(b.copyOfRange(12, 16))                  // IPv4-mapped
            u(0) == 0x00 && u(1) == 0x64 && u(2) == 0xFF && u(3) == 0x9B &&
                (4 until 12).all { b[it].toInt() == 0 } ->
                isPublicV4(b.copyOfRange(12, 16))                  // NAT64
            u(0) == 0x01 && u(1) == 0x00 && (2 until 8).all { b[it].toInt() == 0 } -> false // discard
            u(0) == 0x20 && u(1) == 0x01 && u(2) == 0x00 && u(3) == 0x00 -> false          // Teredo
            u(0) == 0x20 && u(1) == 0x01 && u(2) == 0x0D && u(3) == 0xB8 -> false          // documentation
            u(0) == 0x20 && u(1) == 0x02 -> isPublicV4(b.copyOfRange(2, 6))                 // 6to4
            (u(0) and 0xFE) == 0xFC -> false                       // unique local fc00::/7
            u(0) == 0xFE && (u(1) and 0xC0) == 0x80 -> false       // link-local
            u(0) == 0xFE && (u(1) and 0xC0) == 0xC0 -> false       // deprecated site-local
            u(0) == 0xFF -> false                                  // multicast
            else -> true
        }
    }
}
