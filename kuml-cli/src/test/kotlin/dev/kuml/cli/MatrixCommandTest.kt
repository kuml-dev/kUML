package dev.kuml.cli

import com.github.ajalt.clikt.testing.test
import dev.kuml.traceability.TraceabilityMatrixBuilder
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream
import java.nio.file.Files

private val MODEL =
    """
    sysml2Model(name = "Car") {
        val speed = requirementDef(name = "Speed", reqId = "R-1", text = "Fast.")
        val car = partDef(name = "Vehicle")
        reqDiagram(name = "Req") {
            include(speed)
            satisfy(source = car, requirement = speed)
        }
    }
    """.trimIndent()

class MatrixCommandTest :
    FunSpec({
        val dir = tempdir()

        fun script(
            content: String,
            name: String = "car.kuml.kts",
        ): File = File(dir, name).apply { writeText(content) }

        fun matrix(vararg args: String) = KumlCli().test(listOf("matrix") + args)

        test("Markdown is the default") {
            val result = matrix(script(MODEL).absolutePath)
            result.statusCode shouldBe 0
            result.stdout shouldContain "# Traceability matrix: Car"
            result.stdout shouldContain "linked: PartDefinition Vehicle"
            result.stdout shouldNotContain dir.absolutePath
        }

        test("JSON carries schema, version and the SHA-256 of the file, no path") {
            val file = script(MODEL)
            val result = matrix(file.absolutePath, "-o", "json")
            result.statusCode shouldBe 0
            val json = Json.parseToJsonElement(result.stdout).jsonObject
            json["schemaVersion"]!!.jsonPrimitive.content shouldBe "1"
            json["tool"]!!.jsonObject["version"]!!.jsonPrimitive.content shouldBe KumlVersion.version
            json["input"]!!.jsonObject["sha256"]!!.jsonPrimitive.content shouldBe
                TraceabilityMatrixBuilder.sha256Hex(file.readBytes())
            json["input"]!!.jsonObject["fileName"]!!.jsonPrimitive.content shouldBe "car.kuml.kts"
            result.stdout shouldNotContain dir.absolutePath
            matrix(file.absolutePath, "--format", "json").stdout shouldBe result.stdout
        }

        test("a println in the script does not reach stdout") {
            val file = script("println(\"NOISE-FROM-SCRIPT\")\n$MODEL", name = "noisy.kuml.kts")
            val captured = ByteArrayOutputStream()
            val original = System.out
            System.setOut(PrintStream(captured))
            val result =
                try {
                    matrix(file.absolutePath, "-o", "json")
                } finally {
                    System.setOut(original)
                }
            result.statusCode shouldBe 0
            Json.parseToJsonElement(result.stdout)
            captured.toString() shouldNotContain "NOISE-FROM-SCRIPT"
        }

        test("script problems exit 3") {
            val cases =
                mapOf(
                    "uml" to "classDiagram(name = \"x\") { classOf(name = \"A\") }",
                    "compile" to "sysml2Model(",
                    "throws" to "error(\"boom\")",
                    "nodiagram" to "sysml2Model(name = \"x\") { requirementDef(name = \"A\") }",
                )
            cases.forEach { (name, content) ->
                val result = matrix(script(content, name = "$name.kuml.kts").absolutePath)
                result.statusCode shouldBe ExitCodes.SCRIPT_ERROR
                result.stdout shouldBe ""
            }
        }

        test("a second model in the script gives a warning") {
            val content = "val other = sysml2Model(name = \"o\") { bdd(name = \"b\") { } }\n$MODEL"
            val result = matrix(script(content, name = "two.kuml.kts").absolutePath)
            result.statusCode shouldBe 0
            result.stderr shouldContain "only the one the script returns is read"
        }

        test("a script that throws is reported without the diagram note") {
            val result = matrix(script("error(\"boom\")", name = "boom.kuml.kts").absolutePath)
            result.statusCode shouldBe ExitCodes.SCRIPT_ERROR
            result.stderr shouldContain "boom"
            result.stderr shouldNotContain "at least one diagram"
        }

        test("a missing input file is rejected like in validate") {
            val missing = File(dir, "missing.kuml.kts").absolutePath
            matrix(missing).statusCode shouldBe KumlCli().test(listOf("validate", missing)).statusCode
        }

        test("--report-file writes the report") {
            val target = File(dir, "matrix.md")
            val result = matrix(script(MODEL).absolutePath, "--report-file", target.absolutePath)
            result.statusCode shouldBe 0
            result.stdout shouldBe ""
            target.readText() shouldContain "# Traceability matrix: Car"
        }

        test("--report-file refuses scripts, symlinks and directories") {
            val input = script(MODEL)
            val other = script("// keep", name = "other.kuml.kts")
            val victim = File(dir, "victim.txt").apply { writeText("keep") }
            val link = File(dir, "link.md")
            Files.createSymbolicLink(link.toPath(), victim.toPath())

            matrix(input.absolutePath, "--report-file", input.absolutePath).statusCode shouldNotBe 0
            matrix(input.absolutePath, "--report-file", other.absolutePath).statusCode shouldNotBe 0
            matrix(input.absolutePath, "--report-file", link.absolutePath).statusCode shouldBe ExitCodes.IO_ERROR
            matrix(input.absolutePath, "--report-file", "${dir.absolutePath}/out/").statusCode shouldBe ExitCodes.IO_ERROR
            matrix(input.absolutePath, "--report-file", dir.absolutePath).statusCode shouldBe ExitCodes.IO_ERROR
            input.readText() shouldBe MODEL
            other.readText() shouldBe "// keep"
            victim.readText() shouldBe "keep"
        }

        test("--help names the command") {
            val result = matrix("--help")
            result.statusCode shouldBe 0
            result.stdout shouldContain "traceability"
        }
    })
