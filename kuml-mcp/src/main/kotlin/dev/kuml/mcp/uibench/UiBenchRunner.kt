package dev.kuml.mcp.uibench

import dev.kuml.llm.core.LlmBackend
import dev.kuml.llm.core.LlmMessage
import dev.kuml.mcp.tools.UiAuthoringText

/**
 * Generate, compile, validate, and at most [MAX_REPAIR_ROUNDS] repair rounds with the findings fed back
 * (compiler as oracle). Hard bounds: tasks x (1 + [MAX_REPAIR_ROUNDS]) model calls, no time-based logic.
 * Nothing is written to stdout; the caller prints the report.
 */
internal object UiBenchRunner {
    /** Hard upper limit: no caller can force a third repair round. */
    internal const val MAX_REPAIR_ROUNDS: Int = 2
    private const val MAX_FINDINGS_IN_PROMPT = 20
    private const val MAX_REPAIR_TEXT = 4_000

    private const val INSTRUCTION =
        "Answer with exactly one kUML script in a single ```kuml code block, ending with a ui(name = ..., lang = ...) { ... } " +
            "expression, and nothing else. Write the interface texts in the language of the description."

    internal fun systemPrompt(
        taskId: String,
        round: Int,
    ): String = "${UiAuthoringText.guide}\n\n$INSTRUCTION\n[task:$taskId] [round:$round]"

    internal fun run(
        tasks: List<UiBenchTask>,
        backend: LlmBackend,
        checker: ScriptChecker,
        maxRepairRounds: Int = MAX_REPAIR_ROUNDS,
        secrets: List<String> = emptyList(),
    ): UiBenchReport {
        require(maxRepairRounds in 0..MAX_REPAIR_ROUNDS) { "maxRepairRounds must be in 0..$MAX_REPAIR_ROUNDS" }
        val outcomes =
            tasks.map {
                runTask(
                    task = it,
                    backend = backend,
                    checker = checker,
                    maxRepairRounds = maxRepairRounds,
                    secrets = secrets,
                )
            }
        return UiBenchReport(outcomes = outcomes, backendId = backend.id, model = backend.model, maxRepairRounds = maxRepairRounds)
    }

    private fun runTask(
        task: UiBenchTask,
        backend: LlmBackend,
        checker: ScriptChecker,
        maxRepairRounds: Int,
        secrets: List<String>,
    ): UiBenchOutcome {
        val rounds = mutableListOf<UiBenchRound>()
        var messages = listOf(LlmMessage(role = "user", content = task.descriptionDe))
        for (round in 0..maxRepairRounds) {
            val prompt = messages.last().content
            val response =
                try {
                    backend.complete(messages = messages, systemPrompt = systemPrompt(taskId = task.id, round = round))
                } catch (e: Exception) {
                    val text = SecretRedactor.safe(text = "${e::class.simpleName}: ${e.message}", secrets = secrets)
                    rounds +=
                        UiBenchRound(
                            round = round,
                            prompt = prompt,
                            response = "",
                            script = null,
                            check = null,
                            llmError = text,
                            inputTokens = 0,
                            outputTokens = 0,
                        )
                    return UiBenchOutcome(taskId = task.id, rounds = rounds, status = UiBenchStatus.FAILED_LLM)
                }
            val extracted = ScriptExtraction.extract(response.content)
            val script = (extracted as? ExtractedScript.Script)?.text
            val check: ScriptCheck =
                when (extracted) {
                    is ExtractedScript.Script -> safeCheck(checker = checker, script = extracted.text)
                    ExtractedScript.Empty -> ScriptCheck.CompileFailure(message = "The answer contained no script.")
                    ExtractedScript.TooLarge ->
                        ScriptCheck.CompileFailure(message = "The script is larger than ${ScriptExtraction.MAX_SCRIPT_CHARS} characters.")
                }
            rounds +=
                UiBenchRound(
                    round = round,
                    prompt = prompt,
                    response = response.content,
                    script = script,
                    check = check,
                    llmError = null,
                    inputTokens = response.inputTokens,
                    outputTokens = response.outputTokens,
                )
            if (check.isPassed) {
                val status = if (round == 0) UiBenchStatus.PASSED_FIRST_TRY else UiBenchStatus.PASSED_AFTER_REPAIR
                return UiBenchOutcome(taskId = task.id, rounds = rounds, status = status)
            }
            messages =
                listOf(
                    LlmMessage(role = "user", content = task.descriptionDe),
                    LlmMessage(role = "assistant", content = script ?: "(no script)"),
                    LlmMessage(role = "user", content = repairPrompt(check)),
                )
        }
        return UiBenchOutcome(taskId = task.id, rounds = rounds, status = failureStatus(rounds.last().check))
    }

    private fun safeCheck(
        checker: ScriptChecker,
        script: String,
    ): ScriptCheck =
        try {
            checker.check(script)
        } catch (e: Exception) {
            ScriptCheck.CheckerError(exceptionClass = e::class.simpleName ?: "Exception")
        }

    private fun failureStatus(check: ScriptCheck?): UiBenchStatus =
        when (check) {
            is ScriptCheck.CompileFailure -> UiBenchStatus.FAILED_COMPILE
            is ScriptCheck.CheckerError -> UiBenchStatus.FAILED_CHECKER
            else -> UiBenchStatus.FAILED_VALIDATION
        }

    /** The text a repair round sends: findings by rule id, capped in count and length, control characters removed. */
    internal fun repairPrompt(check: ScriptCheck): String {
        val body =
            when (check) {
                is ScriptCheck.CompileFailure -> "The script did not compile: ${check.message}"
                is ScriptCheck.ValidationFailure -> {
                    val shown = check.findings.take(MAX_FINDINGS_IN_PROMPT)
                    val more = check.findings.size - shown.size
                    "The script has validation findings; fix them by rule id:\n" +
                        shown.joinToString(
                            "\n",
                        ) { "${if (it.isError) "error" else "warning"} ${it.ruleId} (${it.anchor}): ${it.message}" } +
                        if (more > 0) "\n... and $more more" else ""
                }
                is ScriptCheck.WrongDiagramKind ->
                    "The script did not produce a UI wireframe (it produced ${check.actual}). End it with ui(name = ..., lang = ...) { ... }."
                is ScriptCheck.CheckerError -> "The script could not be checked (${check.exceptionClass})."
                is ScriptCheck.Passed -> ""
            }
        return "Repair the script and answer again with one complete script.\n" +
            SecretRedactor.safe(text = body, maxChars = MAX_REPAIR_TEXT)
    }
}
