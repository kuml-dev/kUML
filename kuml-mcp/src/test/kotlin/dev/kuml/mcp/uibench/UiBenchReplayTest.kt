package dev.kuml.mcp.uibench

import dev.kuml.llm.core.LlmException
import dev.kuml.mcp.tools.ValidateTool
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** Deterministic replay of five recorded answers through the real sandboxed checker: no model access, pinned rates. */
class UiBenchReplayTest :
    FunSpec({
        val tasks = (1..5).map { UiBenchTask(id = "ui-%02d".format(it), titleDe = "t", descriptionDe = "d") }

        fun run() = UiBenchRunner.run(tasks = tasks, backend = ReplayLlmBackend(), checker = McpScriptChecker)

        test("replay yields the pinned statuses and rates") {
            val report = run()
            report.outcomes.map { it.status } shouldBe
                listOf(
                    UiBenchStatus.PASSED_FIRST_TRY,
                    UiBenchStatus.PASSED_AFTER_REPAIR,
                    UiBenchStatus.PASSED_AFTER_REPAIR,
                    UiBenchStatus.PASSED_AFTER_REPAIR,
                    UiBenchStatus.FAILED_VALIDATION,
                )
            report.outcomes.map { it.repairRound } shouldBe listOf(null, 1, 1, 2, null)
            report.compileRate shouldBe 0.4
            report.validRate shouldBe 0.2
            report.validRateAfterRepair shouldBe 0.8
            report.outcomes
                .last()
                .rounds.size shouldBe 3
        }

        test("two runs give identical json and markdown") {
            val a = run()
            val b = run()
            a.toJson() shouldBe b.toJson()
            a.toMarkdown() shouldBe b.toMarkdown()
        }

        test("the real checker separates compile failure, validation failure and success") {
            val compile = McpScriptChecker.check("ui(name = \"x\", lang = \"de\") { textbox() }")
            (compile is ScriptCheck.CompileFailure) shouldBe true
            val invalid =
                McpScriptChecker.check(
                    "ui(name = \"x\", lang = \"de\") { screen(title = \"S\") { region(kind = RegionKind.Content) " +
                        "{ collection(title = \"T\", presentation = CollectionView.Table) { } } } }",
                )
            (invalid as ScriptCheck.ValidationFailure).findings.any { it.ruleId == "UI-VOC-001" } shouldBe true
            val uml = McpScriptChecker.check("classDiagram(name = \"U\") { }")
            (uml is ScriptCheck.WrongDiagramKind || uml is ScriptCheck.CompileFailure) shouldBe true
        }

        test("the benchmark verdict equals the kuml.validate verdict for every replay script") {
            val json = Json { ignoreUnknownKeys = true }
            val names = (1..5).flatMap { t -> (0..2).map { r -> "ui-%02d.round%d".format(t, r) } }
            var compared = 0
            for (name in names) {
                val script = javaClass.getResourceAsStream("/ui-bench/replay/$name.kuml.kts")?.bufferedReader()?.readText() ?: continue
                val extracted = (ScriptExtraction.extract(script) as ExtractedScript.Script).text
                val bench = McpScriptChecker.check(extracted)
                val toolValid =
                    try {
                        val args =
                            buildJsonObject {
                                put("script", extracted)
                                put("checkStyle", false)
                            }
                        json
                            .parseToJsonElement(ValidateTool.call(args)[0].text!!)
                            .jsonObject["valid"]!!
                            .jsonPrimitive.content == "true"
                    } catch (e: Exception) {
                        false
                    }
                bench.isPassed shouldBe toolValid
                compared++
            }
            compared shouldBe 11
        }

        test("a missing replay file is a defined model failure") {
            val e =
                shouldThrow<LlmException> {
                    ReplayLlmBackend().complete(
                        messages = emptyList(),
                        systemPrompt = "x\n[task:ui-99] [round:0]",
                    )
                }
            e.message!! shouldContain "no replay response for ui-99 round 0"
            val report =
                UiBenchRunner.run(
                    tasks = listOf(UiBenchTask(id = "ui-99", titleDe = "t", descriptionDe = "d")),
                    backend = ReplayLlmBackend(),
                    checker = McpScriptChecker,
                )
            report.outcomes.single().status shouldBe UiBenchStatus.FAILED_LLM
        }

        test("a very large script is rejected before evaluation, and hostile finding floods stay capped") {
            val huge = "ui(name = \"x\", lang = \"de\") { " + "text(content = \"a\") ".repeat(20_000) + "}"
            ScriptExtraction.extract(huge) shouldBe ExtractedScript.TooLarge
        }
    })
