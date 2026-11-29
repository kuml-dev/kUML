package dev.kuml.ai.acp

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.nio.file.Files
import java.nio.file.Path
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private suspend fun awaitUntil(
    timeoutMs: Long = 10_000,
    condition: () -> Boolean,
): Boolean {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (System.currentTimeMillis() < deadline) {
        if (condition()) return true
        delay(50)
    }
    return condition()
}

private fun pidAlive(pid: Long): Boolean = ProcessHandle.of(pid).map { it.isAlive }.orElse(false)

private val windows = System.getProperty("os.name").lowercase().contains("win")

private fun subprocessClient(
    mode: String,
    limits: AcpLimits,
    scope: CoroutineScope,
    vararg extra: String,
): AcpClient =
    AcpClient.launch(
        config = AcpAgentConfig(command = fakeAgentCommand(mode, *extra), workingDirectory = tempWorkspace(), limits = limits),
        parentScope = scope,
    )

class AcpRobustnessTest :
    FunSpec({
        test("limits: oversized line in-process aborts with LINE_TOO_LONG and fails the flow") {
            runBlocking {
                withTimeout(30.seconds) {
                    Harness(root = tempWorkspace(), limits = AcpLimits(maxLineBytes = 64 * 1024)).use { h ->
                        h.agent.handler = { a, _ -> a.sendLongLineWithoutNewline(10 * 1024 * 1024) }
                        val e = shouldThrow<AcpProtocolException> { h.client.initialize() }
                        e.kind shouldBe AcpProtocolException.Kind.LINE_TOO_LONG
                        shouldThrow<AcpProtocolException> { h.client.updates.toList() }.kind shouldBe
                            AcpProtocolException.Kind.LINE_TOO_LONG
                    }
                }
            }
        }

        test("limits: oversized line from a subprocess ends the connection and the process") {
            if (windows) return@test
            runBlocking {
                withTimeout(60.seconds) {
                    val pidFile = Files.createTempFile("acp-pid", ".txt")
                    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
                    val client =
                        subprocessClient(
                            mode = "oversize",
                            limits = AcpLimits(maxLineBytes = 64 * 1024, shutdownGrace = 500.milliseconds),
                            scope = scope,
                            pidFile.toString(),
                        )
                    try {
                        shouldThrow<AcpProtocolException> { client.initialize() }.kind shouldBe AcpProtocolException.Kind.LINE_TOO_LONG
                        val pid = Files.readString(pidFile).trim().toLong()
                        awaitUntil { !pidAlive(pid) } shouldBe true
                    } finally {
                        client.close()
                        scope.cancel()
                    }
                }
            }
        }

        test("timeout: agent never answers initialize (subprocess hang) and close kills it") {
            if (windows) return@test
            runBlocking {
                withTimeout(60.seconds) {
                    val pidFile = Files.createTempFile("acp-pid", ".txt")
                    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
                    val client =
                        subprocessClient(
                            mode = "hang",
                            limits = AcpLimits(requestTimeout = 500.milliseconds, shutdownGrace = 500.milliseconds),
                            scope = scope,
                            pidFile.toString(),
                        )
                    try {
                        shouldThrow<AcpTimeoutException> { client.initialize() }.method shouldBe "initialize"
                        val pid = Files.readString(pidFile).trim().toLong()
                        pidAlive(pid) shouldBe true
                        client.close()
                        awaitUntil { !pidAlive(pid) } shouldBe true
                    } finally {
                        client.close()
                        scope.cancel()
                    }
                }
            }
        }

        test("timeout: prompt timeout sends session/cancel") {
            runBlocking {
                withTimeout(30.seconds) {
                    Harness(
                        root = tempWorkspace(),
                        limits = AcpLimits(promptTimeout = 300.milliseconds, shutdownGrace = 200.milliseconds),
                    ).use { h ->
                        h.agent.onPrompt = { _, _, _ -> }
                        val sid = h.session()
                        shouldThrow<AcpTimeoutException> { h.client.prompt(sessionId = sid, text = "x") }.method shouldBe "session/prompt"
                        awaitUntil { "session/cancel" in h.agent.methods() } shouldBe true
                    }
                }
            }
        }

        test("process tree: closing the client also kills a child of the agent") {
            if (windows) return@test
            runBlocking {
                withTimeout(60.seconds) {
                    val pidFile = Files.createTempFile("acp-pid", ".txt")
                    val childFile = Files.createTempFile("acp-child", ".txt")
                    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
                    val client =
                        subprocessClient(
                            mode = "spawn-child",
                            limits = AcpLimits(shutdownGrace = 500.milliseconds),
                            scope = scope,
                            pidFile.toString(),
                            childFile.toString(),
                        )
                    try {
                        client.initialize()
                        val child = Files.readString(childFile).trim().toLong()
                        pidAlive(child) shouldBe true
                        client.close()
                        awaitUntil { !pidAlive(child) } shouldBe true
                        awaitUntil { !pidAlive(Files.readString(pidFile).trim().toLong()) } shouldBe true
                    } finally {
                        client.close()
                        scope.cancel()
                    }
                }
            }
        }

        test("malformed: garbage line fails pending requests and the flow") {
            runBlocking {
                withTimeout(30.seconds) {
                    Harness(root = tempWorkspace()).use { h ->
                        h.agent.handler = { a, _ -> a.sendRaw("not json at all") }
                        shouldThrow<AcpProtocolException> { h.client.initialize() }.kind shouldBe AcpProtocolException.Kind.MALFORMED_JSON
                        shouldThrow<AcpProtocolException> { h.client.updates.toList() }
                    }
                }
            }
        }

        test("malformed: response with a wrong shape is INVALID_RESPONSE") {
            runBlocking {
                withTimeout(30.seconds) {
                    Harness(root = tempWorkspace()).use { h ->
                        h.agent.handler = { a, m -> a.reply(id = m["id"]!!, result = jsonOf("unexpected" to "x")) }
                        shouldThrow<AcpProtocolException> { h.client.initialize() }.kind shouldBe AcpProtocolException.Kind.INVALID_RESPONSE
                    }
                }
            }
        }

        test("malformed: response with unknown id is ignored") {
            runBlocking {
                withTimeout(30.seconds) {
                    Harness(root = tempWorkspace()).use { h ->
                        h.agent.sendRaw("""{"jsonrpc":"2.0","id":99999,"result":{}}""")
                        h.client.initialize().protocolVersion shouldBe 1
                    }
                }
            }
        }

        test("exit-early: agent dies right away gives AcpClosedException") {
            if (windows) return@test
            runBlocking {
                withTimeout(60.seconds) {
                    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
                    val client = subprocessClient(mode = "exit-early", limits = AcpLimits(requestTimeout = 20.seconds), scope = scope)
                    try {
                        val e = shouldThrow<AcpClosedException> { client.initialize() }
                        e.exitCode shouldBe 3
                    } finally {
                        client.close()
                        scope.cancel()
                    }
                }
            }
        }

        test("cancel: cancelling the prompt coroutine sends session/cancel; close is idempotent") {
            runBlocking {
                withTimeout(30.seconds) {
                    Harness(root = tempWorkspace(), limits = AcpLimits(shutdownGrace = 200.milliseconds)).use { h ->
                        h.agent.onPrompt = { _, _, _ -> }
                        val sid = h.session()
                        val job = launch { h.client.prompt(sessionId = sid, text = "x") }
                        awaitUntil { "session/prompt" in h.agent.methods() } shouldBe true
                        job.cancel()
                        awaitUntil { "session/cancel" in h.agent.methods() } shouldBe true
                        h.client.close()
                        h.client.close()
                    }
                }
            }
        }

        test("cancel: an outer withTimeout around prompt still sends session/cancel") {
            runBlocking {
                withTimeout(30.seconds) {
                    Harness(root = tempWorkspace(), limits = AcpLimits(shutdownGrace = 200.milliseconds)).use { h ->
                        h.agent.onPrompt = { _, _, _ -> }
                        val sid = h.session()
                        shouldThrow<TimeoutCancellationException> {
                            withTimeout(
                                300.milliseconds,
                            ) { h.client.prompt(sessionId = sid, text = "x") }
                        }
                        awaitUntil { "session/cancel" in h.agent.methods() } shouldBe true
                    }
                }
            }
        }

        test("malformed: wrongly shaped method is a protocol error, not a closed connection") {
            runBlocking {
                withTimeout(30.seconds) {
                    Harness(root = tempWorkspace()).use { h ->
                        h.agent.handler = { a, _ -> a.sendRaw("""{"jsonrpc":"2.0","method":{}}""") }
                        shouldThrow<AcpProtocolException> { h.client.initialize() }.kind shouldBe AcpProtocolException.Kind.INVALID_RESPONSE
                    }
                }
            }
        }

        test("limits: maxReadFileBytes must stay below Int.MAX_VALUE") {
            shouldThrow<IllegalArgumentException> { AcpLimits(maxReadFileBytes = Int.MAX_VALUE.toLong()) }
            shouldThrow<IllegalArgumentException> { AcpLimits(maxReadFileBytes = 0) }
        }

        test("cancel: cancelling the parent scope terminates the agent process") {
            if (windows) return@test
            runBlocking {
                withTimeout(60.seconds) {
                    val pidFile = Files.createTempFile("acp-pid", ".txt")
                    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
                    val client =
                        subprocessClient(
                            mode = "happy",
                            limits = AcpLimits(shutdownGrace = 500.milliseconds),
                            scope = scope,
                            pidFile.toString(),
                        )
                    try {
                        client.initialize()
                        val pid = Files.readString(pidFile).trim().toLong()
                        pidAlive(pid) shouldBe true
                        scope.cancel()
                        awaitUntil { !pidAlive(pid) } shouldBe true
                    } finally {
                        client.close()
                    }
                }
            }
        }

        test("version: agent reporting version 2 or 0 is rejected") {
            for (version in listOf(2, 0)) {
                runBlocking {
                    withTimeout(30.seconds) {
                        Harness(root = tempWorkspace()).use { h ->
                            h.agent.protocolVersion = version
                            shouldThrow<AcpProtocolException> { h.client.initialize() }.kind shouldBe
                                AcpProtocolException.Kind.UNSUPPORTED_VERSION
                        }
                    }
                }
            }
        }

        test("secrets: no secret in exception messages or toString of config and spec") {
            val secret = "s3cr3t-TOKEN-123"
            val config =
                AcpAgentConfig(
                    command = listOf("agent", "--api-key=$secret"),
                    environment = mapOf("SECRET_TOKEN" to secret),
                    workingDirectory = Path.of("."),
                )
            config.toString() shouldNotContain secret
            AcpMcpServerSpec(name = "kuml", command = "x", args = listOf(secret), env = mapOf("K" to secret)).toString() shouldNotContain
                secret

            val messages = mutableListOf<String>()
            runBlocking {
                withTimeout(30.seconds) {
                    Harness(
                        root = tempWorkspace(),
                        limits = AcpLimits(promptTimeout = 200.milliseconds, shutdownGrace = 100.milliseconds),
                    ).use { h ->
                        h.agent.onPrompt = { _, _, _ -> }
                        val sid = h.session()
                        messages += runCatching { h.client.prompt(sessionId = sid, text = secret) }.exceptionOrNull()?.message.orEmpty()
                        h.client.close()
                        messages += runCatching { h.client.prompt(sessionId = sid, text = secret) }.exceptionOrNull()?.message.orEmpty()
                    }
                    Harness(root = tempWorkspace()).use { h ->
                        h.agent.handler = { a, _ -> a.sendRaw("garbage $secret") }
                        messages += runCatching { h.client.initialize() }.exceptionOrNull()?.message.orEmpty()
                    }
                }
            }
            messages.forEach { it shouldNotContain secret }
            messages.none { it.isBlank() } shouldBe true
        }
    })
