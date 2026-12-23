package dev.kuml.mcp.uibench

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Result of one benchmark run. The denominator is always the number of tasks: a model failure counts as a failure and
 * is never dropped from a rate. Contains no model output, only task ids, statuses, rule ids and capped messages.
 */
internal class UiBenchReport(
    val outcomes: List<UiBenchOutcome>,
    val backendId: String,
    val model: String,
    val maxRepairRounds: Int,
) {
    val taskCount: Int get() = outcomes.size

    private fun rate(count: Int): Double = if (taskCount == 0) 0.0 else count.toDouble() / taskCount

    private val firstRound: List<ScriptCheck?> get() = outcomes.map { it.rounds.firstOrNull()?.check }

    /** Share of tasks whose first script compiled (a UI model or any other diagram came out). */
    val compileRate: Double
        get() = rate(firstRound.count { it != null && it !is ScriptCheck.CompileFailure && it !is ScriptCheck.CheckerError })

    /** Share of tasks whose first script compiled and validated without errors. */
    val validRate: Double get() = rate(outcomes.count { it.status == UiBenchStatus.PASSED_FIRST_TRY })

    /** Share of tasks that passed within the allowed repair rounds. */
    val validRateAfterRepair: Double
        get() = rate(outcomes.count { it.status == UiBenchStatus.PASSED_FIRST_TRY || it.status == UiBenchStatus.PASSED_AFTER_REPAIR })

    val inputTokens: Int get() = outcomes.sumOf { o -> o.rounds.sumOf { it.inputTokens } }
    val outputTokens: Int get() = outcomes.sumOf { o -> o.rounds.sumOf { it.outputTokens } }

    val warningCount: Int
        get() = outcomes.sumOf { o -> o.rounds.sumOf { (it.check as? ScriptCheck.Passed)?.warnings?.size ?: 0 } }

    fun toJson(): String = pretty.encodeToString(JsonObject.serializer(), jsonObject())

    private fun jsonObject(): JsonObject =
        buildJsonObject {
            put("backend", backendId)
            put("model", model)
            put("maxRepairRounds", maxRepairRounds)
            put("tasks", taskCount)
            put("compileRate", compileRate)
            put("validRate", validRate)
            put("validRateAfterRepair", validRateAfterRepair)
            put("inputTokens", inputTokens)
            put("outputTokens", outputTokens)
            put("warnings", warningCount)
            put("outcomes", JsonArray(outcomes.map { outcomeJson(it) }))
        }

    private fun outcomeJson(o: UiBenchOutcome): JsonObject =
        buildJsonObject {
            put("task", o.taskId)
            put("status", o.status.name)
            put("repairRound", o.repairRound?.let { JsonPrimitive(it) } ?: JsonNull)
            put(
                "rounds",
                buildJsonArray {
                    o.rounds.forEach { r ->
                        add(
                            buildJsonObject {
                                put("round", r.round)
                                put("check", checkSummary(r))
                            },
                        )
                    }
                },
            )
        }

    private fun checkSummary(r: UiBenchRound): String =
        r.llmError?.let { "llm-error: ${it.take(200)}" }
            ?: when (val c = r.check) {
                is ScriptCheck.CompileFailure -> "compile-failure: ${c.message.take(200)}"
                is ScriptCheck.ValidationFailure ->
                    "validation-failure: " +
                        c.findings.filter { it.isError }.joinToString(",") { it.ruleId }
                is ScriptCheck.WrongDiagramKind -> "wrong-diagram-kind: ${c.actual}"
                is ScriptCheck.CheckerError -> "checker-error: ${c.exceptionClass}"
                is ScriptCheck.Passed -> "passed (${c.warnings.size} warnings)"
                null -> "none"
            }

    fun toMarkdown(): String {
        fun pct(v: Double) = "%.0f %%".format(java.util.Locale.ROOT, v * 100)
        val sb = StringBuilder()
        sb.appendLine("# UI authoring benchmark")
        sb.appendLine()
        sb.appendLine("Backend `$backendId`, model `$model`, $taskCount tasks, at most $maxRepairRounds repair rounds.")
        sb.appendLine()
        sb.appendLine("| Measure | Value |")
        sb.appendLine("|---|---|")
        sb.appendLine("| Compiles (first script) | ${pct(compileRate)} |")
        sb.appendLine("| Valid (first script) | ${pct(validRate)} |")
        sb.appendLine("| Valid after repair | ${pct(validRateAfterRepair)} |")
        sb.appendLine("| Tokens in / out | $inputTokens / $outputTokens |")
        sb.appendLine("| Warnings in passed scripts | $warningCount |")
        sb.appendLine()
        sb.appendLine("| Task | Status | Last check |")
        sb.appendLine("|---|---|---|")
        outcomes.forEach { o -> sb.appendLine("| ${o.taskId} | ${o.status} | ${checkSummary(o.rounds.last()).replace('|', '/')} |") }
        return sb.toString()
    }

    private companion object {
        val pretty = Json { prettyPrint = true }
    }
}
