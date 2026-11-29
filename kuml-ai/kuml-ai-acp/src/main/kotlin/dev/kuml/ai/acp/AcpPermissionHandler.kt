package dev.kuml.ai.acp

public data class AcpPermissionRequest(
    val sessionId: String,
    val toolTitle: String?,
    val options: List<Option>,
) {
    public data class Option(
        val optionId: String,
        val name: String,
        val kind: String,
    )
}

public sealed interface AcpPermissionDecision {
    public data class Allow(
        val optionId: String,
    ) : AcpPermissionDecision

    public data object Deny : AcpPermissionDecision
}

public fun interface AcpPermissionHandler {
    public suspend fun decide(request: AcpPermissionRequest): AcpPermissionDecision
}

/** Default: deny everything. */
public object DenyAllPermissionHandler : AcpPermissionHandler {
    override suspend fun decide(request: AcpPermissionRequest): AcpPermissionDecision = AcpPermissionDecision.Deny
}
