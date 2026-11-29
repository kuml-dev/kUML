package dev.kuml.ai.acp

/**
 * Exceptions of the ACP client. Messages carry only a kind, method, code or exit code. Never agent
 * arguments, environment, line contents, paths or remote error texts (they may contain secrets).
 */
public class AcpProtocolException(
    public val kind: Kind,
) : RuntimeException("ACP protocol error: $kind") {
    public enum class Kind { MALFORMED_JSON, LINE_TOO_LONG, UNSUPPORTED_VERSION, INVALID_RESPONSE }
}

public class AcpTimeoutException(
    public val method: String,
) : RuntimeException("ACP request timed out: $method")

public class AcpClosedException(
    public val exitCode: Int?,
) : RuntimeException("ACP connection closed (exit code: ${exitCode ?: "n/a"})")

public class AcpRemoteException(
    public val code: Int,
) : RuntimeException("ACP agent returned error code $code")
