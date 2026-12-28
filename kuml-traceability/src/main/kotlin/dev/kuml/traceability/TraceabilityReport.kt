package dev.kuml.traceability

import kotlinx.serialization.Serializable

/** Version of the JSON report layout. */
public const val TRACEABILITY_SCHEMA_VERSION: Int = 1

/** Traceability matrix of one SysML 2 model. */
@Serializable
public data class TraceabilityReport(
    val schemaVersion: Int,
    val tool: ToolInfo,
    val input: InputInfo,
    val model: String,
    val summary: Summary,
    val requirements: List<RequirementRow>,
    val problems: List<Problem>,
)

/** The tool that wrote the report. */
@Serializable
public data class ToolInfo(
    val name: String,
    val version: String,
)

/** What was evaluated. [fileName] is the bare file name (never a path), `null` for MCP. */
@Serializable
public data class InputInfo(
    val sha256: String,
    val fileName: String?,
)

/** Counts over [TraceabilityReport.requirements]; only [LinkState.LINKED] counts as a link. */
@Serializable
public data class Summary(
    val requirements: Int,
    val withSatisfyLink: Int,
    val withVerificationLink: Int,
    val problems: Int,
)

/** State of the satisfy / verify links of one requirement. Says nothing about test results. */
@Serializable
public enum class LinkState {
    /** At least one link source is an element of the model. */
    LINKED,

    /** There are links, but none of their sources exists in the model. */
    UNRESOLVED,

    /** No link at all. */
    NONE,
}

/** One requirement definition with everything the model says about it. */
@Serializable
public data class RequirementRow(
    val elementId: String,
    val reqId: String,
    val name: String,
    val text: String,
    val external: Boolean,
    val externalSource: String?,
    val assumption: Boolean,
    val declaredStatus: String?,
    val declaredPriority: String?,
    val source: String,
    val subject: String?,
    val subjectRef: LinkTarget?,
    val satisfaction: LinkState,
    val satisfiedBy: List<Link>,
    val verification: LinkState,
    val verifiedBy: List<Link>,
    val derivedFrom: List<Link>,
    val derives: List<Link>,
    val refinedBy: List<Link>,
    val refines: List<Link>,
    val contains: List<Link>,
    val containedIn: List<Link>,
    val copies: List<Link>,
    val copiedBy: List<Link>,
    val traces: List<Link>,
    val tracedBy: List<Link>,
    val specializes: List<LinkTarget>,
    val specializedBy: List<LinkTarget>,
)

/** A relation to [target], declared in the requirement diagrams [diagrams]. */
@Serializable
public data class Link(
    val target: LinkTarget,
    val diagrams: List<String>,
)

/** The other end of a relation; [resolved] is `false` when the id names nothing in the model. */
@Serializable
public data class LinkTarget(
    val id: String,
    val name: String?,
    val kind: String?,
    val resolved: Boolean,
)

/** Kinds of problems the matrix reports. */
@Serializable
public enum class ProblemKind {
    CONFLICTING_REQUIREMENT_TEXT,
    DUPLICATE_ELEMENT_ID,
    DANGLING_REFERENCE,
    UNEXPECTED_ENDPOINT_KIND,
}

/** A finding about the model. Problems are reported, they never fail the run. */
@Serializable
public data class Problem(
    val kind: ProblemKind,
    val message: String,
    val relation: String?,
    val elementIds: List<String>,
    val diagrams: List<String>,
)
