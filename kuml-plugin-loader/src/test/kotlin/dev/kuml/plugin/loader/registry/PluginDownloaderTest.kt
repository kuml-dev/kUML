package dev.kuml.plugin.loader.registry

import com.sun.net.httpserver.HttpServer
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import java.io.File
import java.net.InetSocketAddress

/**
 * Unit tests for [PluginDownloader] covering:
 *   1. http/https scheme enforcement — file:// and ftp:// must throw.
 *   2. Private/loopback host rejection (127.0.0.1, 192.168.x.x, ::1).
 *   3. Unresolvable hostname passes the SSRF guard (intentional — see below).
 *   4. A mock HTTP server returning a body larger than maxBytes verifies rejection.
 *   5. Successful download returns [DownloadedPlugin] with non-null jar and null
 *      sig when no .sig endpoint exists.
 *
 * Tests that exercise real HTTP (cases 4 and 5) use [LoopbackPermissiveDownloader]
 * which overrides [PluginDownloader.isHostAllowed] to allow loopback addresses,
 * enabling the JDK built-in [HttpServer] on 127.0.0.1.
 */
class PluginDownloaderTest :
    FunSpec({

        // ── 1. Scheme enforcement ─────────────────────────────────────────────

        test("file:// scheme is rejected with PluginRegistryException") {
            val downloader = PluginDownloader()
            val ex =
                shouldThrow<PluginRegistryException> {
                    downloader.download(downloadsUrl = "file:///etc/passwd")
                }
            ex.message shouldContain "https"
        }

        test("ftp:// scheme is rejected with PluginRegistryException") {
            val downloader = PluginDownloader()
            val ex =
                shouldThrow<PluginRegistryException> {
                    downloader.download(downloadsUrl = "ftp://plugins.example.com/plugin.jar")
                }
            ex.message shouldContain "https"
        }

        // ── 2. Private/loopback host rejection ────────────────────────────────

        test("loopback 127.0.0.1 is rejected by SSRF guard") {
            val downloader = PluginDownloader()
            val ex =
                shouldThrow<PluginRegistryException> {
                    downloader.download(downloadsUrl = "https://127.0.0.1:9999/plugin.jar")
                }
            ex.message shouldContain "private/loopback"
        }

        test("private range 192.168.1.1 is rejected by SSRF guard") {
            val downloader = PluginDownloader()
            val ex =
                shouldThrow<PluginRegistryException> {
                    downloader.download(downloadsUrl = "https://192.168.1.1/plugin.jar")
                }
            ex.message shouldContain "private/loopback"
        }

        test("private range 10.0.0.1 is rejected by SSRF guard") {
            val downloader = PluginDownloader()
            val ex =
                shouldThrow<PluginRegistryException> {
                    downloader.download(downloadsUrl = "https://10.0.0.1/plugin.jar")
                }
            ex.message shouldContain "private/loopback"
        }

        test("IPv6 loopback ::1 is rejected by SSRF guard") {
            val downloader = PluginDownloader()
            val ex =
                shouldThrow<PluginRegistryException> {
                    downloader.download(downloadsUrl = "https://[::1]/plugin.jar")
                }
            ex.message shouldContain "private/loopback"
        }

        test("plain http is rejected") {
            val ex = shouldThrow<PluginRegistryException> { PluginDownloader().download(downloadsUrl = "http://plugins.example.com/p.jar") }
            ex.message shouldContain "https"
        }

        test("CGNAT 100.64.0.1 and unique-local fd00::1 are rejected") {
            shouldThrow<PluginRegistryException> { PluginDownloader().download(downloadsUrl = "https://100.64.0.1/p.jar") }
                .message shouldContain "private/loopback"
            shouldThrow<PluginRegistryException> { PluginDownloader().download(downloadsUrl = "https://[fd00::1]/p.jar") }
                .message shouldContain "private/loopback"
        }

        // Fail closed: a host that does not resolve is rejected by the SSRF guard (it used to pass).
        test("unresolvable hostname is rejected by the SSRF guard (fail closed)") {
            val downloader = PluginDownloader(timeoutSeconds = 2)
            val ex =
                shouldThrow<PluginRegistryException> {
                    downloader.download(downloadsUrl = "https://this-host-does-not-exist-kuml.invalid/plugin.jar")
                }
            ex.message shouldContain "SSRF guard"
        }

        test("redirect to a blocked host (link-local metadata address) is rejected") {
            val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
            server.createContext("/r.jar") { exchange ->
                exchange.responseHeaders.add("Location", "http://169.254.169.254/latest/meta-data")
                exchange.sendResponseHeaders(302, -1)
                exchange.close()
            }
            server.start()
            try {
                val ex =
                    shouldThrow<PluginRegistryException> {
                        LoopbackPermissiveDownloader().download(
                            downloadsUrl = "http://127.0.0.1:${server.address.port}/r.jar",
                        )
                    }
                ex.message shouldContain "SSRF guard"
            } finally {
                server.stop(0)
            }
        }

        test("more than five redirects are rejected") {
            val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
            server.createContext("/loop") { exchange ->
                exchange.responseHeaders.add("Location", "/loop")
                exchange.sendResponseHeaders(302, -1)
                exchange.close()
            }
            server.start()
            try {
                val ex =
                    shouldThrow<PluginRegistryException> {
                        LoopbackPermissiveDownloader().download(
                            downloadsUrl = "http://127.0.0.1:${server.address.port}/loop",
                        )
                    }
                ex.message shouldContain "Too many redirects"
            } finally {
                server.stop(0)
            }
        }

        test("a relative redirect to the same host is followed") {
            val jar = byteArrayOf(0x50, 0x4B, 0x03, 0x04)
            val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
            server.createContext("/a.jar") { exchange ->
                if (exchange.requestURI.path.endsWith(".sig")) {
                    exchange.sendResponseHeaders(404, -1)
                } else {
                    exchange.responseHeaders.add("Location", "/b.jar")
                    exchange.sendResponseHeaders(302, -1)
                }
                exchange.close()
            }
            server.createContext("/b.jar") { exchange ->
                exchange.sendResponseHeaders(200, jar.size.toLong())
                exchange.responseBody.use { it.write(jar) }
            }
            server.start()
            try {
                LoopbackPermissiveDownloader()
                    .download(downloadsUrl = "http://127.0.0.1:${server.address.port}/a.jar")
                    .jar
                    .toFile()
                    .readBytes() shouldBe
                    jar
            } finally {
                server.stop(0)
            }
        }

        test("SHA-256: wrong digest is rejected, right digest is verified") {
            val jar = byteArrayOf(0x50, 0x4B, 0x03, 0x04)
            val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
            server.createContext("/h.jar") { exchange ->
                if (exchange.requestURI.path.endsWith(".sig")) {
                    exchange.sendResponseHeaders(404, -1)
                    exchange.close()
                } else {
                    exchange.sendResponseHeaders(200, jar.size.toLong())
                    exchange.responseBody.use { it.write(jar) }
                }
            }
            server.start()
            try {
                val url = "http://127.0.0.1:${server.address.port}/h.jar"
                val good =
                    java.security.MessageDigest
                        .getInstance("SHA-256")
                        .digest(jar)
                        .joinToString("") { "%02x".format(it) }
                shouldThrow<PluginRegistryException> {
                    LoopbackPermissiveDownloader().download(
                        downloadsUrl = url,
                        expectedSha256 = "00".repeat(32),
                    )
                }.message shouldContain "SHA-256 mismatch"
                shouldThrow<PluginRegistryException> {
                    LoopbackPermissiveDownloader().download(
                        downloadsUrl = url,
                        expectedSha256 = "not-hex",
                    )
                }
                LoopbackPermissiveDownloader().download(downloadsUrl = url, expectedSha256 = good).sha256Verified shouldBe true
                LoopbackPermissiveDownloader().download(downloadsUrl = url, expectedSha256 = null).sha256Verified shouldBe false
            } finally {
                server.stop(0)
            }
        }

        // ── 4. DoS: maxBytes cap ──────────────────────────────────────────────

        test("response body exceeding maxBytes throws PluginRegistryException") {
            val bodySize = 1024 * 1024 // 1 MiB actual body
            val maxBytes = 512 * 1024L // 512 KiB cap — body exceeds this

            val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
            server.createContext("/plugin.jar") { exchange ->
                val body = ByteArray(bodySize) { 0x42 }
                exchange.sendResponseHeaders(200, body.size.toLong())
                exchange.responseBody.use { it.write(body) }
            }
            server.start()
            val port = server.address.port

            try {
                val downloader = LoopbackPermissiveDownloader(maxBytes = maxBytes)
                val ex =
                    shouldThrow<PluginRegistryException> {
                        downloader.download(downloadsUrl = "http://127.0.0.1:$port/plugin.jar")
                    }
                ex.message shouldContain "size limit"
            } finally {
                server.stop(0)
            }
        }

        // ── 5. Happy path: no .sig endpoint → null sig ────────────────────────

        test("successful download returns DownloadedPlugin with non-null jar and null sig when no sig exists") {
            val jarContent = byteArrayOf(0x50, 0x4B, 0x03, 0x04) // PK magic bytes

            val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
            // Serve the JAR and explicitly 404 the .sig so the HttpServer prefix
            // matcher does not accidentally serve the .sig via the root JAR handler.
            server.createContext("/nosig.jar") { exchange ->
                if (exchange.requestURI.path.endsWith(".sig")) {
                    exchange.sendResponseHeaders(404, -1)
                } else {
                    exchange.sendResponseHeaders(200, jarContent.size.toLong())
                    exchange.responseBody.use { it.write(jarContent) }
                }
            }
            server.start()
            val port = server.address.port

            try {
                val downloader = LoopbackPermissiveDownloader()
                val result = downloader.download(downloadsUrl = "http://127.0.0.1:$port/nosig.jar")

                result.jar.shouldNotBeNull()
                result.jar.toFile().exists() shouldBe true
                result.jar.toFile().readBytes() shouldBe jarContent
                // .sig returned 404 → sig is null (graceful omission)
                result.sig.shouldBeNull()
            } finally {
                server.stop(0)
            }
        }

        // ── 6. Temp file name ─────────────────────────────────────────────────

        test("tempFileName keeps a plain JAR name") {
            tempFileName("/p/my-plugin_1.0+1.jar") shouldBe "my-plugin_1.0+1.jar"
            val longest = "a".repeat(124) + ".jar"
            tempFileName("/a/$longest") shouldBe longest
            // Not device names.
            tempFileName("/a/console.jar") shouldBe "console.jar"
            tempFileName("/a/com10.jar") shouldBe "com10.jar"
        }

        test("tempFileName replaces everything that is not a plain JAR name on every OS") {
            val unsafe =
                listOf(
                    "/a/\\..\\..\\evil.jar",
                    "/a/C:\\evil.jar",
                    "/a/x.jar:evil.jar",
                    "/a/a${0.toChar()}b.jar",
                    "/a/x.jar\n",
                    "/a/" + "a".repeat(125) + ".jar",
                    "/a/" + "a".repeat(5000) + ".jar",
                    "/a/x.jar.",
                    "/a/x.jar ",
                    "/a/x.jar. .",
                    "/a/CON.jar",
                    "/a/nul.jar",
                    "/a/Com1.jar",
                    "/a/LPT9.x.jar",
                    "/a/AUX",
                    "/a/..",
                    "/a/.",
                    "",
                    "/",
                    null,
                    "/a/.hidden.jar",
                    "/a/\u00fc.jar",
                    "/a/download",
                )
            unsafe.forEach { path ->
                withClue("path: ${path?.take(60)}") { tempFileName(path) shouldBe "plugin.download" }
            }
        }

        test("an unsafe name in the URL does not become the temp file name") {
            val jar = byteArrayOf(0x50, 0x4B, 0x03, 0x04)
            val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
            server.createContext("/") { exchange ->
                if (exchange.requestURI.rawPath.endsWith(".sig")) {
                    exchange.sendResponseHeaders(404, -1)
                    exchange.close()
                } else {
                    exchange.sendResponseHeaders(200, jar.size.toLong())
                    exchange.responseBody.use { it.write(jar) }
                }
            }
            server.start()
            val tmp = File(System.getProperty("java.io.tmpdir")).canonicalFile
            val cases =
                listOf(
                    "%5C..%5C..%5Cevil.jar",
                    "a%00b.jar",
                    "a".repeat(300) + ".jar",
                    "x.jar.",
                    "x.jar%20",
                    "CON.jar",
                ).map { it to "plugin.download" } + ("good.jar" to "good.jar")
            try {
                cases.forEach { (segment, expected) ->
                    withClue("segment: ${segment.take(60)}") {
                        val file =
                            LoopbackPermissiveDownloader()
                                .download(downloadsUrl = "http://127.0.0.1:${server.address.port}/$segment")
                                .jar
                                .toFile()
                        try {
                            file.name shouldBe expected
                            file.readBytes() shouldBe jar
                            file.parentFile.name shouldStartWith "kuml-plugin-download-"
                            file.parentFile.parentFile.canonicalFile shouldBe tmp
                        } finally {
                            file.delete()
                            file.parentFile.delete()
                        }
                    }
                }
            } finally {
                server.stop(0)
            }
        }

        // ── Bonus: happy path with .sig present ───────────────────────────────

        test("successful download returns non-null sig when sig endpoint exists") {
            val jarContent = byteArrayOf(0x50, 0x4B, 0x03, 0x04)
            val sigContent = "BASE64SIGCONTENT=="

            val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
            server.createContext("/withsig.jar") { exchange ->
                exchange.sendResponseHeaders(200, jarContent.size.toLong())
                exchange.responseBody.use { it.write(jarContent) }
            }
            server.createContext("/withsig.jar.sig") { exchange ->
                val sigBytes = sigContent.toByteArray()
                exchange.sendResponseHeaders(200, sigBytes.size.toLong())
                exchange.responseBody.use { it.write(sigBytes) }
            }
            server.start()
            val port = server.address.port

            try {
                val downloader = LoopbackPermissiveDownloader()
                val result = downloader.download(downloadsUrl = "http://127.0.0.1:$port/withsig.jar")

                result.jar.shouldNotBeNull()
                result.sig.shouldNotBeNull()
                result.sig shouldBe sigContent
            } finally {
                server.stop(0)
            }
        }
    })

/**
 * Test-only subclass of [PluginDownloader] that allows loopback addresses.
 *
 * Overrides [isSchemeAllowed] and [isHostAllowed] to allow plain http to 127.0.0.1 only, enabling
 * tests to use a real [HttpServer] bound to 127.0.0.1 without triggering
 * the SSRF guard. **Never use this class in production code.**
 */
private class LoopbackPermissiveDownloader(
    maxBytes: Long = 64L * 1024 * 1024,
) : PluginDownloader(timeoutSeconds = 10, maxBytes = maxBytes) {
    override fun isSchemeAllowed(scheme: String): Boolean = scheme == "http" || scheme == "https"

    // Only the local test server is reachable; everything else (e.g. a redirect target) stays blocked.
    override fun isHostAllowed(host: String): Boolean = host == "127.0.0.1"
}
