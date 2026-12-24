package dev.kuml.cli.run

import dev.kuml.runtime.snapshot.MigrationPolicy
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.net.HttpURLConnection
import java.net.URI

private const val TEST_TOKEN = "test-token-123"

private val STM_SCRIPT =
    """
    stateDiagram(name = "TrafficLight") {
        val init = initialState()
        val red = state(name = "Red")
        val green = state(name = "Green")
        val off = finalState(name = "Off")
        transition(source = init, target = red)
        transition(source = red, target = green) { trigger = "timer60s" }
        transition(source = green, target = off) { trigger = "powerOff" }
    }
    """.trimIndent()

private fun makeManager(script: String = STM_SCRIPT): RunSessionManager {
    val manager = RunSessionManager()
    manager.start(
        scriptText = script,
        scriptName = "test.kuml.kts",
        restoreFrom = null,
        migrationPolicy = MigrationPolicy.AcceptIfFingerprintMatches,
    )
    return manager
}

private fun httpPost(
    port: Int,
    path: String,
    body: String,
    headers: Map<String, String> = mapOf("Authorization" to "Bearer $TEST_TOKEN"),
): Pair<Int, String> {
    val conn = URI("http://localhost:$port$path").toURL().openConnection() as HttpURLConnection
    headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
    conn.requestMethod = "POST"
    conn.doOutput = true
    conn.setRequestProperty("Content-Type", "application/json")
    val bytes = body.toByteArray()
    conn.setRequestProperty("Content-Length", bytes.size.toString())
    conn.outputStream.use { it.write(bytes) }
    val code = conn.responseCode
    val text =
        if (code < 400) {
            conn.inputStream.bufferedReader().readText()
        } else {
            conn.errorStream?.bufferedReader()?.readText() ?: ""
        }
    return code to text
}

private fun httpGet(
    port: Int,
    path: String,
    headers: Map<String, String> = mapOf("Authorization" to "Bearer $TEST_TOKEN"),
): Pair<Int, String> {
    val conn = URI("http://localhost:$port$path").toURL().openConnection() as HttpURLConnection
    headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
    conn.requestMethod = "GET"
    val code = conn.responseCode
    val text =
        if (code < 400) {
            conn.inputStream.bufferedReader().readText()
        } else {
            conn.errorStream?.bufferedReader()?.readText() ?: ""
        }
    return code to text
}

