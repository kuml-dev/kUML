package dev.kuml.plugin.loader.registry

import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.net.InetAddress

class PublicAddressTest :
    FunSpec({
        fun check(
            expected: Boolean,
            vararg addresses: String,
        ) = addresses.forEach {
            withClue(it) { PublicAddress.isPublic(InetAddress.getByName(it)) shouldBe expected }
        }

        test("every blocked IPv4 network, inside") {
            check(
                false,
                "0.0.0.0",
                "0.255.255.255",
                "10.0.0.0",
                "10.255.255.255",
                "100.64.0.0",
                "100.127.255.255",
                "127.0.0.1",
                "127.255.255.255",
                "169.254.0.0",
                "169.254.169.254",
                "172.16.0.0",
                "172.31.255.255",
                "192.0.0.1",
                "192.0.2.1",
                "192.88.99.1",
                "192.168.0.0",
                "192.168.255.255",
                "198.18.0.0",
                "198.19.255.255",
                "198.51.100.1",
                "203.0.113.1",
                "224.0.0.1",
                "239.255.255.255",
                "240.0.0.1",
                "255.255.255.255",
                "168.63.129.16",
            )
        }

        test("IPv4 just outside the blocked networks") {
            check(
                true,
                "1.0.0.0",
                "9.255.255.255",
                "11.0.0.0",
                "100.63.255.255",
                "100.128.0.0",
                "126.255.255.255",
                "128.0.0.0",
                "169.253.255.255",
                "169.255.0.0",
                "172.15.255.255",
                "172.32.0.0",
                "192.0.1.0",
                "192.0.3.0",
                "192.88.98.1",
                "192.167.255.255",
                "192.169.0.0",
                "198.17.255.255",
                "198.20.0.0",
                "198.51.101.0",
                "203.0.114.0",
                "223.255.255.255",
                "168.63.129.15",
                "168.63.129.17",
                "8.8.8.8",
            )
        }

        test("IPv6") {
            check(
                false,
                "::",
                "::1",
                "::ffff:127.0.0.1",
                "::ffff:10.0.0.1",
                "::7f00:1",
                "fd00::1",
                "fc00::1",
                "fe80::1",
                "ff02::1",
                "1fff::1",
                "4000::1",
                "2001::1",
                "2001:1ff::1",
                "2001:db8::1",
                "2002::1",
                "3fff::1",
                "3fff:fff::1",
            )
            check(true, "2000::1", "2001:200::1", "2001:db9::1", "2003::1", "2606:4700:4700::1111", "3fff:1000::1")
        }

        test("DNS64 addresses count as the IPv4 address they reach") {
            check(false, "64:ff9b::7f00:1", "64:ff9b::a00:1", "64:ff9b:1::808:808")
            check(true, "64:ff9b::808:808")
        }
    })
