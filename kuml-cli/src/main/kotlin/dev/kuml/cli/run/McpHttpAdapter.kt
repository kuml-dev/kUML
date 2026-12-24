package dev.kuml.cli.run

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import dev.kuml.cli.ExitCodes
import dev.kuml.cli.KumlVersion
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.net.BindException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors

/**
 * MCP HTTP adapter for `kuml run --adapter mcp`.
 *
 * Starts a lightweight [HttpServer] (JDK standard API, no extra deps)
 * with 5 REST endpoints:
 *
 *  - `POST /run/event` — fire an event
 *  - `GET /run/snapshot` — current state info
 *  - `POST /run/patch` — update variables / force-state
 *  - `POST /run/stop` — terminate and shutdown server
 *  - `GET /run/health` — health check
 *
 * Binds to [requestedPort] (0 = OS-assigned random port) on [bindAddress], which defaults to the
 * loopback interface only. Every request must carry `Authorization: Bearer <token>`, a loopback
 * `Host` header, and no `Origin` header (there is no browser client); bodies are capped at
 * [maxBodyBytes].
 */
@Suppress("DEPRECATION") // com.sun.net.httpserver is intentional JDK API usage
internal class McpHttpAdapter(
    private val manager: RunSessionManager,
    private val requestedPort: Int = 0,
    private val bindAddress: InetAddress = InetAddress.getLoopbackAddress(),
    val token: String = generateToken(),
    private val maxBodyBytes: Int = 64 * 1024,
) {
    private lateinit var server: HttpServer
    private val stopLatch = CountDownLatch(1)
    private val json = Json { ignoreUnknownKeys = true }

    /** Starts the HTTP server. Returns the bound port. */
    fun start(): Int {
        try {
            server = HttpServer.create(InetSocketAddress(bindAddress, requestedPort), 0)
        } catch (_: BindException) {
            System.err.println("kuml run: port $requestedPort is busy")
            throw McpPortBusyException(requestedPort)
        }
        server.executor = Executors.newFixedThreadPool(4)

        guarded(path = "/run/event") { exchange -> handleEvent(exchange) }
        guarded(path = "/run/snapshot") { exchange -> handleSnapshot(exchange) }
        guarded(path = "/run/patch") { exchange -> handlePatch(exchange) }
        guarded(path = "/run/stop") { exchange -> handleStop(exchange) }
        guarded(path = "/run/health") { exchange -> handleHealth(exchange) }

        server.start()
        return (server.address as InetSocketAddress).port
    }

    private fun guarded(
        path: String,
        handler: (HttpExchange) -> Unit,
    ) {
        server.createContext(path) { exchange ->
            try {
                if (!authorised(exchange)) return@createContext
                handler(exchange)
            } finally {
                exchange.close()
            }
        }
    }

    /** Rejects (and answers) requests that fail the token, Host or Origin check. */
    private fun authorised(exchange: HttpExchange): Boolean {
        val host =
            exchange.requestHeaders
                .getFirst("Host")
                ?.substringBeforeLast(':', "")
                ?.ifEmpty { null }
        val rawHost = exchange.requestHeaders.getFirst("Host")
        val hostName =
            when {
                rawHost == null -> null
                rawHost.startsWith("[") -> rawHost.substringBefore(']') + "]"
                else -> host ?: rawHost
            }?.lowercase()
        if (hostName !in ALLOWED_HOSTS) {
            sendJson(exchange = exchange, statusCode = 403, body = """{"error":"forbidden host"}""")
            return false
        }
        if (exchange.requestHeaders.getFirst("Origin") != null) {
            sendJson(exchange = exchange, statusCode = 403, body = """{"error":"forbidden origin"}""")
            return false
        }
        val presented =
            exchange.requestHeaders.getFirst("Authorization")?.removePrefix("Bearer ")?.takeIf {
                exchange.requestHeaders.getFirst("Authorization")!!.startsWith("Bearer ")
            }
        if (presented == null || !tokenEquals(a = presented, b = token)) {
            sendJson(exchange = exchange, statusCode = 401, body = """{"error":"unauthorized"}""")
            return false
        }
        return true
    }

    /** Reads the request body, or answers 413 and returns null if it exceeds [maxBodyBytes]. */
    private fun readBody(exchange: HttpExchange): String? {
        val declared = exchange.requestHeaders.getFirst("Content-Length")?.toLongOrNull()
        if (declared != null && declared > maxBodyBytes) {
            sendJson(exchange = exchange, statusCode = 413, body = """{"error":"request body too large"}""")
            return null
        }
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        exchange.requestBody.use { input ->
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
                if (out.size() > maxBodyBytes) {
                    sendJson(exchange = exchange, statusCode = 413, body = """{"error":"request body too large"}""")
                    return null
                }
            }
        }
        return out.toString(Charsets.UTF_8)
    }

    /** The address the server is bound to (for tests and diagnostics). */
    fun boundAddress(): InetSocketAddress = server.address

    /** Blocks until `POST /run/stop` is called or the session terminates. */
    fun awaitTermination() {
        stopLatch.await()
    }

    /** Stops the server immediately. */
    fun stop() {
        server.stop(0)
        stopLatch.countDown()
    }

    // ── Endpoint handlers ────────────────────────────────────────────────────

    private fun handleEvent(exchange: HttpExchange) {
        if (exchange.requestMethod != "POST") {
            sendJson(exchange = exchange, statusCode = 405, body = """{"error":"method not allowed"}""")
            return
        }
        val body = readBody(exchange) ?: return
        val (eventName, payload) =
            try {
                val obj = json.parseToJsonElement(body).jsonObject
                val name = obj["name"]?.jsonPrimitive?.content ?: ""
                val payloadObj = obj["payload"]?.jsonObject ?: JsonObject(emptyMap())
                val payloadMap = jsonObjectToMap(payloadObj)
                name to payloadMap
            } catch (e: Exception) {
                sendJson(exchange = exchange, statusCode = 400, body = """{"error":"invalid JSON"}""")
                return
            }

        if (eventName.isEmpty()) {
            sendJson(exchange = exchange, statusCode = 400, body = """{"error":"'name' field is required"}""")
            return
        }

        val result = manager.event(eventName = eventName, payload = payload)
        val responseBody =
            when (result) {
                is SessionResult.Ok ->
                    """{"fired":true,"activeStates":${result.activeStates.asJsonArray()},"traceDelta":${result.traceDelta.size},"message":${jsonString(
                        result.message,
                    )}}"""

                is SessionResult.Terminated ->
                    """{"fired":false,"terminated":true,"totalSteps":${result.totalSteps},"message":${jsonString(result.message)}}"""

                is SessionResult.Error ->
                    """{"error":${jsonString(result.message)}}"""
            }
        val code = if (result is SessionResult.Error) 422 else 200
        sendJson(exchange = exchange, statusCode = code, body = responseBody)
    }

    private fun handleSnapshot(exchange: HttpExchange) {
        if (exchange.requestMethod != "GET") {
            sendJson(exchange = exchange, statusCode = 405, body = """{"error":"method not allowed"}""")
            return
        }
        val result = manager.snapshot()
        val responseBody =
            when (result) {
                is SessionResult.Ok ->
                    """{"activeStates":${result.activeStates.asJsonArray()},"stepInfo":${jsonString(result.message)}}"""

                is SessionResult.Terminated ->
                    """{"terminated":true,"totalSteps":${result.totalSteps}}"""

                is SessionResult.Error ->
                    """{"error":${jsonString(result.message)}}"""
            }
        sendJson(exchange = exchange, statusCode = 200, body = responseBody)
    }

    private fun handlePatch(exchange: HttpExchange) {
        if (exchange.requestMethod != "POST") {
            sendJson(exchange = exchange, statusCode = 405, body = """{"error":"method not allowed"}""")
            return
        }
        val body = readBody(exchange) ?: return
        val (variables, forceState) =
            try {
                val obj = json.parseToJsonElement(body).jsonObject
                val vars = obj["variables"]?.jsonObject?.let { jsonObjectToMap(it) } ?: emptyMap()
                val fs = obj["forceState"]?.jsonPrimitive?.content
                vars to fs
            } catch (e: Exception) {
                sendJson(exchange = exchange, statusCode = 400, body = """{"error":"invalid JSON"}""")
                return
            }

        val result = manager.patch(variables = variables, forceState = forceState)
        val responseBody =
            when (result) {
                is SessionResult.Ok ->
                    """{"ok":true,"activeStates":${result.activeStates.asJsonArray()}}"""

                is SessionResult.Terminated ->
                    """{"ok":false,"terminated":true,"totalSteps":${result.totalSteps}}"""

                is SessionResult.Error ->
                    """{"ok":false,"error":${jsonString(result.message)}}"""
            }
        val code = if (result is SessionResult.Error) 422 else 200
        sendJson(exchange = exchange, statusCode = code, body = responseBody)
    }

    private fun handleStop(exchange: HttpExchange) {
        if (exchange.requestMethod != "POST") {
            sendJson(exchange = exchange, statusCode = 405, body = """{"error":"method not allowed"}""")
            return
        }
        val result = manager.stop()
        val totalSteps =
            when (result) {
                is SessionResult.Terminated -> result.totalSteps
                else -> 0L
            }
        sendJson(exchange = exchange, statusCode = 200, body = """{"totalSteps":$totalSteps}""")
        // Shutdown server on a separate thread to allow the response to be flushed
        Thread {
            Thread.sleep(100)
            stop()
        }.also { it.isDaemon = true }.start()
    }

    private fun handleHealth(exchange: HttpExchange) {
        if (exchange.requestMethod != "GET") {
            sendJson(exchange = exchange, statusCode = 405, body = """{"error":"method not allowed"}""")
            return
        }
        val kind =
            when (manager.currentSession) {
                is RunSession.Stm -> "stm"
                is RunSession.Act -> "act"
                null -> "none"
            }
        sendJson(
            exchange = exchange,
            statusCode = 200,
            body = """{"status":"ok","kind":"$kind","version":${jsonString(KumlVersion.version)}}""",
        )
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private fun sendJson(
        exchange: HttpExchange,
        statusCode: Int,
        body: String,
    ) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        exchange.responseHeaders.set("Content-Type", "application/json; charset=utf-8")
        exchange.sendResponseHeaders(statusCode, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }

    private fun jsonObjectToMap(obj: JsonObject): Map<String, Any> =
        obj.mapValues { (_, v) ->
            when {
                v is JsonPrimitive && v.booleanOrNull != null -> v.boolean
                v is JsonPrimitive && v.intOrNull != null -> v.int
                v is JsonPrimitive && v.doubleOrNull != null -> v.double
                v is JsonPrimitive -> v.content
                else -> v.toString()
            }
        }

    private fun jsonString(value: String?): String =
        if (value == null) "null" else "\"${value.replace("\\", "\\\\").replace("\"", "\\\"")}\""

    private fun List<String>.asJsonArray(): String = joinToString(",", "[", "]") { "\"$it\"" }
}

private val ALLOWED_HOSTS = setOf("localhost", "127.0.0.1", "[::1]")

internal fun generateToken(): String {
    val bytes = ByteArray(32)
    SecureRandom().nextBytes(bytes)
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
}

/** Constant-time comparison of two secrets (compares fixed-length digests). */
internal fun tokenEquals(
    a: String,
    b: String,
): Boolean =
    MessageDigest.isEqual(
        MessageDigest.getInstance("SHA-256").digest(a.toByteArray(Charsets.UTF_8)),
        MessageDigest.getInstance("SHA-256").digest(b.toByteArray(Charsets.UTF_8)),
    )

internal class McpPortBusyException(
    port: Int,
) : RuntimeException("Port $port is busy") {
    val exitCode: Int = ExitCodes.RUN_PORT_BUSY
}
