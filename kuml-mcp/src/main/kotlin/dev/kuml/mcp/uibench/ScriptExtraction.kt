package dev.kuml.mcp.uibench

/** Result of pulling the script out of a model answer. */
internal sealed interface ExtractedScript {
    data class Script(
        val text: String,
    ) : ExtractedScript

    data object Empty : ExtractedScript

    data object TooLarge : ExtractedScript
}

internal object ScriptExtraction {
    /** Hard cap before any evaluation: a hostile or runaway answer never reaches the sandbox. */
    internal const val MAX_SCRIPT_CHARS: Int = 20_000

    private val fence = Regex("```(?:kuml|kotlin|kts)?[ \\t]*\\r?\\n(.*?)```", RegexOption.DOT_MATCHES_ALL)

    /** The first fenced kuml or kotlin block, otherwise the whole answer; blank answers are [ExtractedScript.Empty]. */
    internal fun extract(answer: String): ExtractedScript {
        if (answer.length > MAX_SCRIPT_CHARS * 4) return ExtractedScript.TooLarge
        val text = (fence.find(answer)?.groupValues?.get(1) ?: answer).trim()
        return when {
            text.isEmpty() -> ExtractedScript.Empty
            text.length > MAX_SCRIPT_CHARS -> ExtractedScript.TooLarge
            else -> ExtractedScript.Script(text)
        }
    }
}
