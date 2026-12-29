package dev.kuml.cli

import com.github.ajalt.clikt.testing.CliktCommandTestResult
import com.github.ajalt.clikt.testing.test
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

/** Wave I5 - traceability findings of `kuml validate` and `--strict-traceability`. */
class ValidateCommandTraceabilityTest :
    FunSpec({
        fun validate(
            script: String,
            vararg options: String,
        ): CliktCommandTestResult {
            val f = File.createTempFile("kuml-trace-", ".kuml.kts")
            try {
                f.writeText(script)
                return KumlCli().test(listOf("validate", f.absolutePath) + options)
            } finally {
                f.delete()
            }
        }

        val bare =
            """
            sysml2Model(name = "R") {
                val a = requirementDef(name = "A", source = "x")
                val b = requirementDef(name = "B")
                val car = partDef(name = "Car")
                reqDiagram(name = "Req") {
                    include(b)
                    satisfy(source = car, requirement = a)
                }
            }
            """.trimIndent()

        val linked =
            """
            sysml2Model(name = "R") {
                val a = requirementDef(name = "A", source = "x")
                val car = partDef(name = "Car")
                val t = testCaseDef(name = "T")
                reqDiagram(name = "Req") {
                    include(a)
                    satisfy(source = car, requirement = a)
                    verify(source = t, requirement = a)
                }
            }
            """.trimIndent()

        fun conflict(first: String) =
            """
            sysml2Model(name = "R") {
                val a = requirementDef(name = "A", reqId = "R-1", text = "The system shall start.")
                val ext = externalRequirement(reqId = "R-1", source = "Doc 11", text = "The system shall stop.")
                $first
                reqDiagram(name = "Req") {
                    include(a)
                    include(ext)
                }
            }
            """.trimIndent()

        fun count(
            text: String,
            code: String,
        ): Int = Regex(Regex.escape("[$code]")).findAll(text).count()

        test("by default the findings are warnings and the exit code is 0") {
            val result = validate(bare)
            result.statusCode shouldBe 0
            result.output shouldContain "Traceability:"
            result.output shouldContain "[TRACE601] B:"
            result.output shouldContain "[TRACE602] A:"
            result.output shouldContain "[TRACE603] B:"
            result.output shouldNotContain "traceability finding(s) found"
        }

        test("JSON stays valid and carries the category") {
            val result = validate(bare, "--output", "json")
            result.statusCode shouldBe 0
            val doc = Json.parseToJsonElement(result.stdout).jsonObject
            doc.getValue("valid").jsonPrimitive.boolean shouldBe true
            val structural =
                doc
                    .getValue("violations")
                    .jsonObject
                    .getValue("structural")
                    .jsonArray
                    .map { it.jsonObject }
            structural.map { it.getValue("category").jsonPrimitive.content }.toSet() shouldBe setOf("traceability")
        }

        test("--strict does not include them, --strict-traceability fails with exit 5") {
            validate(bare, "--strict").statusCode shouldBe 0
            val result = validate(bare, "--strict-traceability")
            result.statusCode shouldBe 5
            result.output shouldContain "traceability finding(s) found (--strict-traceability mode)."
        }

        test("a fully linked model passes --strict-traceability without findings") {
            val result = validate(linked, "--strict-traceability")
            result.statusCode shouldBe 0
            result.output shouldNotContain "TRACE6"
            result.output shouldNotContain "Traceability:"
        }

        test("a block definition diagram first: findings and one 218") {
            val result = validate(conflict(first = """bdd(name = "B") { include(a) }"""))
            result.output shouldContain "[TRACE600]"
            count(result.output, "REQUC218") shouldBe 1
        }

        test("a requirement diagram first: 218 is listed once") {
            count(validate(conflict(first = "")).output, "REQUC218") shouldBe 1
        }

        fun copyConflict(copyFirst: Boolean): String {
            val plain = """reqDiagram(name = "plain") { include(a); include(b) }"""
            val copying = """reqDiagram(name = "copying") { copy(source = a, target = b) }"""
            val diagrams = if (copyFirst) listOf(copying, plain) else listOf(plain, copying)
            return """
                sysml2Model(name = "R") {
                    val a = requirementDef(name = "A", reqId = "R1", text = "one", source = "s")
                    val b = requirementDef(name = "B", reqId = "R1", text = "two", source = "s")
                    ${diagrams[0]}
                    ${diagrams[1]}
                }
                """.trimIndent()
        }

        test("a copy with a different text in the second diagram does not hide the conflict") {
            val output = validate(copyConflict(copyFirst = false), "--strict-traceability").output
            count(output, "REQUC218") shouldBe 1
            count(output, "REQUC202") shouldBe 0
        }

        test("a copy in the first diagram is reported as REQUC202 only") {
            val output = validate(copyConflict(copyFirst = true)).output
            count(output, "REQUC202") shouldBe 1
            count(output, "REQUC218") shouldBe 0
        }

        test("a dangling subjectRef is reported as REQUC203 only, strict exits 5") {
            val script =
                """
                sysml2Model(name = "R") {
                    val a = requirementDef(name = "A", source = "x", subjectRef = "Nope")
                    val car = partDef(name = "Car")
                    val t = testCaseDef(name = "T")
                    reqDiagram(name = "Req") {
                        include(a)
                        satisfy(source = car, requirement = a)
                        verify(source = t, requirement = a)
                    }
                }
                """.trimIndent()
            val result = validate(script, "--strict-traceability")
            result.output shouldContain "REQUC203"
            result.output shouldNotContain "TRACE604"
            result.statusCode shouldBe 5
        }

        test("a dangling copy is reported as REQUC201 only") {
            val script =
                """
                sysml2Model(name = "R") {
                    val a = requirementDef(name = "A", source = "x")
                    reqDiagram(name = "Req") {
                        include(a)
                        copyById(sourceRequirementId = a.id, targetRequirementId = "Nope")
                    }
                }
                """.trimIndent()
            val result = validate(script)
            result.output shouldContain "REQUC201"
            result.output shouldNotContain "TRACE604"
        }

        test("--no-check-structure keeps the findings") {
            validate(bare, "--no-check-structure").output shouldContain "TRACE601"
        }

        test("SARIF carries the rule title and the level follows the strict flag") {
            fun sarif(vararg options: String) =
                Json
                    .parseToJsonElement(validate(bare, "--output", "sarif", *options).stdout)
                    .jsonObject
                    .getValue("runs")
                    .jsonArray
                    .single()
                    .jsonObject

            for ((options, level) in listOf(emptyArray<String>() to "warning", arrayOf("--strict-traceability") to "error")) {
                val run = sarif(*options)
                val rule =
                    run
                        .getValue("tool")
                        .jsonObject
                        .getValue("driver")
                        .jsonObject
                        .getValue("rules")
                        .jsonArray
                        .map { it.jsonObject }
                        .single { it.getValue("id").jsonPrimitive.content == "TRACE601" }
                rule
                    .getValue("shortDescription")
                    .jsonObject
                    .getValue("text")
                    .jsonPrimitive.content shouldBe "Requirement without satisfy link"
                rule
                    .getValue("defaultConfiguration")
                    .jsonObject
                    .getValue("level")
                    .jsonPrimitive.content shouldBe "warning"
                run
                    .getValue("results")
                    .jsonArray
                    .map { it.jsonObject }
                    .filter { it.getValue("ruleId").jsonPrimitive.content == "TRACE601" }
                    .map { it.getValue("level").jsonPrimitive.content } shouldBe listOf(level)
            }
        }

        test("JUnit shows system-out by default and a failure with --strict-traceability") {
            val lax = validate(bare, "--output", "junit").stdout
            lax shouldContain "<system-out>WARNING: "
            lax shouldNotContain "<failure"
            val strict = validate(bare, "--output", "junit", "--strict-traceability")
            strict.statusCode shouldBe 5
            strict.stdout shouldContain "<failure type=\"TRACE601\""
        }
    })
