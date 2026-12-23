package dev.kuml.cli

import com.github.ajalt.clikt.testing.test
import dev.kuml.cli.validate.UiValidation
import dev.kuml.io.svg.ui.validate.UiRenderValidator
import dev.kuml.ui.RegionKind
import dev.kuml.ui.UiModel
import dev.kuml.ui.UiNode
import dev.kuml.ui.UiSection
import dev.kuml.ui.dsl.ui
import dev.kuml.ui.validate.DiagnosticLevel
import dev.kuml.ui.validate.UiDiagnostic
import dev.kuml.ui.validate.UiValidator
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.ints.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File

/**
 * ADR-0019 wave 1d-2 — `kuml validate` on UI wireframe models (`ui(...)`): model, layout and theme rules of
 * [UiRenderValidator], exit codes, `--verbose` for hints, JSON shape and hostile text.
 */
class ValidateCommandUiTest :
    FunSpec({

        fun fixture(name: String): String = File("src/test/resources/ui/$name.kuml.kts").absolutePath

        fun validate(
            name: String,
            vararg extra: String,
        ) = KumlCli().test(listOf("validate", fixture(name), "--no-check-style") + extra)

        val forbidden = Regex("[\\u0000-\\u0008\\u000B-\\u001F\\u007F\\u0080-\\u009F\\u061C\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069]")

        test("a clean ui model is valid and exits 0") {
            val result = validate("valid-login")
            result.statusCode shouldBe 0
            result.output shouldContain "valid"
            result.output shouldNotContain "UI validation"
        }

        test("a clean ui model reports valid:true as JSON without a structural section") {
            val result = validate("valid-login", "-o", "json")
            result.statusCode shouldBe 0
            result.output shouldContain "\"valid\": true"
            result.output shouldNotContain "\"category\": \"ui\""
        }

        test("an error rule (UI-VOC-001) exits with 5 and names rule id and path") {
            val result = validate("invalid-collection")
            result.statusCode shouldBe ExitCodes.VALIDATION_VIOLATIONS
            result.output shouldContain "UI validation"
            result.output shouldContain "ERROR [UI-VOC-001] screens[tickets]/elements[tickets.tickets]"
            result.output shouldContain "1 violation(s) found"
        }

        test("the JSON report carries id, severity, location and category ui") {
            val result = validate("invalid-collection", "-o", "json")
            result.statusCode shouldBe ExitCodes.VALIDATION_VIOLATIONS
            result.output shouldContain "\"valid\": false"
            result.output shouldContain "\"structural\""
            result.output shouldContain "\"id\": \"UI-VOC-001\""
            result.output shouldContain "\"severity\": \"error\""
            result.output shouldContain "\"location\": \"screens[tickets]/elements[tickets.tickets]\""
            result.output shouldContain "\"category\": \"ui\""
        }

        test("warnings only: shown, valid in JSON, exit 0") {
            val text = validate("warnings-only")
            text.statusCode shouldBe 0
            text.output shouldContain "WARN  [UI-VOC-011]"
            val json = validate("warnings-only", "-o", "json")
            json.statusCode shouldBe 0
            json.output shouldContain "\"valid\": true"
            json.output shouldContain "\"severity\": \"warning\""
            json.output shouldContain "\"category\": \"ui\""
        }

        test("hints appear only with --verbose and never change the exit code") {
            val quiet = validate("hints-only")
            quiet.statusCode shouldBe 0
            quiet.output shouldNotContain "HINT"
            quiet.output shouldNotContain "UI-VOC-014"
            val verbose = validate("hints-only", "--verbose")
            verbose.statusCode shouldBe 0
            verbose.output shouldContain "HINT  [UI-VOC-014]"
            // hints are no violations: they are not counted
            verbose.output shouldNotContain "violation(s) found"
            val json = validate("hints-only", "--verbose", "-o", "json")
            json.statusCode shouldBe 0
            json.output shouldContain "\"valid\": true"
            json.output shouldContain "\"severity\": \"hint\""
        }

        test("a builder error (UI-ID-005) is a script error: exit 3 with a readable message") {
            val result = validate("invalid-id")
            result.statusCode shouldBe ExitCodes.SCRIPT_ERROR
            result.output shouldContain "UI-ID-005"
            result.output shouldContain "Bad Id!"
        }

        test("hostile text in labels reaches stdout without escape, bidi controls or over-long lines") {
            val result = validate("hostile", "--verbose")
            result.statusCode shouldBe ExitCodes.VALIDATION_VIOLATIONS
            result.output shouldContain "UI validation"
            forbidden.containsMatchIn(result.output.replace("\n", "")) shouldBe false
            result.output.lines().maxOf { it.length } shouldBeLessThan 600
            val json = validate("hostile", "--verbose", "-o", "json")
            forbidden.containsMatchIn(json.output.replace("\n", "")) shouldBe false
            json.output.lines().maxOf { it.length } shouldBeLessThan 600
        }

        test("a hostile explicit id in a builder error loses line breaks, controls and bidi characters and is bounded") {
            val result = validate("hostile-id")
            result.statusCode shouldBe ExitCodes.SCRIPT_ERROR
            result.output shouldContain "UI-ID-005"
            forbidden.containsMatchIn(result.output.replace("\n", "")) shouldBe false
            result.output.lines().maxOf { it.length } shouldBeLessThan 1100
        }

        test("check() is exactly UiRenderValidator.validateAll, and contains every model rule finding of UiValidator") {
            val model = model(File(fixture("warnings-only")))
            UiValidation.check(model) shouldContainExactly UiRenderValidator.validateAll(model = model)
            // validateAll includes the model rules: none may be lost, none doubled
            val modelRules = UiValidator.validate(model)
            UiValidation.check(model).filter { it in modelRules } shouldContainExactly modelRules
        }

        test("sanitize removes controls and bidi characters, flattens line breaks and cuts") {
            UiValidation.sanitize(text = "a\u001B[31mb\u202Ec\u2066d\u2069\r\ne\nf\tg\u0085h\u007Fi") shouldBe "a[31mbcd  e f ghi"
            val cut = UiValidation.sanitize(text = "x".repeat(10_000))
            cut.length shouldBe 503
            cut.endsWith("...") shouldBe true
            UiValidation.sanitize(text = "short") shouldBe "short"
        }

        test("toViolation sanitizes rule id, message and location") {
            val v =
                UiValidation.toViolation(
                    UiDiagnostic(
                        ruleId = "UI-X\u202E",
                        level = DiagnosticLevel.Warning,
                        message = "bad\r\nlines \u001B[0m" + "y".repeat(2000),
                        screenId = "s\u202E",
                        elementId = null,
                        variant = null,
                    ),
                )
            v.severity shouldBe "warning"
            v.category shouldBe "ui"
            forbidden.containsMatchIn(v.id + v.message + v.location) shouldBe false
            v.message.length shouldBe 503
        }

        test("a hostile very deep model never crashes the validation: a result, or the UI-INTERNAL error") {
            val base =
                ui(name = "Deep", lang = "en") {
                    screen(title = "Home") {
                        region(kind = RegionKind.Content) {
                            section(title = "T") { text(content = "x") }
                        }
                    }
                }
            val region =
                base.screens
                    .single()
                    .regions
                    .single()
            val template = region.children.single() as UiSection
            var node: UiNode = template.children.single()
            repeat(20_000) { node = template.copy(id = "s$it", children = listOf(node)) }
            val deep =
                base.copy(
                    screens =
                        listOf(base.screens.single().copy(regions = listOf(region.copy(children = listOf(node))))),
                )
            val diagnostics = UiValidation.check(deep) // must return, not throw (and not overflow the stack)
            val failed = diagnostics.filter { it.ruleId == UiValidation.INTERNAL_RULE_ID }
            failed.all { it.level == DiagnosticLevel.Error && it.message.startsWith("UI validation could not complete") } shouldBe true
        }

        test("a ui script with an evaluation error never validates as clean") {
            val file = File.createTempFile("ui-broken", ".kuml.kts")
            try {
                file.writeText("ui(name = \"X\", lang = \"en\") { screen(title = \"S\") { nonsenseCall() } }")
                val result = KumlCli().test(listOf("validate", file.absolutePath, "--no-check-style"))
                result.statusCode shouldBe ExitCodes.SCRIPT_ERROR
            } finally {
                file.delete()
            }
        }
    }) {
    companion object {
        /** Evaluates a `ui(...)` script and returns its model. */
        fun model(file: File): UiModel {
            val extracted =
                dev.kuml.core.script.DiagramExtractor.extractAny(
                    returnValue =
                        (
                            dev.kuml.core.script.KumlScriptHost.eval(
                                file = file,
                            ) as kotlin.script.experimental.api.ResultWithDiagnostics.Success
                        ).value.returnValue,
                    input = file,
                )
            return (extracted as dev.kuml.core.script.ExtractedDiagram.Ui).model
        }
    }
}
