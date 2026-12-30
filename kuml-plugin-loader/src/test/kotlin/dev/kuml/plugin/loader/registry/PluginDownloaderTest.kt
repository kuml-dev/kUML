package dev.kuml.plugin.loader.registry

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.longs.shouldBeLessThan
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.string.shouldStartWith
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.UnknownHostException
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

private const val HOST = "plugins.kuml.test"

/** No test uses the real network: the test host is resolved by the hook, to the loopback address of the server. */
private open class TestDownloader(
    maxBytes: Long = 1024 * 1024,
    totalTimeoutSeconds: Long = 30,
    timeoutSeconds: Long = 30,
) : PluginDownloader(timeoutSeconds = timeoutSeconds, maxBytes = maxBytes, totalTimeoutSeconds = totalTimeoutSeconds) {
    val lookups = AtomicInteger()

    public override fun urlProblem(
        scheme: String,
        host: String,
        port: Int,
    ): String? = if (scheme == "http" && host == HOST) null else super.urlProblem(scheme = scheme, host = host, port = port)

    public override fun resolve(host: String): List<InetAddress> {
        lookups.incrementAndGet()
        if (host != HOST) throw UnknownHostException(host)
        return listOf(address("127.0.0.1"))
    }

    public override fun isAddressAllowed(address: InetAddress): Boolean =
        address.hostAddress == "127.0.0.1" || super.isAddressAllowed(address)
}

private fun address(literal: String): InetAddress = InetAddress.getByName(literal)

private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

private fun HttpExchange.reply(
    status: Int,
    body: ByteArray = ByteArray(0),
    headers: Map<String, String> = emptyMap(),
) {
    headers.forEach { (name, value) -> responseHeaders.add(name, value) }
    sendResponseHeaders(status, if (body.isEmpty()) -1 else body.size.toLong())
    if (body.isNotEmpty()) responseBody.write(body)
    close()
}

private class Server(
    handler: (HttpExchange) -> Unit,
) : AutoCloseable {
    val requests = CopyOnWriteArrayList<Pair<String, String>>()
    private val pool = Executors.newCachedThreadPool()
    private val server =
        HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            executor = pool
            createContext("/") { exchange ->
                requests += exchange.requestURI.toString() to exchange.requestHeaders.getFirst("Host")
                runCatching { handler(exchange) }
            }
            start()
        }
    val port: Int get() = server.address.port

    fun url(path: String) = "http://$HOST:$port$path"

    override fun close() {
        server.stop(0)
        pool.shutdownNow()
    }
}

/** A server with one JAR at every path and no signature. */
private fun jarServer(
    jar: ByteArray,
    signature: (HttpExchange) -> Unit = { it.reply(status = 404) },
) = Server { exchange ->
    if (exchange.requestURI.path.endsWith(".sig")) signature(exchange) else exchange.reply(status = 200, body = jar)
}

private fun tempDirs(): Set<String> =
    File(System.getProperty("java.io.tmpdir"))
        .list()
        .orEmpty()
        .filter { it.startsWith("kuml-plugin-download-") }
        .toSet()

