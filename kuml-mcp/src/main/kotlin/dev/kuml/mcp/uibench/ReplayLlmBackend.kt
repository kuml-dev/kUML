package dev.kuml.mcp.uibench

import dev.kuml.llm.core.LlmBackend
import dev.kuml.llm.core.LlmException
import dev.kuml.llm.core.LlmMessage
import dev.kuml.llm.core.LlmResponse

/**
 * Deterministic stand-in for a model: answers come from files named `<taskId>.round<n>.kuml.kts` under [basePath]
 * (class path), chosen by the `[task:<id>] [round:<n>]` marker the runner appends to the system prompt.
 * A missing file is an [LlmException], so the failure path is testable. Runs in CI without any model access.
 */
internal class ReplayLlmBackend(
    private val basePath: String = "/ui-bench/replay",
    override val model: String = "replay",
) : LlmBackend {
    override val id: String = "replay"

    var callCount: Int = 0
        private set

    override fun complete(
        messages: List<LlmMessage>,
        systemPrompt: String?,
    ): LlmResponse {
        callCount++
        val marker = markerRegex.findAll(systemPrompt.orEmpty()).lastOrNull()
        val (taskId, round) =
            marker?.destructured
                ?: throw LlmException(message = "replay backend needs a [task:<id>] [round:<n>] marker in the system prompt")
        val stream =
            javaClass.getResourceAsStream("$basePath/$taskId.round$round.kuml.kts")
                ?: throw LlmException(message = "no replay response for $taskId round $round")
        val text = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        return LlmResponse(content = text, model = model, inputTokens = 0, outputTokens = 0)
    }

    private companion object {
        val markerRegex = Regex("\\[task:([a-z0-9-]{1,40})] \\[round:([0-9])]")
    }
}
