package dev.kuml.cli

import com.github.ajalt.clikt.core.BadParameterValue
import com.github.ajalt.clikt.core.PrintHelpMessage
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.core.parse
import com.github.ajalt.clikt.testing.test
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.nio.file.Files

/**
 * Wave B1 — the first-use paths: `validate -o json` on script errors, one JSON document on stdout,
 * source-style findings as warnings, and the exit-code contract.
 */
class FirstUsePathsTest :
    FunSpec({
        val dir: File = Files.createTempDirectory("kuml-b1-").toFile()

        fun script(
            name: String,
            body: String,
        ): String = File(dir, name).also { it.writeText(body) }.absolutePath

        val broken = script("broken.kuml.kts", "classDiagram(name = \"x\") { foo( }\n")
        val unresolved = script("unresolved.kuml.kts", "classDiagram(name = \"x\") {\n    nonsense(name = \"Foo\")\n}\n")
        val clean = script("clean.kuml.kts", "classDiagram(name = \"Ok\") {\n    classOf(name = \"Foo\")\n}\n")
        val positional = script("positional.kuml.kts", "classDiagram(\"Ok\") {\n    classOf(\"Foo\")\n}\n")

        fun parseJson(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

        context("validate --output json on script errors") {
            for ((label, file) in listOf("syntax error" to broken, "unresolved reference" to unresolved)) {
                for (flag in listOf("--output", "--format", "-o")) {
                    test("$label with $flag json: exit 3 and exactly one JSON document with scriptError") {
                        val r = KumlCli().test(listOf("validate", file, flag, "json", "--no-check-style"))
                        r.statusCode shouldBe ExitCodes.SCRIPT_ERROR
                        val doc = parseJson(r.stdout)
                        doc["valid"]!!.jsonPrimitive.boolean shouldBe false
                        val err = doc["scriptError"]!!.jsonObject
                        err["message"]!!.jsonPrimitive.content shouldContain "KUML-SCRIPT"
                        val findings: JsonArray = err["findings"]!!.jsonArray
                        findings.shouldNotBeEmpty()
                        (findings[0].jsonObject["line"]!!.jsonPrimitive.int >= 1) shouldBe true
                        // the human-readable text stays on stderr
                        r.stderr shouldContain "Script error"
                        r.stdout shouldNotContain "Script error"
                    }
                }
            }

            test("text mode keeps the human-readable error and no JSON") {
                val r = KumlCli().test(listOf("validate", broken, "--no-check-style"))
                r.statusCode shouldBe ExitCodes.SCRIPT_ERROR
                r.stderr shouldContain "Script error"
                r.stdout shouldNotContain "scriptError"
            }

            test("a valid script has no scriptError field (schema stays backward compatible)") {
                val r = KumlCli().test(listOf("validate", clean, "-o", "json", "--no-check-style"))
                r.statusCode shouldBe 0
                r.stdout shouldNotContain "scriptError"
            }
        }

        context("stdout is one JSON document in JSON mode even when findings exist") {
            test("style warnings do not add text sections to stdout") {
                val r = KumlCli().test(listOf("validate", positional, "-o", "json"))
                r.statusCode shouldBe 0
                val doc = parseJson(r.stdout)
                doc["valid"]!!.jsonPrimitive.boolean shouldBe true
                val structural = doc["violations"]!!.jsonObject["structural"]!!.jsonArray
                structural.any { it.jsonObject["id"]!!.jsonPrimitive.content == "POSITIONAL_ARGUMENT" } shouldBe true
            }
        }

        context("source-style findings are warnings") {
            test("default: exit 0, WARN line, no ERROR") {
                val r = KumlCli().test(listOf("validate", positional))
                r.statusCode shouldBe 0
                r.stdout shouldContain "WARN  [POSITIONAL_ARGUMENT]"
                r.stdout shouldNotContain "ERROR [POSITIONAL_ARGUMENT]"
            }

            test("JSON severity is warning and valid stays true") {
                val r = KumlCli().test(listOf("validate", positional, "-o", "json"))
                val finding =
                    parseJson(r.stdout)["violations"]!!
                        .jsonObject["structural"]!!
                        .jsonArray
                        .map { it.jsonObject }
                        .first { it["id"]!!.jsonPrimitive.content == "POSITIONAL_ARGUMENT" }
                finding["severity"]!!.jsonPrimitive.content shouldBe "warning"
            }

            test("--strict restores the failing exit code") {
                KumlCli().test(listOf("validate", positional, "--strict")).statusCode shouldBe ExitCodes.VALIDATION_VIOLATIONS
            }

            test("--strict does not fail a script without style findings") {
                KumlCli().test(listOf("validate", clean, "--strict")).statusCode shouldBe 0
            }

            test("--no-check-style skips the check") {
                val r = KumlCli().test(listOf("validate", positional, "--no-check-style", "--strict"))
                r.statusCode shouldBe 0
                r.stdout shouldNotContain "POSITIONAL_ARGUMENT"
            }
        }

        context("exit code contract (exitCodeFor)") {
            test("a missing input path is an I/O error (4)") {
                val e = runCatching { KumlCli().parse(listOf("validate", File(dir, "missing.kuml.kts").absolutePath)) }.exceptionOrNull()
                (e is BadParameterValue) shouldBe true
                exitCodeFor(e as BadParameterValue) shouldBe ExitCodes.IO_ERROR
            }

            test("a directory where a file is expected is an I/O error (4)") {
                val e = runCatching { KumlCli().parse(listOf("validate", dir.absolutePath)) }.exceptionOrNull()
                exitCodeFor(e as BadParameterValue) shouldBe ExitCodes.IO_ERROR
            }

            test("unknown option and missing argument are usage errors (2)") {
                for (args in listOf(listOf("validate", "--bogus"), listOf("validate"), listOf("no-such-command"))) {
                    val e = runCatching { KumlCli().parse(args) }.exceptionOrNull()
                    (e is UsageError) shouldBe true
                    exitCodeFor(e as UsageError) shouldBe ExitCodes.USAGE
                }
            }

            test("a help page (--help or a bare command) exits 0") {
                exitCodeFor(PrintHelpMessage(null, error = false)) shouldBe 0
            }

            test("ProgramResult keeps its own status") {
                exitCodeFor(ProgramResult(ExitCodes.VALIDATION_VIOLATIONS)) shouldBe ExitCodes.VALIDATION_VIOLATIONS
            }

            test("script error is exit 3 (fmt --check 6 is covered by FmtCommandTest)") {
                KumlCli().test(listOf("validate", broken, "--no-check-style")).statusCode shouldBe 3
            }
        }

        context("docs: every exit code constant is documented in cli.adoc") {
            test("the Exit codes table lists every ExitCodes constant") {
                val root = File(requireNotNull(System.getProperty("kuml.repo.root")) { "kuml.repo.root not set" })
                val adoc = File(root, "docs/handbook/modules/tooling/pages/cli.adoc").readLines()
                val start = adoc.indexOf("== Exit codes")
                (start >= 0) shouldBe true
                val documented = mutableSetOf<Int>()
                for (line in adoc.drop(start + 1).takeWhile { !it.startsWith("== ") }) {
                    if (!line.startsWith("| ")) continue
                    val cell = line.removePrefix("| ").trim()
                    val range = Regex("""^(\d+)\s*[–-]\s*(\d+)$""").matchEntire(cell)
                    if (range != null) {
                        documented += range.groupValues[1].toInt()..range.groupValues[2].toInt()
                    } else if (Regex("""^\d+( / \d+)*$""").matches(cell)) {
                        documented += cell.split(" / ").map { it.toInt() }
                    }
                }
                val constants =
                    ExitCodes::class.java.declaredFields
                        .filter {
                            it.type == Int::class.javaPrimitiveType &&
                                java.lang.reflect.Modifier
                                    .isStatic(it.modifiers)
                        }.map { it.apply { isAccessible = true }.getInt(null) to it.name }
                constants.shouldNotBeEmpty()
                val missing = constants.filter { it.first !in documented }
                (missing.isEmpty()) shouldBe true
            }
        }
    })
