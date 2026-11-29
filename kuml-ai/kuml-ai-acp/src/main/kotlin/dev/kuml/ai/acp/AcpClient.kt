package dev.kuml.ai.acp

import dev.kuml.ai.acp.process.AcpProcessHandle
import dev.kuml.ai.acp.protocol.ACP_PROTOCOL_VERSION
import dev.kuml.ai.acp.protocol.AcpJson
import dev.kuml.ai.acp.protocol.CancelNotification
import dev.kuml.ai.acp.protocol.ClientCapabilities
import dev.kuml.ai.acp.protocol.EnvVariable
import dev.kuml.ai.acp.protocol.FsCapabilities
import dev.kuml.ai.acp.protocol.InitializeParams
import dev.kuml.ai.acp.protocol.InitializeResultDto
import dev.kuml.ai.acp.protocol.McpServerDto
import dev.kuml.ai.acp.protocol.NewSessionParams
import dev.kuml.ai.acp.protocol.NewSessionResult
import dev.kuml.ai.acp.protocol.PermissionOptionDto
import dev.kuml.ai.acp.protocol.PermissionOutcomeDto
import dev.kuml.ai.acp.protocol.PromptParams
import dev.kuml.ai.acp.protocol.PromptResult
import dev.kuml.ai.acp.protocol.ReadTextFileParams
import dev.kuml.ai.acp.protocol.ReadTextFileResult
import dev.kuml.ai.acp.protocol.RequestPermissionParams
import dev.kuml.ai.acp.protocol.RequestPermissionResult
import dev.kuml.ai.acp.protocol.TextBlock
import dev.kuml.ai.acp.protocol.WriteTextFileParams
import dev.kuml.ai.acp.transport.LineFramedTransport
import dev.kuml.ai.acp.transport.TransportWriteException
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.LinkOption
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Duration

private val logger = KotlinLogging.logger {}

private const val JSONRPC_METHOD_NOT_FOUND = -32601
private const val JSONRPC_INVALID_PARAMS = -32602
private const val JSONRPC_INTERNAL = -32603
private const val APP_ERROR = -32000
private const val MAX_PENDING_BUSY_REPLIES = 16
private const val MAX_META_TEXT_CHARS = 4096
private const val MAX_PLAN_ENTRIES = 100
private const val LOG_METHOD_MAX_CHARS = 64

/** JSON-RPC error to send back to the agent. Texts are generic on purpose (no paths, no contents). */
private class RpcError(
    val code: Int,
    message: String,
) : Exception(message)

private class Pending(
    val method: String,
    val deferred: CompletableDeferred<JsonElement>,
)

/**
 * Minimal Agent Client Protocol client (protocol version 1, stdio, one JSON message per line).
 *
 * Security stance: file access only below the workspace root, writes only as proposals, permissions denied
 * by default, no terminal capability, hard limits and timeouts everywhere, no secrets in logs or exceptions.
 */
