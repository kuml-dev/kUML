package dev.kuml.cli

import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.parse
import com.github.ajalt.clikt.testing.test
import dev.kuml.cli.validate.JUnitReportWriter
import dev.kuml.cli.validate.ReportFinding
import dev.kuml.cli.validate.ReportLevel
import dev.kuml.cli.validate.ReportMapping
import dev.kuml.cli.validate.ReportText
import dev.kuml.cli.validate.SarifReportWriter
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.string.shouldStartWith
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.w3c.dom.Element
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream
import java.nio.file.Files
import javax.xml.parsers.DocumentBuilderFactory

/** `kuml validate --output sarif|junit` and `--report-file` (wave I3). */
class ValidateCommandReportTest :
    FunSpec({

        val root = Files.createTempDirectory("kuml-report-").toFile()
        afterSpec { root.deleteRecursively() }
        var counter = 0

        fun freshDir(): File = File(root, "d${counter++}").apply { mkdirs() }

        fun script(
            content: String,
            name: String = "model.kuml.kts",
        ): File = File(freshDir(), name).apply { writeText(content) }

        fun fixture(path: String): String = File("src/test/resources/$path").absolutePath

        fun validate(vararg args: String) = KumlCli().test(listOf("validate") + args)

        /** The exit code `main` would return: `test()` maps a UsageError to 1. */
        fun exitCode(vararg args: String): Int =
            try {
                KumlCli().parse(listOf("validate") + args)
                0
            } catch (e: CliktError) {
                exitCodeFor(e)
            }

        fun JsonObject.obj(key: String) = getValue(key).jsonObject

        fun JsonObject.arr(key: String) = getValue(key).jsonArray.map { it.jsonObject }

        fun JsonObject.str(key: String) = getValue(key).jsonPrimitive.content

        fun assertSarif(json: String): JsonObject {
            val doc = Json.parseToJsonElement(json).jsonObject
            doc.str("version") shouldBe "2.1.0"
            doc.str("\$schema") shouldBe "https://json.schemastore.org/sarif-2.1.0.json"
            val run = doc.arr("runs").single()
            val driver = run.obj("tool").obj("driver")
            driver.str("name") shouldBe "kUML"
            val rules = driver.arr("rules").map { it.str("id") }
            rules.distinct() shouldBe rules
            run
                .arr("invocations")
                .single()
                .getValue("executionSuccessful")
                .jsonPrimitive.boolean
            for (result in run.arr("results")) {
                rules[result.getValue("ruleIndex").jsonPrimitive.int] shouldBe result.str("ruleId")
                listOf("error", "warning", "note") shouldContain result.str("level")
                result.obj("message").str("text") shouldNotBe ""
                val physical = result.arr("locations").single().obj("physicalLocation")
                val uri = physical.obj("artifactLocation").str("uri")
                (uri.startsWith("/") || ':' in uri) shouldBe false
                physical["region"]?.jsonObject?.let { region ->
                    (region.getValue("startLine").jsonPrimitive.int >= 1) shouldBe true
                    region["startColumn"]?.let { (it.jsonPrimitive.int >= 1) shouldBe true }
                }
            }
            return run
        }

        fun results(run: JsonObject) = run.arr("results")

        fun region(result: JsonObject): JsonObject? =
            result
                .arr("locations")
                .single()
                .obj("physicalLocation")["region"]
                ?.jsonObject

        fun uriOf(run: JsonObject): String =
            results(run)
                .first()
                .arr("locations")
                .single()
                .obj("physicalLocation")
                .obj("artifactLocation")
                .str("uri")

        fun Element.children(tag: String): List<Element> {
            val nodes = getElementsByTagName(tag)
            return (0 until nodes.length).map { nodes.item(it) as Element }
        }

        fun parseJUnit(xml: String): Element {
            val factory = DocumentBuilderFactory.newInstance()
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            val document = factory.newDocumentBuilder().parse(xml.trim().byteInputStream(Charsets.UTF_8))
            val suites = document.documentElement
            suites.tagName shouldBe "testsuites"
            val suite = suites.children("testsuite").single()
            for (element in listOf(suites, suite)) {
                element.getAttribute("tests").toInt() shouldBe suite.children("testcase").size
                element.getAttribute("failures").toInt() shouldBe suite.children("failure").size
                element.getAttribute("errors").toInt() shouldBe suite.children("error").size
            }
            val names = suite.children("testcase").map { it.getAttribute("name") }
            names.distinct() shouldBe names
            return suite
        }

        val violated = "violated-constraints.kuml.kts"

        test("a valid script gives a clean report in both formats and exit 0") {
            val sarif = validate(fixture("minimal.kuml.kts"), "--output", "sarif")
            sarif.statusCode shouldBe 0
            val run = assertSarif(sarif.stdout)
            results(run).size shouldBe 0
            run.str("columnKind") shouldBe "utf16CodeUnits"
            run.obj("automationDetails").str("id") shouldBe "kuml-validate/src/test/resources/minimal.kuml.kts/"

            val junit = validate(fixture("minimal.kuml.kts"), "--format", "junit")
            junit.statusCode shouldBe 0
            junit.stdout shouldStartWith "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
            val case = parseJUnit(junit.stdout).children("testcase").single()
            case.getAttribute("name") shouldBe "validate"
            case.getAttribute("file") shouldBe "src/test/resources/minimal.kuml.kts"
        }

        test("an OCL violation is KUML-OCL without region or line, exit 5") {
            val sarif = validate(fixture(violated), "-o", "sarif", "--no-check-style")
            sarif.statusCode shouldBe ExitCodes.VALIDATION_VIOLATIONS
            val result = results(assertSarif(sarif.stdout)).single()
            result.str("ruleId") shouldBe "KUML-OCL"
            result.str("level") shouldBe "error"
            result.obj("message").str("text") shouldContain "hasAttr"
            result.obj("message").str("text") shouldContain "self.attributes->size() > 0"
            result
                .obj("message")
                .str("text")
                .split("violated on")
                .size shouldBe 2
            region(result) shouldBe null

            val junit = validate(fixture(violated), "-o", "junit", "--no-check-style")
            junit.statusCode shouldBe ExitCodes.VALIDATION_VIOLATIONS
            val case = parseJUnit(junit.stdout).children("testcase").single()
            case.hasAttribute("line") shouldBe false
            case.getAttribute("name") shouldBe "[KUML-OCL] Empty"
            case.children("failure").size shouldBe 1
        }

        test("a stereotype violation is KUML-STEREOTYPE with --check-stereotypes, exit 5") {
            val path = fixture("stereotype-missing-required.kuml.kts")
            val sarif = validate(path, "-o", "sarif", "--check-stereotypes", "--no-check-style")
            sarif.statusCode shouldBe ExitCodes.VALIDATION_VIOLATIONS
            val found = results(assertSarif(sarif.stdout)).filter { it.str("ruleId") == "KUML-STEREOTYPE" }
            found.size shouldBeGreaterThan 0
            found.map { it.str("level") }.distinct() shouldBe listOf("error")

            val junit = validate(path, "-o", "junit", "--check-stereotypes", "--no-check-style")
            junit.statusCode shouldBe ExitCodes.VALIDATION_VIOLATIONS
            val names = parseJUnit(junit.stdout).children("testcase").map { it.getAttribute("name") }
            names.filter { it.startsWith("[KUML-STEREOTYPE]") }.size shouldBeGreaterThan 0
        }

        test("an unresolved stereotype keeps its KUML-PROFILE code in SARIF and JUnit, exit 5") {
            val path =
                script(
                    """
                    import dev.kuml.profile.KumlStereotypeApplication
                    import dev.kuml.uml.UmlClass

                    diagram(name = "D", type = DiagramType.CLASS) {
                        addNamedElement(
                            UmlClass(
                                id = "A",
                                name = "A",
                                appliedStereotypes =
                                    listOf(
                                        KumlStereotypeApplication(
                                            profileNamespace = "com.x.unknown",
                                            stereotypeName = "Foo",
                                            tags = emptyMap(),
                                        ),
                                    ),
                            ),
                        )
                    }
                    """.trimIndent(),
                ).absolutePath

            val sarif = validate(path, "-o", "sarif", "--check-stereotypes", "--no-check-style")
            sarif.statusCode shouldBe ExitCodes.VALIDATION_VIOLATIONS
            val result = results(assertSarif(sarif.stdout)).single()
            result.str("ruleId") shouldBe "KUML-PROFILE-E001"
            result.str("level") shouldBe "error"

            val junit = validate(path, "-o", "junit", "--check-stereotypes", "--no-check-style")
            junit.statusCode shouldBe ExitCodes.VALIDATION_VIOLATIONS
            val case = parseJUnit(junit.stdout).children("testcase").single()
            case.getAttribute("name") shouldStartWith "[KUML-PROFILE-E001]"
            case.children("failure").size shouldBe 1
        }

        test("a compile error keeps the line and column of the JSON output, exit 3") {
            val path = fixture("broken-unresolved.kuml.kts")
            val json = Json.parseToJsonElement(validate(path, "--output", "json").stdout).jsonObject
            val expected = json.obj("scriptError").arr("findings").first()

            val sarif = validate(path, "--output", "sarif")
            sarif.statusCode shouldBe ExitCodes.SCRIPT_ERROR
            val run = assertSarif(sarif.stdout)
            run
                .arr("invocations")
                .single()
                .getValue("executionSuccessful")
                .jsonPrimitive.boolean shouldBe false
            val start = region(results(run).first()).let { checkNotNull(it) }
            start.getValue("startLine") shouldBe expected.getValue("line")
            start.getValue("startColumn") shouldBe expected.getValue("column")

            val junit = validate(path, "--output", "junit")
            junit.statusCode shouldBe ExitCodes.SCRIPT_ERROR
            val suite = parseJUnit(junit.stdout)
            suite.children("error").size shouldBeGreaterThan 0
            suite.children("failure").size shouldBe 0
        }

        test("a script that throws while running never gets an invented column") {
            val file =
                script(
                    """
                    diagram(name = "Boom", type = DiagramType.CLASS) {
                        error("boom")
                    }
                    """.trimIndent(),
                )
            val json = Json.parseToJsonElement(validate(file.absolutePath, "--output", "json").stdout).jsonObject
            val expected =
                json
                    .obj("scriptError")
                    .getValue("findings")
                    .jsonArray
                    .map { it.jsonObject }
            val sarif = validate(file.absolutePath, "--output", "sarif")
            sarif.statusCode shouldBe ExitCodes.SCRIPT_ERROR
            val result = results(assertSarif(sarif.stdout)).first()
            val start = region(result)
            start?.get("startColumn") shouldBe expected.firstOrNull()?.get("column")
            start?.get("startLine") shouldBe expected.firstOrNull()?.get("line")
        }

        test("a style finding is a warning with line and column, an error with --strict") {
            val path = fixture("style/positional.kuml.kts")
            val sarif = validate(path, "-o", "sarif")
            sarif.statusCode shouldBe 0
            val warning = results(assertSarif(sarif.stdout)).single()
            warning.str("ruleId") shouldBe "POSITIONAL_ARGUMENT"
            warning.str("level") shouldBe "warning"
            val start = checkNotNull(region(warning))
            start.containsKey("startColumn") shouldBe true
            warning.arr("locations").single().containsKey("logicalLocations") shouldBe false

            val relaxed = parseJUnit(validate(path, "-o", "junit").stdout)
            relaxed.children("system-out").size shouldBe 1

            val strict = validate(path, "-o", "sarif", "--strict")
            strict.statusCode shouldBe ExitCodes.VALIDATION_VIOLATIONS
            results(assertSarif(strict.stdout)).single().str("level") shouldBe "error"
            val failed = validate(path, "-o", "junit", "--strict")
            parseJUnit(failed.stdout).children("failure").size shouldBe 1
        }

        fun assertStrictEscalation(
            path: String,
            ruleId: String,
        ) {
            val relaxed = validate(path, "-o", "sarif", "--no-check-style")
            relaxed.statusCode shouldBe 0
            val warnings = results(assertSarif(relaxed.stdout)).filter { it.str("ruleId") == ruleId }
            warnings.size shouldBeGreaterThan 0
            warnings.map { it.str("level") }.distinct() shouldBe listOf("warning")
            val strict = validate(path, "-o", "sarif", "--no-check-style", "--strict")
            strict.statusCode shouldBe ExitCodes.VALIDATION_VIOLATIONS
            results(assertSarif(strict.stdout))
                .filter { it.str("ruleId") == ruleId }
                .map { it.str("level") }
                .distinct() shouldBe listOf("error")
        }

        test("--strict escalates an expression warning") {
            assertStrictEscalation(path = fixture("validate-expressions/broken-guard.kuml.kts"), ruleId = "KUML-EXPR")
        }

        test("--strict escalates a PAR constraint type error") {
            val file =
                script(
                    """
                    import dev.kuml.sysml2.dsl.sysml2Model

                    sysml2Model(name = "M") {
                        val c = constraintDef(name = "Broken", expression = "@@@", parameters = emptyList())
                        parDiagram(name = "p") { include(c) }
                    }
                    """.trimIndent(),
                )
            assertStrictEscalation(path = file.absolutePath, ruleId = "KUML-CONSTRAINT-TYPE")
        }

        test("--strict escalates a state machine warning") {
            val file =
                script(
                    """
                    import dev.kuml.sysml2.dsl.sysml2Model

                    sysml2Model(name = "M") {
                        val a = stateDef(name = "A", isInitial = true)
                        val b = stateDef(name = "B")
                        transition(name = "", source = a, target = b, trigger = "go", showName = true)
                        stmDiagram(name = "s") {
                            include(a)
                            include(b)
                        }
                    }
                    """.trimIndent(),
                )
            assertStrictEscalation(path = file.absolutePath, ruleId = "STM130")
        }

        test("note findings carry the line and no duplicated position prefix") {
            val file =
                script(
                    """
                    sysml2Model(name = "N") {
                        val a = stateDef(name = "A", isInitial = true)
                        val b = stateDef(name = "B")
                        transition(name = "t", source = a, target = b)
                        stmDiagram(name = "S") {
                            include(a)
                            include(b)
                            comment(text = "SECRET-BODY", "Gibtsnicht", id = "n1")
                        }
                    }
                    """.trimIndent(),
                )
            val result = validate(file.absolutePath, "-o", "sarif", "--no-check-style")
            val found = results(assertSarif(result.stdout)).filter { it.str("ruleId") == "KUML-NOTE-W001" }
            found.size shouldBe 1
            found.single().obj("message").str("text").let {
                it shouldNotContain "Zeile"
                it shouldNotContain "SECRET-BODY"
                it shouldNotContain "[KUML-NOTE-W001]"
            }
        }

        test("an ERM error is KUML-ERM, listed once") {
            val result = validate(fixture("erm/broken-fk.kuml.kts"), "-o", "sarif", "--no-check-style")
            result.statusCode shouldBe ExitCodes.VALIDATION_VIOLATIONS
            val found = results(assertSarif(result.stdout))
            found.map { it.str("ruleId") }.distinct() shouldBe listOf("KUML-ERM")
            found.map { it.toString() }.distinct().size shouldBe found.size
        }

        test("UI errors are errors, hints appear with --verbose as notes") {
            val broken = validate(fixture("ui/invalid-collection.kuml.kts"), "-o", "sarif", "--no-check-style")
            broken.statusCode shouldBe ExitCodes.VALIDATION_VIOLATIONS
            results(assertSarif(broken.stdout)).map { it.str("ruleId") } shouldContain "UI-VOC-001"
            val hints = validate(fixture("ui/hints-only.kuml.kts"), "-o", "sarif", "--verbose", "--no-check-style")
            hints.statusCode shouldBe 0
            results(assertSarif(hints.stdout)).map { it.str("level") } shouldContain "note"
        }

        test("hostile names are escaped; both reports are ASCII and parse") {
            val file =
                script(
                    """
                    diagram(name = "Hostile", type = DiagramType.CLASS) {
                        classOf(name = "<>&\"' \u0001\u001B\uFFFE\uD800 \uD83D\uDE00 \u00E4\nz") {
                            constraint(name = "has", body = "self.attributes->size() > 0")
                        }
                    }
                    """.trimIndent(),
                )
            val sarif = validate(file.absolutePath, "-o", "sarif", "--no-check-style")
            sarif.statusCode shouldBe ExitCodes.VALIDATION_VIOLATIONS
            val junit = validate(file.absolutePath, "-o", "junit", "--no-check-style")
            for (document in listOf(sarif.stdout, junit.stdout)) {
                document.all { it.code <= 0x7E } shouldBe true
            }
            val message = results(assertSarif(sarif.stdout)).single().obj("message").str("text")
            val failure = parseJUnit(junit.stdout).children("failure").single()
            for (text in listOf(message, failure.getAttribute("message"))) {
                text shouldContain "<>&\"'"
                text shouldContain "\uD83D\uDE00"
                text shouldContain "\u00E4\nz"
                text shouldContain "\uFFFD"
                text.any { it == '\u0001' || it == '\u001B' || it == '\uFFFE' } shouldBe false
            }
        }

        test("a file outside the working directory is named by its file name only, percent-encoded") {
            val file = script(content = File("src/test/resources/$violated").readText(), name = "a b#c%d.kuml.kts")
            val sarif = validate(file.absolutePath, "-o", "sarif", "--no-check-style")
            uriOf(assertSarif(sarif.stdout)) shouldBe "a%20b%23c%25d.kuml.kts"
            val junit = validate(file.absolutePath, "-o", "junit", "--no-check-style")
            parseJUnit(junit.stdout).getAttribute("name") shouldBe "a b#c%d.kuml.kts"
            val home = System.getProperty("user.home")
            for (document in listOf(sarif.stdout, junit.stdout)) {
                document shouldNotContain home
                document shouldNotContain file.parentFile.name
            }
            val inside = validate(fixture(violated), "-o", "sarif")
            uriOf(assertSarif(inside.stdout)) shouldBe "src/test/resources/$violated"
            inside.stdout shouldNotContain home
        }

        test("script errors do not leak local directories") {
            val file = script("nonsense(")
            for (format in listOf("sarif", "junit")) {
                val result = validate(file.absolutePath, "-o", format)
                result.statusCode shouldBe ExitCodes.SCRIPT_ERROR
                result.stdout shouldNotContain System.getProperty("user.home")
                result.stdout shouldNotContain file.parentFile.name
            }
        }

        test("println in the script does not corrupt the document") {
            val file =
                script(
                    """
                    println("noise-from-script")
                    diagram(name = "Noisy", type = DiagramType.CLASS) {
                        classOf(name = "A")
                    }
                    """.trimIndent(),
                )
            for (format in listOf("sarif", "junit")) {
                val stdout = System.out
                val stderr = System.err
                val capturedOut = ByteArrayOutputStream()
                val capturedErr = ByteArrayOutputStream()
                val result =
                    try {
                        System.setOut(PrintStream(capturedOut))
                        System.setErr(PrintStream(capturedErr))
                        validate(file.absolutePath, "-o", format).also { System.out.print("restored") }
                    } finally {
                        System.setOut(stdout)
                        System.setErr(stderr)
                    }
                result.statusCode shouldBe 0
                capturedOut.toString() shouldBe "restored"
                capturedErr.toString() shouldContain "noise-from-script"
                if (format == "sarif") assertSarif(result.stdout) else parseJUnit(result.stdout)
            }
        }

        context("--report-file") {
            test("writes the document, keeps stdout empty, replaces an existing file and keeps exit 5") {
                val target = File(freshDir(), "report.sarif").apply { writeText("old") }
                val result = validate(fixture(violated), "-o", "sarif", "--report-file", target.absolutePath)
                result.statusCode shouldBe ExitCodes.VALIDATION_VIOLATIONS
                result.stdout shouldBe ""
                result.stderr shouldContain "Report written to ${target.absolutePath}"
                assertSarif(target.readText())
                target.parentFile.list()?.toList() shouldBe listOf("report.sarif")
            }

            test("a relative path is resolved against the working directory") {
                val dir = freshDir()
                val result =
                    ValidateCommand(
                        workingDir = dir,
                    ).test(listOf(fixture("minimal.kuml.kts"), "-o", "junit", "--report-file", "r.xml"))
                result.statusCode shouldBe 0
                result.stderr shouldContain "Report written to r.xml"
                parseJUnit(File(dir, "r.xml").readText())
            }

            val symlinksSupported =
                runCatching {
                    val probe = File(root, "symlink-probe").toPath()
                    Files.createSymbolicLink(probe, root.toPath())
                    Files.delete(probe)
                }.isSuccess

            test("a symlink target is refused (exit 4) and its destination stays").config(enabled = symlinksSupported) {
                val dir = freshDir()
                val destination = File(dir, "destination").apply { writeText("keep") }
                val link = File(dir, "link.sarif")
                Files.createSymbolicLink(link.toPath(), destination.toPath())
                val result = validate(fixture("minimal.kuml.kts"), "-o", "sarif", "--report-file", link.absolutePath)
                result.statusCode shouldBe ExitCodes.IO_ERROR
                result.stdout shouldBe ""
                destination.readText() shouldBe "keep"
            }

            test("a directory, a trailing separator or a missing parent is exit 4, also for a failing model") {
                val dir = freshDir()
                for (target in listOf(dir.absolutePath, "${dir.absolutePath}/new/", File(dir, "missing/r.xml").absolutePath)) {
                    val result = validate(fixture(violated), "-o", "junit", "--report-file", target)
                    result.statusCode shouldBe ExitCodes.IO_ERROR
                    result.stdout shouldBe ""
                }
                dir.list()?.size shouldBe 0
            }

            test("the input file or another script as target is a usage error and stays unchanged") {
                val input = script(File("src/test/resources/minimal.kuml.kts").readText())
                val other = File(input.parentFile, "other.kuml.kts").apply { writeText("other") }
                val before = input.readText()
                for (target in listOf(input, other)) {
                    exitCode(input.absolutePath, "-o", "sarif", "--report-file", target.absolutePath) shouldBe ExitCodes.USAGE
                }
                input.readText() shouldBe before
                other.readText() shouldBe "other"
            }

            test("needs a report format") {
                val target = File(freshDir(), "r.json")
                for (format in listOf("text", "json")) {
                    exitCode(fixture("minimal.kuml.kts"), "-o", format, "--report-file", target.absolutePath) shouldBe ExitCodes.USAGE
                }
                target.exists() shouldBe false
            }
        }

        test("a missing input file is exit 4 without a report") {
            val missing = File(freshDir(), "missing.kuml.kts").absolutePath
            exitCode(missing, "-o", "sarif") shouldBe ExitCodes.IO_ERROR
            validate(missing, "-o", "sarif").stdout shouldBe ""
        }

        val unreadable = script("x", name = "unreadable.kuml.kts").apply { setReadable(false) }

        test("an unreadable input file gives a report with exit 4").config(enabled = !unreadable.canRead()) {
            val sarif = validate(unreadable.absolutePath, "-o", "sarif")
            sarif.statusCode shouldBe ExitCodes.IO_ERROR
            val result = results(assertSarif(sarif.stdout)).single()
            result.str("ruleId") shouldBe "KUML-IO-E001"
            result.obj("message").str("text") shouldNotContain unreadable.parent
            val junit = validate(unreadable.absolutePath, "-o", "junit")
            parseJUnit(junit.stdout).children("error").size shouldBe 1
        }

        test("clean removes local directories, replaces forbidden characters and keeps surrogate pairs") {
            val work = File("/home/ann/project")

            fun clean(
                text: String,
                max: Int = ReportText.MAX_MESSAGE,
            ) = ReportText.clean(text = text, workingDir = work, userHome = "/home/ann", max = max)

            clean("at /home/ann/project/a.kts and /home/ann/x, not /home/anna") shouldBe "at a.kts and ~/x, not /home/anna"
            clean("a\u0007b\u202Ec\uDC00d\u009Be\tf\n") shouldBe "a\uFFFDb\uFFFDc\uFFFDd\uFFFDe\tf\n"
            clean("ab\uD83D\uDE00", max = 3) shouldBe "ab"
            ReportText.clean(text = "/a/b", workingDir = File("/"), userHome = "/") shouldBe "/a/b"
        }

        test("uri keeps only unreserved characters") {
            ReportText.uri("d ir/a:b#\u00E4~.kts") shouldBe "d%20ir/a%3Ab%23%C3%A4~.kts"
        }

        test("findings beyond the limit become one truncation finding that keeps the failure") {
            val warning =
                ReportFinding(ruleId = "W", level = ReportLevel.WARNING, severity = "warning", category = "c", message = "m")
            val error = warning.copy(ruleId = "E", level = ReportLevel.ERROR, severity = "error")
            val report =
                ReportMapping.report(
                    input = File("m.kuml.kts"),
                    workingDir = File("").absoluteFile,
                    findings = List(ReportText.MAX_FINDINGS) { warning } + error,
                    exitCode = ExitCodes.VALIDATION_VIOLATIONS,
                )
            report.findings.size shouldBe ReportText.MAX_FINDINGS
            report.findings.last().ruleId shouldBe "KUML-REPORT-TRUNCATED"
            report.findings.last().level shouldBe ReportLevel.ERROR
            assertSarif(SarifReportWriter.write(report = report, toolVersion = "1"))
            parseJUnit(JUnitReportWriter.write(report)).children("failure").size shouldBe 1
        }
    })
