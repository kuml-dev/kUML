package dev.kuml.ai.acp

/** Mapped `session/update` notifications. Unknown kinds become [Other] without raw content. */
public sealed interface AcpUpdate {
    public val sessionId: String

    public data class AgentMessageChunk(
        override val sessionId: String,
        val text: String,
        /** `true` if the agent's text was longer than the configured limit and has been cut. */
        val truncated: Boolean = false,
    ) : AcpUpdate

    public data class AgentThoughtChunk(
        override val sessionId: String,
        val text: String,
        /** `true` if the agent's text was longer than the configured limit and has been cut. */
        val truncated: Boolean = false,
    ) : AcpUpdate

    public data class ToolCall(
        override val sessionId: String,
        val toolCallId: String,
        val title: String?,
        val status: String?,
    ) : AcpUpdate

    public data class ToolCallUpdate(
        override val sessionId: String,
        val toolCallId: String,
        val status: String?,
    ) : AcpUpdate

    public data class Plan(
        override val sessionId: String,
        val entries: List<String>,
    ) : AcpUpdate

    public data class Other(
        override val sessionId: String,
        val kind: String,
    ) : AcpUpdate
}

/** Result of `initialize` (version 1 only). */
public data class AcpInitializeResult(
    val protocolVersion: Int,
    val loadSessionSupported: Boolean,
)
