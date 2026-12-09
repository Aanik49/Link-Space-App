package com.linkspace.app.network

import com.linkspace.app.data.network.IpGuard
import java.net.InetAddress
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IpGuardTest {
    private fun ok(ip: String) = IpGuard.isPublic(InetAddress.getByName(ip))

    @Test fun blocksPrivateAndReservedIpv4() {
        listOf(
            "0.0.0.0", "10.0.0.1", "10.255.255.255", "127.0.0.1", "127.1.2.3", "169.254.169.254",
            "172.16.0.1", "172.31.255.255", "192.168.0.1", "100.64.0.1", "100.127.255.255",
            "192.0.0.1", "192.0.2.1", "198.18.0.1", "198.51.100.1", "203.0.113.1",
            "224.0.0.1", "240.0.0.1", "255.255.255.255",
        ).forEach { assertFalse("should block $it", ok(it)) }
    }

    @Test fun allowsPublicIpv4() {
        listOf("8.8.8.8", "1.1.1.1", "172.15.0.1", "172.32.0.1", "100.63.0.1", "100.128.0.1", "93.184.216.34")
            .forEach { assertTrue("should allow $it", ok(it)) }
    }

    @Test fun blocksPrivateIpv6() {
        listOf(
            "::", "::1", "fe80::1", "fc00::1", "fd12:3456::1", "ff02::1", "2001:db8::1",
            "::ffff:127.0.0.1", "::ffff:10.0.0.1", "::ffff:192.168.1.1", "64:ff9b::7f00:1", "2002:7f00:1::1", "2001:0:0:0:0:0:0:1",
        ).forEach { assertFalse("should block $it", ok(it)) }
    }

    @Test fun allowsPublicIpv6() {
        listOf("2606:4700:4700::1111", "2001:4860:4860::8888", "::ffff:8.8.8.8").forEach {
            assertTrue("should allow $it", ok(it))
        }
    }
}
