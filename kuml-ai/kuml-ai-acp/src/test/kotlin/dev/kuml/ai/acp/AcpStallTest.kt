package dev.kuml.ai.acp

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.longs.shouldBeGreaterThan
import io.kotest.matchers.longs.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private val windows = System.getProperty("os.name").lowercase().contains("win")

private fun pidAlive(pid: Long): Boolean = ProcessHandle.of(pid).map { it.isAlive }.orElse(false)

private suspend fun awaitDead(pid: Long): Boolean {
    val deadline = System.currentTimeMillis() + 10_000
    while (System.currentTimeMillis() < deadline) {
        if (!pidAlive(pid)) return true
        delay(50)
    }
    return !pidAlive(pid)
}

private fun Harness.chunk(text: String) =
    agent.update(
        buildJsonObject {
            put("sessionUpdate", "agent_message_chunk")
            put(
                "content",
                buildJsonObject {
                    put("type", "text")
                    put("text", text)
                },
            )
        },
    )

private fun JsonObject.errorCode(): String? =
    this["error"]
        ?.jsonObject
        ?.get("code")
        ?.jsonPrimitive
        ?.content

/** Agent stops reading stdin: writes block, and close/timeouts must still be bounded and kill the process. */
class AcpStallTest :
    FunSpec({
        test("stalled stdin: write timeout fails the connection, close returns quickly, process is dead") {
            if (windows) return@test
            runBlocking {
                withTimeout(60.seconds) {
                    val pidFile = Files.createTempFile("acp-pid", ".txt")
                    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
                    val grace = 500.milliseconds
                    val client =
                        AcpClient.launch(
                            config =
                                AcpAgentConfig(
                                    command = fakeAgentCommand("stop-reading", pidFile.toString()),
                                    workingDirectory = tempWorkspace(),
                                    limits = AcpLimits(writeTimeout = 500.milliseconds, shutdownGrace = grace),
                                ),
                            parentScope = scope,
                        )
                    try {
                        client.initialize()
                        val sid = client.newSession(emptyList())
                        val pid = Files.readString(pidFile).trim().toLong()
                        val started = System.nanoTime()
                        shouldThrow<AcpTimeoutException> { client.prompt(sessionId = sid, text = "x".repeat(8 * 1024 * 1024)) }
                            .method shouldBe "write"
                        val closeStart = System.nanoTime()
                        client.close()
                        val closeMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - closeStart)
                        closeMs shouldBeLessThan 3 * grace.inWholeMilliseconds + 2_000
                        TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started) shouldBeLessThan 15_000L
                        awaitDead(pid) shouldBe true
                    } finally {
                        client.close()
                        scope.cancel()
                    }
                }
            }
        }

        test("stalled stdin: promptTimeout is enforced while the write is blocked") {
            if (windows) return@test
            runBlocking {
                withTimeout(60.seconds) {
                    val pidFile = Files.createTempFile("acp-pid", ".txt")
                    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
                    val grace = 500.milliseconds
                    val client =
                        AcpClient.launch(
                            config =
                                AcpAgentConfig(
                                    command = fakeAgentCommand("stop-reading", pidFile.toString()),
                                    workingDirectory = tempWorkspace(),
                                    limits = AcpLimits(promptTimeout = 500.milliseconds, shutdownGrace = grace),
                                ),
                            parentScope = scope,
                        )
                    try {
                        client.initialize()
                        val sid = client.newSession(emptyList())
                        val pid = Files.readString(pidFile).trim().toLong()
                        val start = System.nanoTime()
                        shouldThrow<AcpTimeoutException> { client.prompt(sessionId = sid, text = "x".repeat(8 * 1024 * 1024)) }
                        TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start) shouldBeLessThan 10_000L
                        client.close()
                        awaitDead(pid) shouldBe true
                    } finally {
                        client.close()
                        scope.cancel()
                    }
                }
            }
        }

        test("updates: huge chunks without a consumer stay within the byte budget and text is truncated") {
            runBlocking {
                withTimeout(60.seconds) {
                    val limits = AcpLimits(maxUpdateTextChars = 1024, updateBufferBytes = 64 * 1024)
                    Harness(root = tempWorkspace(), limits = limits).use { h ->
                        h.session()
                        val big = "y".repeat(512 * 1024)
                        repeat(80) {
                            h.chunk(big)
                            delay(5)
                        }
                        h.chunk("marker")
                        val deadline = System.currentTimeMillis() + 20_000
                        while (h.client.droppedUpdateCount < 40 && System.currentTimeMillis() < deadline) delay(50)
                        h.client.droppedUpdateCount shouldBeGreaterThan 0L
                        val first = h.client.updates.first() as AcpUpdate.AgentMessageChunk
                        first.text.length shouldBe 1024
                        first.truncated shouldBe true
                    }
                }
            }
        }

        test("updates: unknown or huge sessionId is dropped, not buffered") {
            runBlocking {
                withTimeout(60.seconds) {
                    Harness(root = tempWorkspace()).use { h ->
                        h.session()
                        val empty =
                            buildJsonObject {
                                put("sessionUpdate", "agent_message_chunk")
                                put("content", buildJsonObject { put("text", "") })
                            }
                        val hugeId = "A".repeat(1024 * 1024)
                        repeat(20) { h.agent.updateFor(forSessionId = hugeId, update = empty) }
                        h.agent.updateFor(forSessionId = "other-session", update = empty)
                        h.chunk("marker")
                        val deadline = System.currentTimeMillis() + 20_000
                        while (h.client.droppedUpdateCount < 21 && System.currentTimeMillis() < deadline) delay(50)
                        h.client.droppedUpdateCount shouldBe 21L
                        val first = h.client.updates.first() as AcpUpdate.AgentMessageChunk
                        first.text shouldBe "marker"
                    }
                }
            }
        }

        test("agent requests: flooding while all slots are busy ends the connection") {
            runBlocking {
                withTimeout(60.seconds) {
                    val handler = BlockingPermissionHandler()
                    var gated: GatedOutputStream? = null
                    Harness(
                        root = tempWorkspace(),
                        limits = AcpLimits(maxConcurrentAgentRequests = 1, permissionTimeout = 30.seconds, writeTimeout = 50.seconds),
                        permissionHandler = handler,
                        clientOutputWrapper = { GatedOutputStream(it).also { g -> gated = g } },
                    ).use { h ->
                        try {
                            h.session()
                            // The first permission request occupies the only slot until handler.gate is completed.
                            h.agent.agentRequest(
                                method = "session/request_permission",
                                params = buildJsonObject { put("sessionId", "sess-1") },
                            )
                            handler.entered.await()
                            // Hold client writes so "busy" replies pile up instead of completing in microseconds.
                            gated!!.block()
                            repeat(40) {
                                h.agent.agentRequest(method = "fs/read_text_file", params = buildJsonObject { put("sessionId", "sess-1") })
                            }
                            shouldThrow<AcpProtocolException> { withTimeout(10.seconds) { h.client.updates.first() } }
                        } finally {
                            handler.gate.complete(Unit)
                            gated?.release()
                        }
                    }
                }
            }
        }

        test("read_text_file: line and limit near Int.MAX_VALUE do not overflow") {
            runBlocking {
                withTimeout(30.seconds) {
                    val root = tempWorkspace()
                    Files.writeString(root.resolve("a.txt"), "one\ntwo\nthree\nfour")
                    Harness(root = root).use { h ->
                        h.session()
                        val reply =
                            h.agent
                                .agentRequest(
                                    method = "fs/read_text_file",
                                    params =
                                        buildJsonObject {
                                            put("sessionId", "sess-1")
                                            put("path", root.resolve("a.txt").toString())
                                            put("line", 2)
                                            put("limit", Int.MAX_VALUE)
                                        },
                                ).get(10, TimeUnit.SECONDS)
                        reply.errorCode() shouldBe null
                        reply["result"]!!.jsonObject["content"]!!.jsonPrimitive.content shouldBe "two\nthree\nfour"
                        reply.toString() shouldNotContain "internal error"
                    }
                }
            }
        }
    })
