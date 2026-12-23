package dev.kuml.mcp.tools

import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.mcp.McpScriptEvaluator
import dev.kuml.ui.validate.UiRules
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** ADR-0019 wave 2a — the teaching text must stay true to ADR decisions 3 and 21 and to the rule table. */
class UiAuthoringTextTest :
    FunSpec({
        val guide = UiAuthoringText.guide

        test("teaches id plus elementRef and the language tag") {
            guide shouldContain "elementRef"
            guide shouldContain "id ="
            guide shouldContain "lang"
        }

        test("teaches no concrete widgets and no handles") {
            listOf("lateinit", "TextField", "Button", "Checkbox").forEach { guide shouldNotContain it }
        }

        test("every rule id it names exists in the UiRules table") {
            val known = UiRules.all.map { it.id }.toSet()
            val named = Regex("UI-[A-Z0-9]+-\\d{3}").findAll(guide).map { it.value }.toSet()
            (named.isNotEmpty()) shouldBe true
            named.filterNot { it in known } shouldBe emptyList()
        }

        test("stays within the token budget") {
            (guide.lines().size <= 120) shouldBe true
        }

        test("its own sample script evaluates and validates") {
            val script = Regex("```kuml\\n(.*?)```", RegexOption.DOT_MATCHES_ALL).find(guide)!!.groupValues[1]
            val extracted = McpScriptEvaluator.extract(script = script, fileName = "guide.kuml.kts")
            val model = (extracted as ExtractedDiagram.Ui).model
            UiScriptValidation.validate(model).valid shouldBe true
        }
    })
