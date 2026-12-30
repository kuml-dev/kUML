package dev.kuml.plugin.loader.registry

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.longs.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.UnknownHostException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

private const val REGISTRY_HOST = "registry.kuml.test"
private const val EMPTY_INDEX = """{"schemaVersion":1,"plugins":[]}"""

/** No test uses the real network: the test host is resolved by the hook, to the loopback address of the server. */
private open class TestClient(
    baseUrl: String,
    maxBytes: Long = 1024 * 1024,
    totalTimeoutSeconds: Long = 60,
    timeoutSeconds: Long = 60,
) : PluginRegistryClient(
        baseUrl = baseUrl,
        timeoutSeconds = timeoutSeconds,
        maxBytes = maxBytes,
        totalTimeoutSeconds = totalTimeoutSeconds,
    ) {
    public override fun urlProblem(
        scheme: String,
        host: String,
        port: Int,
    ): String? = if (scheme == "http" && host == REGISTRY_HOST) null else super.urlProblem(scheme = scheme, host = host, port = port)

    public override fun resolve(host: String): List<InetAddress> {
        if (host != REGISTRY_HOST) throw UnknownHostException(host)
        return listOf(InetAddress.getByName("127.0.0.1"))
    }

    public override fun isAddressAllowed(address: InetAddress): Boolean =
        address.hostAddress == "127.0.0.1" || super.isAddressAllowed(address)
}

private class IndexServer(
    handler: (HttpExchange) -> Unit,
) : AutoCloseable {
    val requests = CopyOnWriteArrayList<String>()
    private val pool = Executors.newCachedThreadPool()
    private val server =
        HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            executor = pool
            createContext("/") { exchange ->
                requests += exchange.requestURI.toString()
                runCatching { handler(exchange) }
            }
            start()
        }
    val base: String get() = "http://$REGISTRY_HOST:${server.address.port}"

    override fun close() {
        server.stop(0)
        pool.shutdownNow()
    }
}

private fun HttpExchange.answer(
    status: Int,
    body: String = "",
    headers: Map<String, String> = emptyMap(),
) {
    headers.forEach { (name, value) -> responseHeaders.add(name, value) }
    val bytes = body.toByteArray()
    sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
    if (bytes.isNotEmpty()) responseBody.write(bytes)
    close()
}

private fun HttpExchange.chunked(body: String) {
    sendResponseHeaders(200, 0)
    responseBody.write(body.toByteArray())
    close()
}

private fun failureOf(client: PluginRegistryClient): String = shouldThrow<PluginRegistryException> { client.fetchIndex() }.message.orEmpty()