class PluginDownloaderTest :
    FunSpec({
        val jar = ByteArray(100) { it.toByte() }
        val hash = sha256(jar)

        fun PluginDownloader.get(url: String) = download(url = url, expectedSha256 = hash, expectedSize = jar.size.toLong())

        fun failure(
            url: String,
            downloader: PluginDownloader = TestDownloader(),
        ): String {
            val before = tempDirs()
            val error = shouldThrow<PluginRegistryException> { downloader.get(url) }
            (tempDirs() - before) shouldBe emptySet()
            return error.message.orEmpty()
        }

        test("downloads over the checked address and keeps the host name") {
            jarServer(jar = jar).use { server ->
                val result = TestDownloader().get(server.url("/a/p.jar"))

                result.jar.toFile().readBytes() shouldBe jar
                result.jar.fileName.toString() shouldBe "p.jar"
                result.sig.shouldBeNull()
                server.requests.map { it.first } shouldBe listOf("/a/p.jar", "/a/p.jar.sig")
                server.requests.first().second shouldBe "$HOST:${server.port}"
            }
        }

        test("a host that resolves differently afterwards is never connected to the new address") {
            val downloader =
                object : TestDownloader() {
                    override fun resolve(host: String): List<InetAddress> =
                        if (lookups.getAndIncrement() == 0) listOf(address("127.0.0.1")) else listOf(address("10.0.0.1"))
                }
            val server =
                Server { exchange ->
                    exchange.reply(status = 200, body = jar, headers = mapOf("Connection" to "close"))
                }
            server.use {
                val outcome = runCatching { downloader.get(it.url("/p.jar")) }

                outcome.exceptionOrNull()?.message?.let { message -> message shouldContain "SSRF guard" }
                it.requests.first().first shouldBe "/p.jar"
            }
        }

        test("one private address among the answers rejects the host, nothing is requested") {
            val downloader =
                object : TestDownloader() {
                    override fun resolve(host: String) = listOf(address("127.0.0.1"), address("10.0.0.1"))
                }
            jarServer(jar = jar).use { server ->
                failure(server.url("/p.jar"), downloader) shouldContain "not public (SSRF guard)"
                server.requests.size shouldBe 0
            }
        }

        test("an unresolvable host is rejected") {
            val downloader =
                object : PluginDownloader() {
                    override fun resolve(host: String): List<InetAddress> = throw UnknownHostException(host)
                }
            failure("https://nowhere.invalid/p.jar", downloader) shouldContain "does not resolve"
        }

        test("production rules: scheme, port, user information, address literals, trailing dot") {
            val refused =
                listOf(
                    "http://plugins.example.com/p.jar",
                    "ftp://plugins.example.com/p.jar",
                    "file:///etc/passwd",
                    "https://plugins.example.com:8443/p.jar",
                    "https://user@plugins.example.com/p.jar",
                    "https://user:secret@plugins.example.com/p.jar",
                    "https://127.0.0.1/p.jar",
                    "https://10.0.0.1/p.jar",
                    "https://8.8.8.8/p.jar",
                    "https://[::1]/p.jar",
                    "https://[2606:4700::1111]/p.jar",
                    "https://2130706433/p.jar",
                    "https://127.1/p.jar",
                    "https://0x7f.1/p.jar",
                    "https://0x7f000001/p.jar",
                    "https://plugins.example.com./p.jar",
                )
            val downloader =
                object : PluginDownloader() {
                    override fun resolve(host: String): List<InetAddress> = error("must not be resolved: $host")
                }
            refused.forEach { url ->
                withClue(url) {
                    val message = failure(url, downloader)
                    message shouldContain "https"
                    message shouldNotContain "secret"
                }
            }
        }

        test("redirects are checked like the first URL") {
            val targets =
                mapOf(
                    "http://plugins.example.com/x" to "only https",
                    "https://169.254.169.254/latest/meta-data" to "IP address",
                    "https://internal.kuml.test/x" to "does not resolve",
                    "ftp://plugins.example.com/x" to "not an https URL",
                )
            targets.forEach { (target, reason) ->
                withClue(target) {
                    Server { it.reply(status = 302, headers = mapOf("Location" to target)) }.use { server ->
                        failure(server.url("/p.jar")) shouldContain reason
                    }
                }
            }
            Server { it.reply(status = 302) }.use { failure(it.url("/p.jar")) shouldContain "without Location" }
            Server { it.reply(status = 302, headers = mapOf("Location" to "/p.jar")) }.use {
                failure(it.url("/p.jar")) shouldContain "Too many redirects"
                it.requests.size shouldBe 6
            }
        }

        test("a relative redirect is followed, the signature stays next to the original URL") {
            Server { exchange ->
                when (exchange.requestURI.path) {
                    "/a.jar" -> exchange.reply(status = 307, headers = mapOf("Location" to "/b.jar"))
                    "/b.jar" -> exchange.reply(status = 200, body = jar)
                    "/a.jar.sig" -> exchange.reply(status = 200, body = "SIG".toByteArray())
                    else -> exchange.reply(status = 404)
                }
            }.use { TestDownloader().get(it.url("/a.jar")).sig shouldBe "SIG" }
        }

        test("a slow body hits the overall deadline although every read is short") {
            val server =
                Server { exchange ->
                    exchange.sendResponseHeaders(200, jar.size.toLong())
                    repeat(jar.size) {
                        exchange.responseBody.write(jar[it].toInt())
                        exchange.responseBody.flush()
                        Thread.sleep(200)
                    }
                    exchange.close()
                }
            server.use {
                val start = System.nanoTime()
                failure(it.url("/p.jar"), TestDownloader(totalTimeoutSeconds = 2, timeoutSeconds = 2)) shouldContain
                    "did not finish"
                TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - start) shouldBeLessThan 30L
            }
        }

        test("a hanging lookup hits the overall deadline") {
            val release = CountDownLatch(1)
            val downloader =
                object : TestDownloader(totalTimeoutSeconds = 1) {
                    override fun resolve(host: String): List<InetAddress> {
                        release.await(60, TimeUnit.SECONDS)
                        return emptyList()
                    }
                }
            try {
                jarServer(jar = jar).use { server ->
                    val start = System.nanoTime()
                    failure(server.url("/p.jar"), downloader) shouldContain "did not finish"
                    TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - start) shouldBeLessThan 30L
                    server.requests.size shouldBe 0
                }
            } finally {
                release.countDown()
            }
        }

        test("the size has to match exactly") {
            listOf(101, 99).forEach { length ->
                jarServer(jar = ByteArray(length)).use { failure(it.url("/p.jar")) shouldContain "expected size" }
                Server { exchange ->
                    exchange.sendResponseHeaders(200, 0) // chunked
                    exchange.responseBody.write(ByteArray(length))
                    exchange.close()
                }.use { failure(it.url("/p.jar")) shouldContain "expected size" }
            }
        }

        test("an impossible size or hash is refused before any request") {
            jarServer(jar = jar).use { server ->
                val downloader = TestDownloader(maxBytes = 50)
                listOf(0L, -1L, 51L).forEach { size ->
                    shouldThrow<PluginRegistryException> {
                        downloader.download(url = server.url("/p.jar"), expectedSha256 = hash, expectedSize = size)
                    }.message shouldContain "size limit"
                }
                listOf("", "not-hex", "0".repeat(63), "g".repeat(64)).forEach { bad ->
                    shouldThrow<PluginRegistryException> {
                        TestDownloader().download(url = server.url("/p.jar"), expectedSha256 = bad, expectedSize = 100)
                    }.message shouldContain "SHA-256"
                }
                server.requests.size shouldBe 0
            }
        }

        test("a wrong hash or an encoded body is refused and leaves no file") {
            jarServer(jar = ByteArray(100)).use { failure(it.url("/p.jar")) shouldContain "SHA-256 mismatch" }
            Server { it.reply(status = 200, body = jar, headers = mapOf("Content-Encoding" to "gzip")) }.use {
                failure(it.url("/p.jar")) shouldContain "encoded body"
            }
        }

        test("only 403, 404 and 410 mean that there is no signature") {
            listOf(403, 404, 410).forEach { status ->
                jarServer(jar = jar) { it.reply(status = status) }.use { TestDownloader().get(it.url("/p.jar")).sig.shouldBeNull() }
            }
            jarServer(jar = jar) { it.reply(status = 500) }.use { failure(it.url("/p.jar")) shouldContain "HTTP 500" }
            jarServer(jar = jar) { it.reply(status = 200, body = ByteArray(64 * 1024 + 1)) }.use {
                failure(it.url("/p.jar")) shouldContain "larger than 64 KiB"
            }
        }

        test("no message repeats a query") {
            val secret = "token=qqzz"
            val answers: List<(HttpExchange, Int) -> Unit> =
                listOf(
                    { e, port -> e.reply(status = 302, headers = mapOf("Location" to "http://$HOST:$port/missing?$secret")) },
                    { e, _ -> e.reply(status = 302, headers = mapOf("Location" to "https://127.0.0.1/x?$secret")) },
                    { e, _ -> e.reply(status = 302, headers = mapOf("Location" to "https://other.kuml.test/x?$secret")) },
                    { e, _ -> e.reply(status = 302, headers = mapOf("Location" to "ftp://x/y?$secret")) },
                    { e, _ -> e.close() },
                )
            answers.forEach { answer ->
                lateinit var server: Server
                server =
                    Server { exchange ->
                        if (exchange.requestURI.path == "/missing") exchange.reply(status = 500) else answer(exchange, server.port)
                    }
                server.use {
                    val error = shouldThrow<PluginRegistryException> { TestDownloader().get(it.url("/p.jar?$secret")) }
                    error.stackTraceToString() shouldNotContain "qqzz"
                }
            }
        }

        test("a failed write of the temp file leaves no directory and throws the original") {
            listOf<Throwable>(java.io.IOException("disk full"), Error("boom")).forEach { thrown ->
                val before = tempDirs()
                var written: java.nio.file.Path? = null

                val caught =
                    runCatching {
                        writeTempJar(name = "p.jar", bytes = jar) { path, content ->
                            written = path
                            java.nio.file.Files
                                .write(path, content)
                            throw thrown
                        }
                    }.exceptionOrNull()

                (caught === thrown) shouldBe true
                written!!.toFile().exists() shouldBe false
                (tempDirs() - before) shouldBe emptySet()
            }
        }

        // ── Temp file name ────────────────────────────────────────────────────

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
            jarServer(jar = jar).use { server ->
                cases.forEach { (segment, expected) ->
                    withClue("segment: ${segment.take(60)}") {
                        val file = TestDownloader().get(server.url("/$segment")).jar.toFile()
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
            }
        }
    })
