package dev.kuml.ai.acp

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/** In-memory byte pipe with an unbounded buffer (PipedInputStream dislikes short-lived writer threads). */
class TestPipe {
    private val queue = LinkedBlockingQueue<ByteArray>()
    private val eofMarker = ByteArray(0)

    @Volatile private var readerClosed = false

    val output: OutputStream =
        object : OutputStream() {
            override fun write(b: Int) {
                queue.put(byteArrayOf(b.toByte()))
            }

            override fun write(
                b: ByteArray,
                off: Int,
                len: Int,
            ) {
                if (len > 0) queue.put(b.copyOfRange(off, off + len))
            }

            override fun close() {
                queue.put(eofMarker)
            }
        }

    val input: InputStream =
        object : InputStream() {
            private var cur: ByteArray? = null
            private var pos = 0
            private var eof = false

            override fun read(): Int {
                while (true) {
                    if (readerClosed || eof) return -1
                    val c = cur
                    if (c != null && pos < c.size) return c[pos++].toInt() and 0xff
                    val next = queue.poll(50, TimeUnit.MILLISECONDS) ?: continue
                    if (next.isEmpty()) {
                        eof = true
                        return -1
                    }
                    cur = next
                    pos = 0
                }
            }

            override fun read(
                b: ByteArray,
                off: Int,
                len: Int,
            ): Int {
                if (len == 0) return 0
                val first = read()
                if (first < 0) return -1
                b[off] = first.toByte()
                val c = cur
                var n = 1
                if (c != null) {
                    val take = minOf(len - 1, c.size - pos)
                    System.arraycopy(c, pos, b, off + 1, take)
                    pos += take
                    n += take
                }
                return n
            }

            override fun close() {
                readerClosed = true
            }
        }
}

/** Scriptable fake ACP agent. Works in-process (TestPipe) or as a subprocess over stdin/stdout. */
class FakeAgent(
    private val input: InputStream,
    private val output: OutputStream,
) {
    val received = CopyOnWriteArrayList<JsonObject>()
    private val responses = ConcurrentHashMap<Long, CompletableFuture<JsonObject>>()
    private val nextAgentRequestId = AtomicLong(1000)
    private val writeLock = Any()

    @Volatile var protocolVersion: Int = 1

    @Volatile var sessionId: String = "sess-1"

    /** Called (on its own thread) for every client request. Default answers the standard handshake. */
    @Volatile var handler: (FakeAgent, JsonObject) -> Unit = { agent, msg -> agent.defaultHandle(msg) }

    @Volatile var onPrompt: (FakeAgent, JsonElement, JsonObject) -> Unit = { agent, id, _ ->
        agent.update(
            buildJsonObject {
                put("sessionUpdate", "agent_message_chunk")
                put(
                    "content",
                    buildJsonObject {
                        put("type", "text")
                        put("text", "hello")
                    },
                )
            },
        )
        agent.update(
            buildJsonObject {
                put("sessionUpdate", "tool_call")
                put("toolCallId", "t1")
                put("title", "Read file")
                put("status", "pending")
            },
        )
        agent.update(
            buildJsonObject {
                put("sessionUpdate", "tool_call_update")
                put("toolCallId", "t1")
                put("status", "completed")
            },
        )
        agent.update(
            buildJsonObject {
                put("sessionUpdate", "plan")
                put(
                    "entries",
                    buildJsonArray {
                        add(buildJsonObject { put("content", "step one") })
                    },
                )
            },
        )
        agent.reply(id = id, result = buildJsonObject { put("stopReason", "end_turn") })
    }

    fun start(): Thread =
        Thread({ loop() }, "fake-agent").also {
            it.isDaemon = true
            it.start()
        }

    private fun loop() {
        val reader = BufferedReader(InputStreamReader(input, Charsets.UTF_8))
        try {
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isBlank()) continue
                val msg = Json.parseToJsonElement(line).jsonObject
                received.add(msg)
                val method = msg["method"]?.jsonPrimitive?.contentOrNull
                if (method == null) {
                    val id = msg["id"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
                    if (id != null) responses[id]?.complete(msg)
                } else {
                    Thread({ runCatching { handler(this, msg) } }, "fake-agent-handler").apply { isDaemon = true }.start()
                }
            }
        } catch (_: Exception) {
        }
    }

    fun defaultHandle(msg: JsonObject) {
        val id = msg["id"] ?: return
        when (msg["method"]?.jsonPrimitive?.contentOrNull) {
            "initialize" ->
                reply(
                    id = id,
                    result =
                        buildJsonObject {
                            put("protocolVersion", protocolVersion)
                            put("agentCapabilities", buildJsonObject { put("loadSession", false) })
                        },
                )
            "session/new" -> reply(id = id, result = buildJsonObject { put("sessionId", sessionId) })
            "session/prompt" -> onPrompt(this, id, msg["params"]!!.jsonObject)
            else -> error(id = id, code = -32601, message = "method not found")
        }
    }

    fun sendRaw(line: String) {
        synchronized(writeLock) {
            try {
                output.write((line + "\n").toByteArray(Charsets.UTF_8))
                output.flush()
            } catch (_: Exception) {
            }
        }
    }

    fun send(o: JsonObject) = sendRaw(o.toString())

    /** Writes [bytes] bytes of one endless line (no newline), in chunks. */
    fun sendLongLineWithoutNewline(bytes: Int) {
        val chunk = ByteArray(64 * 1024) { 'x'.code.toByte() }
        synchronized(writeLock) {
            try {
                var sent = 0
                while (sent < bytes) {
                    output.write(chunk)
                    sent += chunk.size
                }
                output.flush()
            } catch (_: Exception) {
            }
        }
    }

    fun reply(
        id: JsonElement,
        result: JsonElement,
    ) = send(
        buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", id)
            put("result", result)
        },
    )

    fun error(
        id: JsonElement,
        code: Int,
        message: String,
    ) = send(
        buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", id)
            put(
                "error",
                buildJsonObject {
                    put("code", code)
                    put("message", message)
                },
            )
        },
    )

    fun update(update: JsonObject) = updateFor(forSessionId = sessionId, update = update)

    fun updateFor(
        forSessionId: String,
        update: JsonObject,
    ) = send(
        buildJsonObject {
            put("jsonrpc", "2.0")
            put("method", "session/update")
            put(
                "params",
                buildJsonObject {
                    put("sessionId", forSessionId)
                    put("update", update)
                },
            )
        },
    )

    /** Sends a request to the client and returns the future for its raw response object. */
    fun agentRequest(
        method: String,
        params: JsonObject,
    ): CompletableFuture<JsonObject> {
        val id = nextAgentRequestId.incrementAndGet()
        val future = CompletableFuture<JsonObject>()
        responses[id] = future
        send(
            buildJsonObject {
                put("jsonrpc", "2.0")
                put("id", id)
                put("method", method)
                put("params", params)
            },
        )
        return future
    }

    fun methods(): List<String> = received.mapNotNull { it["method"]?.jsonPrimitive?.contentOrNull }

    fun lastParams(method: String): JsonObject? =
        received.lastOrNull { it["method"]?.jsonPrimitive?.contentOrNull == method }?.get("params")?.jsonObject
}