class PluginRegistryClientTest :
    FunSpec({
        test("fetches the index at /plugins/index.json, also for a base URL with a trailing slash") {
            IndexServer { it.answer(status = 200, body = EMPTY_INDEX) }.use { server ->
                TestClient(baseUrl = server.base).fetchIndex().plugins shouldBe emptyList()
                TestClient(baseUrl = server.base + "/").fetchIndex().warnings shouldBe emptyList()
                server.requests.toList() shouldBe listOf("/plugins/index.json", "/plugins/index.json")
            }
        }

        test("the size cap holds for a declared and a chunked length, the limit itself is fine") {
            val limit = EMPTY_INDEX.length.toLong()
            IndexServer { it.answer(status = 200, body = EMPTY_INDEX) }.use {
                TestClient(baseUrl = it.base, maxBytes = limit).fetchIndex().plugins shouldBe emptyList()
                failureOf(TestClient(baseUrl = it.base, maxBytes = limit - 1)) shouldContain "larger than"
            }
            IndexServer { it.chunked(EMPTY_INDEX) }.use {
                TestClient(baseUrl = it.base, maxBytes = limit).fetchIndex().plugins shouldBe emptyList()
                failureOf(TestClient(baseUrl = it.base, maxBytes = limit - 1)) shouldContain "larger than"
            }
        }

        test("a dripping body hits the overall deadline") {
            val server =
                IndexServer { exchange ->
                    exchange.sendResponseHeaders(200, 0)
                    repeat(500) {
                        exchange.responseBody.write(' '.code)
                        exchange.responseBody.flush()
                        Thread.sleep(200)
                    }
                    exchange.close()
                }
            server.use {
                val start = System.nanoTime()
                failureOf(TestClient(baseUrl = it.base, totalTimeoutSeconds = 2)) shouldContain "did not finish"
                TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - start) shouldBeLessThan 30L
            }
        }

        test("a hanging lookup hits the overall deadline") {
            val release = CountDownLatch(1)
            val client =
                object : TestClient("http://$REGISTRY_HOST:1", totalTimeoutSeconds = 1) {
                    override fun resolve(host: String): List<InetAddress> {
                        release.await(60, TimeUnit.SECONDS)
                        return emptyList()
                    }
                }
            try {
                val start = System.nanoTime()
                failureOf(client) shouldContain "did not finish"
                TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - start) shouldBeLessThan 30L
            } finally {
                release.countDown()
            }
        }

        test("redirects are checked, an allowed one is followed, at most 5") {
            val targets =
                mapOf(
                    "http://plugins.example.com/x" to "only https",
                    "https://169.254.169.254/x" to "IP address",
                    "https://internal.kuml.test/x" to "does not resolve",
                )
            targets.forEach { (target, reason) ->
                withClue(target) {
                    IndexServer { it.answer(status = 302, headers = mapOf("Location" to target)) }.use {
                        failureOf(TestClient(baseUrl = it.base)) shouldContain reason
                    }
                }
            }
            val private =
                object : TestClient("http://$REGISTRY_HOST:1") {
                    override fun resolve(host: String) = listOf(InetAddress.getByName("10.0.0.1"))
                }
            failureOf(private) shouldContain "not public (SSRF guard)"
            IndexServer {
                if (it.requestURI.path == "/moved.json") {
                    it.answer(status = 200, body = EMPTY_INDEX)
                } else {
                    it.answer(status = 301, headers = mapOf("Location" to "/moved.json"))
                }
            }.use { TestClient(baseUrl = it.base).fetchIndex().plugins shouldBe emptyList() }
            IndexServer { it.answer(status = 302, headers = mapOf("Location" to "/again")) }.use {
                failureOf(TestClient(baseUrl = it.base)) shouldContain "Too many redirects"
                it.requests.size shouldBe 6
            }
        }

        test("another status, an encoded body and an invalid base URL are refused") {
            IndexServer { it.answer(status = 404) }.use { failureOf(TestClient(baseUrl = it.base)) shouldContain "HTTP 404" }
            IndexServer { it.answer(status = 200, body = EMPTY_INDEX, headers = mapOf("Content-Encoding" to "gzip")) }.use {
                failureOf(TestClient(baseUrl = it.base)) shouldContain "encoded body"
            }
            listOf("", "not a url", "ftp://plugins.kuml.dev", "https://exa mple.com").forEach { base ->
                withClue(base) { failureOf(PluginRegistryClient(baseUrl = base)) shouldContain "not a valid https URL" }
            }
        }

        test("the production class refuses http and another port without a request") {
            IndexServer { it.answer(status = 200, body = EMPTY_INDEX) }.use { server ->
                val port = server.base.substringAfterLast(':')
                failureOf(PluginRegistryClient(baseUrl = "http://127.0.0.1:$port")) shouldContain "Refusing"
                server.requests.size shouldBe 0
            }
            failureOf(PluginRegistryClient(baseUrl = "https://plugins.kuml.dev:8443")) shouldContain "only port 443"
            failureOf(PluginRegistryClient(baseUrl = "https://127.0.0.1")) shouldContain "IP address"
        }

        test("no message repeats a query") {
            IndexServer { it.answer(status = 302, headers = mapOf("Location" to "https://127.0.0.1/x?token=qqzz")) }.use {
                val error = shouldThrow<PluginRegistryException> { TestClient(baseUrl = it.base).fetchIndex() }
                error.stackTraceToString() shouldNotContain "qqzz"
            }
            IndexServer { it.answer(status = 500) }.use {
                failureOf(TestClient(baseUrl = it.base + "?token=qqzz")) shouldNotContain "qqzz"
            }
        }

        test("a response that is not an index is a registry exception without its content") {
            IndexServer { it.answer(status = 200, body = "[\"qqzz\"]") }.use {
                val error = shouldThrow<PluginRegistryException> { TestClient(baseUrl = it.base).fetchIndex() }
                error.stackTraceToString() shouldNotContain "qqzz"
            }
        }
    })
