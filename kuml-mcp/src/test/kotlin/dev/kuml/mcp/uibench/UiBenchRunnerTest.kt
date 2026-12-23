package dev.kuml.mcp.uibench

import dev.kuml.llm.core.LlmBackend
import dev.kuml.llm.core.LlmException
import dev.kuml.llm.core.LlmMessage
import dev.kuml.llm.core.LlmResponse
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** In-memory backend: answers come from a function of (task, round); counts calls and keeps every call's messages. */
private class ScriptedBackend(
    private val answer: (taskId: String, round: Int) -> String,
) : LlmBackend {
    override val id = "scripted"
    override val model = "scripted-model"
    val calls = mutableListOf<List<LlmMessage>>()

    override fun complete(
        messages: List<LlmMessage>,
        systemPrompt: String?,
    ): LlmResponse {
        calls += messages
        val m = Regex("\\[task:([a-z0-9-]+)] \\[round:(\\d)]").findAll(systemPrompt.orEmpty()).last().destructured
        return LlmResponse(content = answer(m.component1(), m.component2().toInt()), model = model, inputTokens = 10, outputTokens = 5)
    }
}

private fun tasks(n: Int) = (1..n).map { UiBenchTask(id = "ui-%02d".format(it), titleDe = "t", descriptionDe = "Beschreibung $it") }

private val failing =
    ScriptChecker { script ->
        if (script == "good") ScriptCheck.Passed(emptyList()) else ScriptCheck.CompileFailure(message = "boom $script")
    }

class UiBenchRunnerTest :
    FunSpec({
        test("first-try success needs exactly one model call") {
            val backend = ScriptedBackend { _, _ -> "good" }
            val report = UiBenchRunner.run(tasks = tasks(1), backend = backend, checker = failing)
            backend.calls.size shouldBe 1
            report.outcomes.single().status shouldBe UiBenchStatus.PASSED_FIRST_TRY
            report.validRate shouldBe 1.0
        }

        test("a repair round carries the finding and the previous script") {
            val backend = ScriptedBackend { _, round -> if (round == 0) "bad" else "good" }
            val report = UiBenchRunner.run(tasks = tasks(1), backend = backend, checker = failing)
            val outcome = report.outcomes.single()
            outcome.status shouldBe UiBenchStatus.PASSED_AFTER_REPAIR
            outcome.repairRound shouldBe 1
            val repair = backend.calls[1]
            repair.map { it.role } shouldBe listOf("user", "assistant", "user")
            repair[1].content shouldBe "bad"
            repair[2].content shouldContain "boom bad"
            report.validRate shouldBe 0.0
            report.validRateAfterRepair shouldBe 1.0
        }

        test("stops after exactly two repair rounds: three calls, no fourth") {
            val backend = ScriptedBackend { _, _ -> "bad" }
            val report = UiBenchRunner.run(tasks = tasks(1), backend = backend, checker = failing)
            backend.calls.size shouldBe 3
            report.outcomes.single().status shouldBe UiBenchStatus.FAILED_COMPILE
            report.outcomes
                .single()
                .rounds.size shouldBe 3
        }

        test("more than two repair rounds cannot be requested; zero means no repair") {
            shouldThrow<IllegalArgumentException> {
                UiBenchRunner.run(
                    tasks = tasks(1),
                    backend = ScriptedBackend { _, _ -> "bad" },
                    checker = failing,
                    maxRepairRounds = 3,
                )
            }
            val backend = ScriptedBackend { _, _ -> "bad" }
            UiBenchRunner.run(tasks = tasks(2), backend = backend, checker = failing, maxRepairRounds = 0)
            backend.calls.size shouldBe 2
        }

        test("a model failure fails that task only, the others still run, the denominator stays") {
            val backend =
                object : LlmBackend {
                    override val id = "flaky"
                    override val model = "m"

                    override fun complete(
                        messages: List<LlmMessage>,
                        systemPrompt: String?,
                    ): LlmResponse {
                        if (systemPrompt!!.contains("[task:ui-01]")) throw LlmException(message = "down")
                        return LlmResponse(content = "good", model = "m", inputTokens = 1, outputTokens = 1)
                    }
                }
            val report = UiBenchRunner.run(tasks = tasks(4), backend = backend, checker = failing)
            report.outcomes.map { it.status } shouldBe
                listOf(UiBenchStatus.FAILED_LLM) + List(3) { UiBenchStatus.PASSED_FIRST_TRY }
            report.taskCount shouldBe 4
            report.validRate shouldBe 0.75
        }

        test("a checker that throws is a failure, never a pass") {
            val report = UiBenchRunner.run(tasks = tasks(1), backend = ScriptedBackend { _, _ -> "x" }, checker = { error("kaput") })
            report.outcomes.single().status shouldBe UiBenchStatus.FAILED_CHECKER
            report.validRateAfterRepair shouldBe 0.0
        }

        test("a script of the wrong diagram kind never passes") {
            val checker = ScriptChecker { ScriptCheck.WrongDiagramKind(actual = "Uml") }
            val backend = ScriptedBackend { _, _ -> "x" }
            val report = UiBenchRunner.run(tasks = tasks(1), backend = backend, checker = checker)
            report.outcomes.single().status shouldBe UiBenchStatus.FAILED_VALIDATION
            backend.calls
                .last()
                .last()
                .content shouldContain "did not produce a UI wireframe"
        }

        test("an empty answer and an oversized answer fail without reaching the checker") {
            var checked = 0
            val checker =
                ScriptChecker {
                    checked++
                    ScriptCheck.Passed(emptyList())
                }
            UiBenchRunner.run(tasks = tasks(1), backend = ScriptedBackend { _, _ -> "   " }, checker = checker, maxRepairRounds = 0)
            UiBenchRunner.run(
                tasks = tasks(1),
                backend = ScriptedBackend { _, _ -> "x".repeat(25_000) },
                checker = checker,
                maxRepairRounds = 0,
            )
            checked shouldBe 0
        }

        test("the repair prompt caps long finding lists and removes control characters") {
            val findings = (1..100).map { Finding(ruleId = "UI-ID-003", message = "m$it\u0007", anchor = "a", isError = true) }
            val prompt = UiBenchRunner.repairPrompt(ScriptCheck.ValidationFailure(findings))
            prompt shouldContain "and 80 more"
            prompt.shouldNotContain("\u0007")
            (prompt.length <= 4_100) shouldBe true
        }

        test("the system prompt carries the guide and the replay marker") {
            val p = UiBenchRunner.systemPrompt(taskId = "ui-07", round = 2)
            p shouldContain "elementRef"
            p.lines().last() shouldBe "[task:ui-07] [round:2]"
        }
    })
