package dev.kuml.ai.acp

import java.nio.file.Path

/** A file write requested by the agent. The ACP client never writes; it only proposes. */
public data class AcpFileWriteProposal(
    val sessionId: String,
    /** Canonicalised, below the workspace root. */
    val path: Path,
    val relativePath: String,
    /** `null` means the file does not exist yet. */
    val oldContent: String?,
    val newContent: String,
)

public enum class WriteReviewDecision { ACCEPTED, REJECTED }

public fun interface AcpWriteProposalSink {
    /** Shows the proposal for review and applies it itself on ACCEPTED. The ACP client never writes. */
    public suspend fun propose(proposal: AcpFileWriteProposal): WriteReviewDecision
}

public object RejectAllWriteSink : AcpWriteProposalSink {
    override suspend fun propose(proposal: AcpFileWriteProposal): WriteReviewDecision = WriteReviewDecision.REJECTED
}