class McpHttpAdapterTest :
    FunSpec({

        // ── 1. POST /run/event returns active states ───────────────────────────

        test("POST /run/event returns active states") {
            val manager = makeManager()
            val adapter = McpHttpAdapter(manager = manager, requestedPort = 0, token = TEST_TOKEN)
            val port = adapter.start()
            try {
                val (code, body) = httpPost(port = port, path = "/run/event", body = """{"name":"timer60s"}""")
                code shouldBe 200
                body shouldContain "activeStates"
                body shouldContain "fired"
            } finally {
                adapter.stop()
            }
        }

        // ── 2. GET /run/snapshot returns state info ───────────────────────────

        test("GET /run/snapshot returns state info") {
            val manager = makeManager()
            val adapter = McpHttpAdapter(manager = manager, requestedPort = 0, token = TEST_TOKEN)
            val port = adapter.start()
            try {
                val (code, body) = httpGet(port = port, path = "/run/snapshot")
                code shouldBe 200
                body shouldContain "activeStates"
            } finally {
                adapter.stop()
            }
        }

        // ── 3. POST /run/patch updates variables ──────────────────────────────

        test("POST /run/patch updates variables") {
            val manager = makeManager()
            val adapter = McpHttpAdapter(manager = manager, requestedPort = 0, token = TEST_TOKEN)
            val port = adapter.start()
            try {
                val (code, body) = httpPost(port = port, path = "/run/patch", body = """{"variables":{"counter":1}}""")
                code shouldBe 200
                body shouldContain "ok"
            } finally {
                adapter.stop()
            }
        }

        // ── 4. GET /run/health returns ok ─────────────────────────────────────

        test("GET /run/health returns ok") {
            val manager = makeManager()
            val adapter = McpHttpAdapter(manager = manager, requestedPort = 0, token = TEST_TOKEN)
            val port = adapter.start()
            try {
                val (code, body) = httpGet(port = port, path = "/run/health")
                code shouldBe 200
                body shouldContain "ok"
                body shouldContain "version"
            } finally {
                adapter.stop()
            }
        }

        // ── 5. POST /run/stop terminates server ───────────────────────────────

        test("POST /run/stop terminates server") {
            val manager = makeManager()
            val adapter = McpHttpAdapter(manager = manager, requestedPort = 0, token = TEST_TOKEN)
            val port = adapter.start()
            val (code, body) = httpPost(port = port, path = "/run/stop", body = "")
            code shouldBe 200
            body shouldContain "totalSteps"
            // Wait briefly for the server to shut down
            Thread.sleep(300)
        }

        // ── 6. Port 0 binds random free port ─────────────────────────────────

        test("port 0 binds random free port") {
            val manager = makeManager()
            val adapter = McpHttpAdapter(manager = manager, requestedPort = 0, token = TEST_TOKEN)
            val port = adapter.start()
            try {
                port shouldBeGreaterThan 0
            } finally {
                adapter.stop()
            }
        }

        // ── S1/T4: hardening ──────────────────────────────────────────────────

        test("request without token is rejected with 401") {
            val adapter = McpHttpAdapter(manager = makeManager(), requestedPort = 0, token = TEST_TOKEN)
            val port = adapter.start()
            try {
                httpGet(port = port, path = "/run/health", headers = emptyMap()).first shouldBe 401
            } finally {
                adapter.stop()
            }
        }

        test("request with wrong token is rejected with 401") {
            val adapter = McpHttpAdapter(manager = makeManager(), requestedPort = 0, token = TEST_TOKEN)
            val port = adapter.start()
            try {
                httpGet(port = port, path = "/run/health", headers = mapOf("Authorization" to "Bearer nope")).first shouldBe 401
            } finally {
                adapter.stop()
            }
        }

        test("foreign Host header is rejected with 403") {
            val adapter = McpHttpAdapter(manager = makeManager(), requestedPort = 0, token = TEST_TOKEN)
            val port = adapter.start()
            try {
                // HttpURLConnection restricts the Host header; use a raw socket instead.
                java.net.Socket("127.0.0.1", port).use { s ->
                    s.getOutputStream().write(
                        "GET /run/health HTTP/1.1\r\nHost: evil.example\r\nAuthorization: Bearer $TEST_TOKEN\r\nConnection: close\r\n\r\n"
                            .toByteArray(),
                    )
                    s.getInputStream().bufferedReader().readLine() shouldContain "403"
                }
            } finally {
                adapter.stop()
            }
        }

        test("request with an Origin header is rejected with 403") {
            val adapter = McpHttpAdapter(manager = makeManager(), requestedPort = 0, token = TEST_TOKEN)
            val port = adapter.start()
            try {
                java.net.Socket("127.0.0.1", port).use { s ->
                    s.getOutputStream().write(
                        "GET /run/health HTTP/1.1\r\nHost: localhost\r\nOrigin: http://evil.example\r\nAuthorization: Bearer $TEST_TOKEN\r\nConnection: close\r\n\r\n"
                            .toByteArray(),
                    )
                    s.getInputStream().bufferedReader().readLine() shouldContain "403"
                }
            } finally {
                adapter.stop()
            }
        }

        test("oversized body is rejected with 413") {
            val adapter = McpHttpAdapter(manager = makeManager(), requestedPort = 0, token = TEST_TOKEN)
            val port = adapter.start()
            try {
                // Send only the headers with an oversized Content-Length: the server answers 413 from the
                // declared length without draining the body, so writing a real body would race with the reset.
                java.net.Socket("127.0.0.1", port).use { s ->
                    s.soTimeout = 10_000
                    s.getOutputStream().write(
                        (
                            "POST /run/event HTTP/1.1\r\nHost: localhost\r\nAuthorization: Bearer $TEST_TOKEN\r\n" +
                                "Content-Type: application/json\r\nContent-Length: ${1024 * 1024 + 64}\r\nConnection: close\r\n\r\n"
                        ).toByteArray(),
                    )
                    s.getOutputStream().flush()
                    s.getInputStream().bufferedReader().readLine() shouldContain "413"
                }
            } finally {
                adapter.stop()
            }
        }

        test("server is bound to a loopback address only") {
            val adapter = McpHttpAdapter(manager = makeManager(), requestedPort = 0, token = TEST_TOKEN)
            adapter.start()
            try {
                java.net.InetAddress
                    .getLoopbackAddress()
                    .isLoopbackAddress shouldBe true
                adapter.boundAddress().address.isLoopbackAddress shouldBe true
            } finally {
                adapter.stop()
            }
        }

        test("terminated message containing quotes still yields valid JSON") {
            val manager = makeManager()
            val adapter = McpHttpAdapter(manager = manager, requestedPort = 0, token = TEST_TOKEN)
            val port = adapter.start()
            try {
                httpPost(port = port, path = "/run/event", body = """{"name":"timer60s"}""")
                val (_, body) = httpPost(port = port, path = "/run/event", body = """{"name":"powerOff"}""")
                val (_, after) = httpPost(port = port, path = "/run/event", body = """{"name":"x\"y"}""")
                kotlinx.serialization.json.Json
                    .parseToJsonElement(body)
                kotlinx.serialization.json.Json
                    .parseToJsonElement(after)
            } finally {
                adapter.stop()
            }
        }
    })