/** Permission handler that signals [entered] and then blocks until [gate] is completed (deterministic busy slot). */
class BlockingPermissionHandler : AcpPermissionHandler {
    val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
    val entered = kotlinx.coroutines.CompletableDeferred<Unit>()

    override suspend fun decide(request: AcpPermissionRequest): AcpPermissionDecision {
        entered.complete(Unit)
        gate.await()
        return AcpPermissionDecision.Deny
    }
}

/** Output stream whose writes block while [blocked] is set, until [release] is called. */
class GatedOutputStream(
    private val delegate: OutputStream,
) : OutputStream() {
    @Volatile private var latch: java.util.concurrent.CountDownLatch? = null

    fun block() {
        latch = java.util.concurrent.CountDownLatch(1)
    }

    fun release() {
        latch?.countDown()
    }

    private fun await() {
        latch?.await()
    }

    override fun write(b: Int) {
        await()
        delegate.write(b)
    }

    override fun write(
        b: ByteArray,
        off: Int,
        len: Int,
    ) {
        await()
        delegate.write(b, off, len)
    }

    override fun flush() = delegate.flush()

    override fun close() = delegate.close()
}

/** In-process client + fake agent. */
class Harness(
    val root: Path,
    limits: AcpLimits = AcpLimits(),
    permissionHandler: AcpPermissionHandler = DenyAllPermissionHandler,
    writeSink: AcpWriteProposalSink = RejectAllWriteSink,
    clientOutputWrapper: (OutputStream) -> OutputStream = { it },
) : AutoCloseable {
    private val clientToAgent = TestPipe()
    private val agentToClient = TestPipe()
    val agent = FakeAgent(input = clientToAgent.input, output = agentToClient.output)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val client =
        AcpClient.overStreams(
            input = agentToClient.input,
            output = clientOutputWrapper(clientToAgent.output),
            workspaceRoot = root,
            limits = limits,
            permissionHandler = permissionHandler,
            writeSink = writeSink,
            parentScope = scope,
        )

    init {
        agent.start()
    }

    suspend fun session(): String {
        client.initialize()
        return client.newSession(emptyList())
    }

    override fun close() {
        client.close()
        scope.cancel()
    }
}

fun tempWorkspace(): Path = Files.createTempDirectory("acp-ws-").toRealPath()

fun jsonOf(vararg pairs: Pair<String, Any?>): JsonObject =
    buildJsonObject {
        for ((k, v) in pairs) {
            when (v) {
                null -> put(k, JsonNull)
                is String -> put(k, v)
                is Int -> put(k, v)
                is Boolean -> put(k, v)
                is JsonElement -> put(k, v)
                else -> error("unsupported")
            }
        }
    }
