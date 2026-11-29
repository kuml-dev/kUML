package dev.kuml.ai.acp

import java.nio.file.Path
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** How to start an ACP agent subprocess. Never logged; [toString] is redacted on purpose. */
public data class AcpAgentConfig(
    /** argv[0] plus arguments. Started directly, never through a shell. */
    val command: List<String>,
    /** Additional environment variables for the agent. Values are never logged. */
    val environment: Map<String, String> = emptyMap(),
    /** Workspace root. Used as the agent's working directory and as the file-access sandbox. */
    val workingDirectory: Path,
    val limits: AcpLimits = AcpLimits(),
) {
    init {
        require(command.isNotEmpty()) { "command must not be empty" }
        require(command.none { it.contains('\u0000') }) { "command must not contain NUL" }
    }

    override fun toString(): String = "AcpAgentConfig(command=<${command.size} args>, env=<${environment.size} vars>)"
}

/** Resource limits and timeouts of an [AcpClient]. */
public data class AcpLimits(
    /** Upper bound for one JSON-RPC line. Larger lines abort the connection. */
    val maxLineBytes: Int = 4 * 1024 * 1024,
    val maxReadFileBytes: Long = 8L * 1024 * 1024,
    val maxWriteContentBytes: Int = 8 * 1024 * 1024,
    /** Timeout for `initialize` and `session/new`. */
    val requestTimeout: Duration = 30.seconds,
    val promptTimeout: Duration = 10.minutes,
    val permissionTimeout: Duration = 2.minutes,
    val writeReviewTimeout: Duration = 5.minutes,
    val shutdownGrace: Duration = 3.seconds,
    val updateBufferCapacity: Int = 256,
    /** Byte budget (approximate, UTF-16) of all buffered, unconsumed updates; further updates are dropped and counted. */
    val updateBufferBytes: Long = 4L * 1024 * 1024,
    /** Text of one update is cut after this many characters (the update is flagged as truncated). */
    val maxUpdateTextChars: Int = 64 * 1024,
    /** A single write to the agent's stdin must complete within this time, otherwise the connection fails. */
    val writeTimeout: Duration = 30.seconds,
    /** Maximum number of agent-initiated requests handled concurrently; further ones are refused. */
    val maxConcurrentAgentRequests: Int = 4,
) {
    init {
        require(maxLineBytes > 0) { "maxLineBytes must be positive" }
        require(maxReadFileBytes in 1..(Int.MAX_VALUE - 1).toLong()) { "maxReadFileBytes must be in 1..Int.MAX_VALUE-1" }
        require(updateBufferCapacity > 0) { "updateBufferCapacity must be positive" }
        require(updateBufferBytes > 0) { "updateBufferBytes must be positive" }
        require(maxUpdateTextChars > 0) { "maxUpdateTextChars must be positive" }
        require(maxConcurrentAgentRequests > 0) { "maxConcurrentAgentRequests must be positive" }
    }
}

/** A stdio MCP server handed to the agent in `session/new`. [toString] omits command, arguments and env. */
public data class AcpMcpServerSpec(
    val name: String,
    val command: String,
    val args: List<String> = emptyList(),
    val env: Map<String, String> = emptyMap(),
) {
    override fun toString(): String = "AcpMcpServerSpec(name=$name)"
}

/** Builds the spec for the kUML MCP server. The executable path comes from the caller (no hard-coded path). */
public fun kumlMcpServer(executable: Path): AcpMcpServerSpec = AcpMcpServerSpec(name = "kuml", command = executable.toString())
