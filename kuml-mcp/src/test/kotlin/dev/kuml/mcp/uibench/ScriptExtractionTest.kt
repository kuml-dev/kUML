package dev.kuml.mcp.uibench

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class ScriptExtractionTest :
    FunSpec({
        fun text(answer: String) = (ScriptExtraction.extract(answer) as ExtractedScript.Script).text

        test("takes a kuml fenced block") { text("Here:\n```kuml\nui(a)\n```\nDone") shouldBe "ui(a)" }

        test("takes a kotlin fenced block") { text("```kotlin\nui(b)\n```") shouldBe "ui(b)" }

        test("takes an unlabelled fence") { text("```\nui(c)\n```") shouldBe "ui(c)" }

        test("uses the whole answer when there is no fence") { text("  ui(d)  ") shouldBe "ui(d)" }

        test("the first of several blocks wins") { text("```kuml\nfirst\n```\n```kuml\nsecond\n```") shouldBe "first" }

        test("blank answers are empty") {
            ScriptExtraction.extract("   \n") shouldBe ExtractedScript.Empty
            ScriptExtraction.extract("```kuml\n\n```") shouldBe ExtractedScript.Empty
        }

        test("oversized scripts are rejected before any evaluation") {
            ScriptExtraction.extract("x".repeat(ScriptExtraction.MAX_SCRIPT_CHARS + 1)) shouldBe ExtractedScript.TooLarge
            ScriptExtraction.extract("```kuml\n" + "y".repeat(200_000) + "\n```") shouldBe ExtractedScript.TooLarge
        }
    })