public class AcpClient internal constructor(
    input: InputStream,
    output: OutputStream,
    private val process: AcpProcessHandle?,
    private val limits: AcpLimits,
    private val pathGuard: AcpPathGuard,
    private val permissionHandler: AcpPermissionHandler,
    private val writeSink: AcpWriteProposalSink,
    parentScope: CoroutineScope,
) : AutoCloseable {
    private val transport =
        LineFramedTransport(input = input, output = output, maxLineBytes = limits.maxLineBytes, writeTimeout = limits.writeTimeout)
    private val scope = CoroutineScope(parentScope.coroutineContext + SupervisorJob(parentScope.coroutineContext[Job]))
    private val pending = ConcurrentHashMap<Long, Pending>()
    private val knownSessions: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val nextId = AtomicLong(0)
    private val closed = AtomicBoolean(false)
    private val failure = AtomicReference<Throwable?>(null)
    private val droppedUpdates = AtomicLong(0)
    private val bufferedUpdateBytes = AtomicLong(0)
    private val busyRepliesInFlight = AtomicInteger(0)
    private val agentRequestSlots = Semaphore(limits.maxConcurrentAgentRequests)
    private val updateChannel =
        Channel<AcpUpdate>(
            capacity = limits.updateBufferCapacity,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
            onUndeliveredElement = {
                droppedUpdates.incrementAndGet()
                releaseUpdateBytes(it)
            },
        )
    private val readerJob: Job

    /** Updates of all sessions. Buffered (oldest dropped on count overflow, newest on byte-budget overflow, see [droppedUpdateCount]); single consumer. */
    public val updates: Flow<AcpUpdate> = updateChannel.receiveAsFlow().onEach { releaseUpdateBytes(it) }

    public val droppedUpdateCount: Long get() = droppedUpdates.get()

    init {
        readerJob = scope.launch(Dispatchers.IO) { readLoop() }
        // Cancelling the parent scope must not leave an agent process behind. The watcher reacts to the
        // cancellation itself (a job completion handler would wait for the uninterruptible blocking read).
        scope.launch(Dispatchers.Unconfined) {
            try {
                awaitCancellation()
            } finally {
                if (!closed.get()) {
                    Thread({ fail(cause = AcpClosedException(process?.exitCodeOrNull()), normalClose = false) }, "acp-client-scope-cancel")
                        .apply { isDaemon = true }
                        .start()
                }
            }
        }
    }

    public suspend fun initialize(): AcpInitializeResult {
        val params =
            InitializeParams(
                protocolVersion = ACP_PROTOCOL_VERSION,
                clientCapabilities =
                    ClientCapabilities(
                        fs = FsCapabilities(readTextFile = true, writeTextFile = true),
                        terminal = false,
                    ),
            )
        val result =
            decode(
                InitializeResultDto.serializer(),
                request(
                    method = "initialize",
                    params = encode(serializer = InitializeParams.serializer(), value = params),
                    timeout = limits.requestTimeout,
                ),
            )
        if (result.protocolVersion != ACP_PROTOCOL_VERSION) throw AcpProtocolException(AcpProtocolException.Kind.UNSUPPORTED_VERSION)
        val loadSession =
            result.agentCapabilities
                ?.get("loadSession")
                ?.jsonPrimitive
                ?.contentOrNull == "true"
        return AcpInitializeResult(protocolVersion = result.protocolVersion, loadSessionSupported = loadSession)
    }

    public suspend fun newSession(mcpServers: List<AcpMcpServerSpec>): String {
        val dto =
            NewSessionParams(
                cwd = pathGuard.root.toString(),
                mcpServers =
                    mcpServers.map { spec ->
                        McpServerDto(
                            name = spec.name,
                            command = spec.command,
                            args = spec.args,
                            env = spec.env.map { (k, v) -> EnvVariable(name = k, value = v) },
                        )
                    },
            )
        val result =
            decode(
                NewSessionResult.serializer(),
                request(
                    method = "session/new",
                    params = encode(serializer = NewSessionParams.serializer(), value = dto),
                    timeout = limits.requestTimeout,
                ),
            )
        if (result.sessionId.length > MAX_SESSION_ID_CHARS) {
            throw AcpProtocolException(AcpProtocolException.Kind.INVALID_RESPONSE)
        }
        knownSessions.add(result.sessionId)
        return result.sessionId
    }

    /** Sends a prompt and returns the stop reason. Cancelling the calling coroutine sends `session/cancel`. */
    public suspend fun prompt(
        sessionId: String,
        text: String,
    ): String {
        val params = PromptParams(sessionId = sessionId, prompt = listOf(TextBlock(text = text)))
        val result =
            decode(
                PromptResult.serializer(),
                request(
                    method = "session/prompt",
                    params = encode(serializer = PromptParams.serializer(), value = params),
                    timeout = limits.promptTimeout,
                    cancelSessionId = sessionId,
                ),
            )
        return result.stopReason
    }

    public suspend fun cancel(sessionId: String) {
        sendNotification(
            method = "session/cancel",
            params = encode(serializer = CancelNotification.serializer(), value = CancelNotification(sessionId = sessionId)),
        )
    }

    /** Idempotent. Blocks for at most a few grace periods while the agent process is shut down. */
    override fun close() {
        fail(cause = AcpClosedException(process?.exitCodeOrNull()), normalClose = true)
    }

    // ── request/response plumbing ──────────────────────────────────────────

    private suspend fun request(
        method: String,
        params: JsonElement,
        timeout: Duration,
        cancelSessionId: String? = null,
    ): JsonElement {
        failure.get()?.let { throw it }
        val id = nextId.incrementAndGet()
        val entry = Pending(method = method, deferred = CompletableDeferred())
        pending[id] = entry
        try {
            // withTimeoutOrNull only swallows its own timeout; a caller's outer timeout still arrives as a
            // CancellationException below and is handled under NonCancellable. The send is inside the timeout
            // so a stalled write cannot outlive it.
            val result =
                withTimeoutOrNull(timeout) {
                    send(
                        buildJsonObject {
                            put("jsonrpc", "2.0")
                            put("id", id)
                            put("method", method)
                            put("params", params)
                        },
                    )
                    entry.deferred.await()
                }
            if (result == null && !entry.deferred.isCompleted) {
                if (cancelSessionId != null) withContext(NonCancellable) { abortPrompt(sessionId = cancelSessionId, entry = entry) }
                throw AcpTimeoutException(method)
            }
            return result ?: entry.deferred.await()
        } catch (e: CancellationException) {
            if (cancelSessionId != null) withContext(NonCancellable) { abortPrompt(sessionId = cancelSessionId, entry = entry) }
            throw e
        } finally {
            pending.remove(id)
        }
    }

    private suspend fun abortPrompt(
        sessionId: String,
        entry: Pending,
    ) {
        // Both steps are bounded: a stuck agent must not keep the aborted prompt() from returning.
        withTimeoutOrNull(limits.shutdownGrace) {
            try {
                this@AcpClient.cancel(sessionId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.debug { "ACP: session/cancel could not be sent" }
            }
        }
        // Give the agent a moment to answer the cancelled prompt, then stop waiting.
        withTimeoutOrNull(limits.shutdownGrace) {
            try {
                entry.deferred.await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The agent's answer (error or not) is irrelevant after an abort.
            }
        }
    }

    private suspend fun send(message: JsonObject) {
        try {
            transport.writeLine(AcpJson.encodeToString(JsonObject.serializer(), message))
        } catch (e: TransportWriteException) {
            // The stream is stuck or out of sync: end the connection (and kill the agent) without blocking the caller.
            val cause: Throwable =
                if (e.kind ==
                    TransportWriteException.Kind.TIMEOUT
                ) {
                    AcpTimeoutException("write")
                } else {
                    AcpClosedException(process?.exitCodeOrNull())
                }
            failAsync(cause)
            throw failure.get() ?: cause
        } catch (e: java.io.IOException) {
            throw failure.get() ?: AcpClosedException(process?.exitCodeOrNull())
        }
    }

    private fun failAsync(cause: Throwable) {
        if (closed.get()) return
        Thread({ fail(cause = cause, normalClose = false) }, "acp-client-fail").apply { isDaemon = true }.start()
    }

    private fun updateSize(update: AcpUpdate): Long =
        64L +
            2L * update.sessionId.length +
            2L *
            when (update) {
                is AcpUpdate.AgentMessageChunk -> update.text.length
                is AcpUpdate.AgentThoughtChunk -> update.text.length
                is AcpUpdate.ToolCall -> update.toolCallId.length + (update.title?.length ?: 0) + (update.status?.length ?: 0)
                is AcpUpdate.ToolCallUpdate -> update.toolCallId.length + (update.status?.length ?: 0)
                is AcpUpdate.Plan -> update.entries.sumOf { it.length + 16 }
                is AcpUpdate.Other -> update.kind.length
            }

    private fun releaseUpdateBytes(update: AcpUpdate) {
        val size = updateSize(update)
        bufferedUpdateBytes.updateAndGet { (it - size).coerceAtLeast(0) }
    }

    private suspend fun sendNotification(
        method: String,
        params: JsonElement,
    ) {
        send(
            buildJsonObject {
                put("jsonrpc", "2.0")
                put("method", method)
                put("params", params)
            },
        )
    }

    private suspend fun sendResult(
        id: JsonElement,
        result: JsonElement,
    ) = send(
        buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", id)
            put("result", result)
        },
    )

    private suspend fun sendError(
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

    private fun <T> encode(
        serializer: KSerializer<T>,
        value: T,
    ): JsonElement = AcpJson.encodeToJsonElement(serializer, value)

    private fun <T> decode(
        serializer: KSerializer<T>,
        element: JsonElement,
    ): T =
        try {
            AcpJson.decodeFromJsonElement(serializer, element)
        } catch (e: kotlinx.serialization.SerializationException) {
            throw AcpProtocolException(AcpProtocolException.Kind.INVALID_RESPONSE)
        } catch (e: IllegalArgumentException) {
            throw AcpProtocolException(AcpProtocolException.Kind.INVALID_RESPONSE)
        }

    // ── reader ─────────────────────────────────────────────────────────────

    private suspend fun readLoop() {
        try {
            while (true) {
                val line = transport.readLine()
                if (line == null) {
                    val exit = process?.awaitExitCode(Duration.parse("500ms"))
                    fail(cause = AcpClosedException(exit), normalClose = false)
                    return
                }
                if (line.isBlank()) continue
                val message =
                    try {
                        AcpJson.parseToJsonElement(line).jsonObject
                    } catch (e: Exception) {
                        // Fail closed: a corrupt stream cannot be resynchronised safely.
                        fail(cause = AcpProtocolException(AcpProtocolException.Kind.MALFORMED_JSON), normalClose = false)
                        return
                    }
                try {
                    dispatch(message)
                } catch (e: IllegalArgumentException) {
                    // Valid JSON of the wrong shape (e.g. "method":{}). Fail closed with the right error class.
                    throw AcpProtocolException(AcpProtocolException.Kind.INVALID_RESPONSE)
                }
            }
        } catch (e: AcpProtocolException) {
            fail(cause = e, normalClose = false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fail(cause = AcpClosedException(process?.exitCodeOrNull()), normalClose = false)
        }
    }

    private fun dispatch(message: JsonObject) {
        val id = message["id"]
        val method = message["method"]?.jsonPrimitive?.contentOrNull
        when {
            method != null && id != null && id !is JsonNull -> handleAgentRequest(id = id, method = method, params = message["params"])
            method != null -> handleNotification(method = method, params = message["params"])
            id != null -> handleResponse(id = id, message = message)
            else -> logger.debug { "ACP: ignoring message without id and method" }
        }
    }

    private fun handleResponse(
        id: JsonElement,
        message: JsonObject,
    ) {
        val numeric = (id as? JsonPrimitive)?.longOrNull
        val entry = numeric?.let { pending[it] }
        if (entry == null) {
            logger.debug { "ACP: response with unknown id ignored" }
            return
        }
        val error = message["error"]
        if (error is JsonObject) {
            val code = error["code"]?.jsonPrimitive?.longOrNull?.toInt() ?: JSONRPC_INTERNAL
            entry.deferred.completeExceptionally(AcpRemoteException(code))
            return
        }
        val result = message["result"] ?: JsonNull
        if (entry.method == "session/new") {
            // Register the session before the caller resumes, so early agent requests are not rejected.
            (result as? JsonObject)
                ?.get("sessionId")
                ?.jsonPrimitive
                ?.contentOrNull
                ?.takeIf { it.length <= MAX_SESSION_ID_CHARS }
                ?.let { knownSessions.add(it) }
        }
        entry.deferred.complete(result)
    }

    private fun handleNotification(
        method: String,
        params: JsonElement?,
    ) {
        if (method != "session/update") {
            logger.debug { "ACP: ignoring notification ${sanitizeForLog(method)}" }
            return
        }
        val update =
            try {
                AcpJson.decodeFromJsonElement(
                    dev.kuml.ai.acp.protocol.SessionNotification
                        .serializer(),
                    params ?: return,
                )
            } catch (e: Exception) {
                logger.debug { "ACP: undecodable session/update ignored" }
                return
            }
        if (update.sessionId !in knownSessions) {
            // Fail closed: an unknown (possibly huge) sessionId must never be retained in the buffer.
            droppedUpdates.incrementAndGet()
            return
        }
        val mapped = mapUpdate(sessionId = update.sessionId, update = update.update)
        val size = updateSize(mapped)
        if (bufferedUpdateBytes.addAndGet(size) > limits.updateBufferBytes) {
            // The consumer is slow or absent: keep what is buffered and drop the newcomer.
            bufferedUpdateBytes.addAndGet(-size)
            droppedUpdates.incrementAndGet()
            return
        }
        updateChannel.trySend(mapped)
    }

    /** Agent-controlled text in log lines: bounded and without control characters (no forged lines). */
    private fun sanitizeForLog(raw: String): String = raw.take(LOG_METHOD_MAX_CHARS).filterNot { it.isISOControl() }

    private fun mapUpdate(
        sessionId: String,
        update: JsonObject,
    ): AcpUpdate {
        val kind = update["sessionUpdate"]?.jsonPrimitive?.contentOrNull ?: "unknown"

        fun rawText(): String =
            runCatching {
                update["content"]
                    ?.jsonObject
                    ?.get("text")
                    ?.jsonPrimitive
                    ?.contentOrNull
            }.getOrNull().orEmpty()

        val maxText = limits.maxUpdateTextChars
        val fullText = if (kind == "agent_message_chunk" || kind == "agent_thought_chunk") rawText() else ""
        val text = fullText.take(maxText)
        val truncated = fullText.length > maxText

        fun str(key: String): String? = runCatching { update[key]?.jsonPrimitive?.contentOrNull }.getOrNull()?.take(MAX_META_TEXT_CHARS)
        return when (kind) {
            "agent_message_chunk" -> AcpUpdate.AgentMessageChunk(sessionId = sessionId, text = text, truncated = truncated)
            "agent_thought_chunk" -> AcpUpdate.AgentThoughtChunk(sessionId = sessionId, text = text, truncated = truncated)
            "tool_call" ->
                AcpUpdate.ToolCall(
                    sessionId = sessionId,
                    toolCallId = str("toolCallId").orEmpty(),
                    title = str("title"),
                    status = str("status"),
                )
            "tool_call_update" ->
                AcpUpdate.ToolCallUpdate(sessionId = sessionId, toolCallId = str("toolCallId").orEmpty(), status = str("status"))
            "plan" ->
                AcpUpdate.Plan(
                    sessionId = sessionId,
                    entries =
                        runCatching {
                            update["entries"]?.jsonArray?.take(MAX_PLAN_ENTRIES)?.map {
                                it.jsonObject["content"]
                                    ?.jsonPrimitive
                                    ?.contentOrNull
                                    .orEmpty()
                                    .take(MAX_META_TEXT_CHARS)
                            }
                        }.getOrNull().orEmpty(),
                )
            else -> AcpUpdate.Other(sessionId = sessionId, kind = kind.take(64))
        }
    }

    // ── agent-initiated requests ───────────────────────────────────────────

    private fun handleAgentRequest(
        id: JsonElement,
        method: String,
        params: JsonElement?,
    ) {
        if (!agentRequestSlots.tryAcquire()) {
            // An agent that keeps flooding requests while all slots are busy violates the protocol: end the connection
            // instead of queueing an unbounded number of reply coroutines.
            if (busyRepliesInFlight.incrementAndGet() > MAX_PENDING_BUSY_REPLIES) {
                busyRepliesInFlight.decrementAndGet()
                throw AcpProtocolException(AcpProtocolException.Kind.INVALID_RESPONSE)
            }
            scope.launch(Dispatchers.IO) {
                try {
                    runCatching { sendError(id = id, code = APP_ERROR, message = "busy") }
                } finally {
                    busyRepliesInFlight.decrementAndGet()
                }
            }
            return
        }
        scope.launch(Dispatchers.IO) {
            try {
                val result =
                    when (method) {
                        "fs/read_text_file" -> handleReadFile(params)
                        "fs/write_text_file" -> handleWriteFile(params)
                        "session/request_permission" -> handlePermission(params)
                        else -> throw RpcError(code = JSONRPC_METHOD_NOT_FOUND, message = "method not found")
                    }
                sendResult(id = id, result = result)
            } catch (e: RpcError) {
                runCatching { sendError(id = id, code = e.code, message = e.message ?: "error") }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Never forward exception texts (they may contain paths).
                runCatching { sendError(id = id, code = JSONRPC_INTERNAL, message = "internal error") }
            } finally {
                agentRequestSlots.release()
            }
        }
    }

    private inline fun <reified T> parseParams(
        params: JsonElement?,
        serializer: KSerializer<T>,
    ): T =
        try {
            AcpJson.decodeFromJsonElement(serializer, params ?: throw RpcError(code = JSONRPC_INVALID_PARAMS, message = "invalid params"))
        } catch (e: RpcError) {
            throw e
        } catch (e: Exception) {
            throw RpcError(code = JSONRPC_INVALID_PARAMS, message = "invalid params")
        }

    private fun requireKnownSession(sessionId: String) {
        if (sessionId !in knownSessions) throw RpcError(code = JSONRPC_INVALID_PARAMS, message = "unknown session")
    }

    private fun handleReadFile(params: JsonElement?): JsonElement {
        val p = parseParams(params, ReadTextFileParams.serializer())
        requireKnownSession(p.sessionId)
        val real = guardRead(p.path)
        val size = Files.size(real)
        if (size > limits.maxReadFileBytes) throw RpcError(code = APP_ERROR, message = "file too large")
        val bytes = Files.newInputStream(real, LinkOption.NOFOLLOW_LINKS).use { it.readNBytes((limits.maxReadFileBytes + 1).toInt()) }
        if (bytes.size > limits.maxReadFileBytes) throw RpcError(code = APP_ERROR, message = "file too large")
        var content = String(bytes, Charsets.UTF_8)
        if (p.line != null || p.limit != null) {
            val lines = content.split("\n")
            val from = ((p.line ?: 1) - 1).coerceIn(0, lines.size)
            val to =
                if (p.limit != null) (from.toLong() + p.limit.coerceAtLeast(0)).coerceAtMost(lines.size.toLong()).toInt() else lines.size
            content = lines.subList(from, to).joinToString("\n")
        }
        return encode(serializer = ReadTextFileResult.serializer(), value = ReadTextFileResult(content = content))
    }

    private fun guardRead(raw: String) =
        try {
            pathGuard.resolveForRead(raw)
        } catch (e: AcpPathRejected) {
            logger.debug { "ACP: read rejected: ${e.reason}" }
            throw RpcError(code = JSONRPC_INVALID_PARAMS, message = "path rejected: ${e.reason}")
        }

    private suspend fun handleWriteFile(params: JsonElement?): JsonElement {
        val p = parseParams(params, WriteTextFileParams.serializer())
        requireKnownSession(p.sessionId)
        val target =
            try {
                pathGuard.resolveForWrite(p.path)
            } catch (e: AcpPathRejected) {
                logger.debug { "ACP: write rejected: ${e.reason}" }
                throw RpcError(code = JSONRPC_INVALID_PARAMS, message = "path rejected: ${e.reason}")
            }
        if (p.content.toByteArray(Charsets.UTF_8).size >
            limits.maxWriteContentBytes
        ) {
            throw RpcError(code = APP_ERROR, message = "content too large")
        }
        val old =
            if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                if (Files.size(target) > limits.maxReadFileBytes) throw RpcError(code = APP_ERROR, message = "file too large")
                String(Files.readAllBytes(target), Charsets.UTF_8)
            } else {
                null
            }
        val proposal =
            AcpFileWriteProposal(
                sessionId = p.sessionId,
                path = target,
                relativePath = pathGuard.root.relativize(target).toString(),
                oldContent = old,
                newContent = p.content,
            )
        val decision =
            try {
                withTimeoutOrNull(limits.writeReviewTimeout) { writeSink.propose(proposal) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
        if (decision != WriteReviewDecision.ACCEPTED) throw RpcError(code = APP_ERROR, message = "write rejected by user")
        return JsonNull
    }

    private suspend fun handlePermission(params: JsonElement?): JsonElement {
        val p = parseParams(params, RequestPermissionParams.serializer())
        requireKnownSession(p.sessionId)
        val options = p.options.map { AcpPermissionRequest.Option(optionId = it.optionId, name = it.name, kind = it.kind) }
        val title =
            runCatching {
                p.toolCall
                    ?.get("title")
                    ?.jsonPrimitive
                    ?.contentOrNull
            }.getOrNull()
        val decision =
            try {
                withTimeoutOrNull(limits.permissionTimeout) {
                    permissionHandler.decide(AcpPermissionRequest(sessionId = p.sessionId, toolTitle = title, options = options))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            } ?: AcpPermissionDecision.Deny
        return encode(
            serializer = RequestPermissionResult.serializer(),
            value = RequestPermissionResult(outcome = resolveOutcome(decision = decision, options = p.options)),
        )
    }

    private fun resolveOutcome(
        decision: AcpPermissionDecision,
        options: List<PermissionOptionDto>,
    ): PermissionOutcomeDto {
        if (decision is AcpPermissionDecision.Allow) {
            val chosen = options.firstOrNull { it.optionId == decision.optionId }
            if (chosen != null && chosen.kind.startsWith("allow_")) {
                return PermissionOutcomeDto(outcome = "selected", optionId = chosen.optionId)
            }
        }
        val reject = options.firstOrNull { it.kind == "reject_once" } ?: options.firstOrNull { it.kind == "reject_always" }
        return if (reject != null) {
            PermissionOutcomeDto(outcome = "selected", optionId = reject.optionId)
        } else {
            PermissionOutcomeDto(outcome = "cancelled")
        }
    }

    // ── shutdown ───────────────────────────────────────────────────────────

    private fun fail(
        cause: Throwable,
        normalClose: Boolean,
    ) {
        if (!closed.compareAndSet(false, true)) return
        failure.set(cause)
        pending.values.forEach { it.deferred.completeExceptionally(cause) }
        updateChannel.close(if (normalClose) null else cause)
        runCatching { process?.close(limits.shutdownGrace) }
        transport.close()
        scope.cancel()
    }

    public companion object {
        private const val MAX_SESSION_ID_CHARS = 256

        /** Starts the agent subprocess and connects to it. The caller owns the result and must [close] it. */
        public fun launch(
            config: AcpAgentConfig,
            permissionHandler: AcpPermissionHandler = DenyAllPermissionHandler,
            writeSink: AcpWriteProposalSink = RejectAllWriteSink,
            parentScope: CoroutineScope,
        ): AcpClient {
            val guard = AcpPathGuard(config.workingDirectory)
            val handle = AcpProcessHandle.start(config)
            return try {
                AcpClient(
                    input = handle.process.inputStream,
                    output = handle.process.outputStream,
                    process = handle,
                    limits = config.limits,
                    pathGuard = guard,
                    permissionHandler = permissionHandler,
                    writeSink = writeSink,
                    parentScope = parentScope,
                )
            } catch (e: Throwable) {
                handle.close(config.limits.shutdownGrace)
                throw e
            }
        }

        internal fun overStreams(
            input: InputStream,
            output: OutputStream,
            workspaceRoot: java.nio.file.Path,
            limits: AcpLimits = AcpLimits(),
            permissionHandler: AcpPermissionHandler = DenyAllPermissionHandler,
            writeSink: AcpWriteProposalSink = RejectAllWriteSink,
            parentScope: CoroutineScope,
        ): AcpClient =
            AcpClient(
                input = input,
                output = output,
                process = null,
                limits = limits,
                pathGuard = AcpPathGuard(workspaceRoot),
                permissionHandler = permissionHandler,
                writeSink = writeSink,
                parentScope = parentScope,
            )
    }
}
