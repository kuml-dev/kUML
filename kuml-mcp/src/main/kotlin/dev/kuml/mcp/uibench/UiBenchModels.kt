package dev.kuml.mcp.uibench

import kotlinx.serialization.Serializable

/** One benchmark task: a German interface description (no DSL vocabulary, no code). */
@Serializable
internal data class UiBenchTask(
    val id: String,
    val titleDe: String,
    val descriptionDe: String,
)

/** File format of `ui-bench/corpus.json`. */
@Serializable
internal data class UiBenchCorpusFile(
    val schemaVersion: Int,
    val tasks: List<UiBenchTask>,
)

/** One validator or compiler finding as the repair prompt and the report carry it. */
internal data class Finding(
    val ruleId: String,
    val message: String,
    val anchor: String,
    val isError: Boolean,
)

/** Result of checking one generated script, on the same path as `kuml.validate` (compiler as oracle). */
internal sealed interface ScriptCheck {
    /** The script did not compile or was rejected before evaluation. */
    data class CompileFailure(
        val message: String,
    ) : ScriptCheck

    /** The script compiled to a UI model that has validator errors. */
    data class ValidationFailure(
        val findings: List<Finding>,
    ) : ScriptCheck

    /** The script compiled, but not to a UI model (for example a UML diagram). Never counts as passed. */
    data class WrongDiagramKind(
        val actual: String,
    ) : ScriptCheck

    /** The checker itself failed; never counts as passed. */
    data class CheckerError(
        val exceptionClass: String,
    ) : ScriptCheck

    /** No error finding; [warnings] are allowed and counted. */
    data class Passed(
        val warnings: List<Finding>,
    ) : ScriptCheck

    val isPassed: Boolean get() = this is Passed
}

internal enum class UiBenchStatus {
    PASSED_FIRST_TRY,
    PASSED_AFTER_REPAIR,
    FAILED_COMPILE,
    FAILED_VALIDATION,
    FAILED_CHECKER,
    FAILED_LLM,
}

/** One generation round: 0 is the first generation, 1 and 2 are repairs. [prompt] is the last user message. */
internal data class UiBenchRound(
    val round: Int,
    val prompt: String,
    val response: String,
    val script: String?,
    val check: ScriptCheck?,
    val llmError: String?,
    val inputTokens: Int,
    val outputTokens: Int,
)

internal data class UiBenchOutcome(
    val taskId: String,
    val rounds: List<UiBenchRound>,
    val status: UiBenchStatus,
) {
    /** Repair round in which the script passed; null when it passed first time or never. */
    val repairRound: Int? get() = if (status == UiBenchStatus.PASSED_AFTER_REPAIR) rounds.last().round else null
}
