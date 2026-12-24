package dev.kuml.cli.dist

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import javax.xml.parsers.DocumentBuilderFactory

/**
 * UML-0058 — runs the REAL packaged CLI (the installDist lib directory or the `-all.jar`) in a child JVM with a
 * clean classpath. The ordinary CLI tests cannot catch missing distribution jars: they run on the
 * test classpath, where kuml-io-emf/kuml-io-arxml were present anyway.
 *
 * Driven by `./gradlew :kuml-cli:distributionSmokeTest` (installDist) and `:kuml-cli:shadowSmokeTest`
 * (shadowJar). Without the system properties (e.g. in an IDE) the tests are skipped.
 */
class DistributionSmokeTest :
    FunSpec({
        val libDir = System.getProperty("kuml.dist.lib")?.let(::File)
        val shadowJar = System.getProperty("kuml.dist.shadowJar")?.let(::File)
        val kind = System.getProperty("kuml.dist.kind") ?: "none"
        val javaBin = File(System.getProperty("java.home"), "bin/java").absolutePath

        data class Run(
            val exit: Int,
            val stdout: String,
            val stderr: String,
        )

        /** Clean classpath: only the distribution — never `java.class.path` of the test JVM. */
        fun classpathArgs(): List<String> =
            when {
                shadowJar != null -> listOf("-cp", shadowJar.absolutePath)
                libDir != null -> listOf("-cp", libDir.absolutePath + File.separator + "*")
                else -> error("no distribution configured")
            }

        fun runKuml(
            workDir: File,
            vararg args: String,
        ): Run {
            val cmd =
                listOf(javaBin, "-XX:TieredStopAtLevel=1", "-Xmx1g") + classpathArgs() +
                    listOf("dev.kuml.cli.MainKt") + args
            val outFile = File.createTempFile("kuml-smoke-out", ".txt", workDir)
            val errFile = File.createTempFile("kuml-smoke-err", ".txt", workDir)
            // Redirect to files: no pipe buffer can fill up, so the child never deadlocks.
            val proc =
                ProcessBuilder(cmd)
                    .directory(workDir)
                    .redirectOutput(outFile)
                    .redirectError(errFile)
                    .redirectInput(ProcessBuilder.Redirect.from(File("/dev/null").takeIf { it.exists() } ?: File("NUL")))
                    .start()
            if (!proc.waitFor(240, TimeUnit.SECONDS)) {
                proc.destroyForcibly().waitFor()
                error("kuml timed out: ${args.toList()}\nstderr: ${errFile.readText()}")
            }
            return Run(proc.exitValue(), outFile.readText(), errFile.readText())
        }

        fun parseXml(file: File) =
            DocumentBuilderFactory
                .newInstance()
                .apply {
                    setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
                    isNamespaceAware = true
                }.newDocumentBuilder()
                .parse(file)

        fun newDir(): File = Files.createTempDirectory("kuml-dist-smoke-").toFile()

        val enabled = libDir != null || shadowJar != null

        test("[$kind] export --format xmi succeeds and the XMI is well-formed") {
            if (!enabled) return@test
            val dir = newDir()
            try {
                File(dir, "m.kuml.kts").writeText(
                    """
                    import dev.kuml.core.dsl.classDiagram
                    import dev.kuml.uml.dsl.classOf

                    classDiagram(name = "SmokeModel") {
                        classOf("SmokeFoo")
                    }
                    """.trimIndent(),
                )
                val r = runKuml(dir, "export", "m.kuml.kts", "--format", "xmi", "--output", "out.xmi")
                r.stderr shouldNotContain "requires the kUML Fat-JAR"
                r.exit shouldBe 0
                val xmi = File(dir, "out.xmi")
                xmi.exists() shouldBe true
                val root = parseXml(xmi).documentElement.nodeName
                (root == "xmi:XMI" || root == "uml:Model") shouldBe true
                xmi.readText() shouldContain "SmokeFoo"

                // (d) roundtrip: XMI -> kUML script
                val imp = runKuml(dir, "import", "out.xmi", "--format", "xmi", "--output", "back.kuml.kts")
                imp.exit shouldBe 0
                File(dir, "back.kuml.kts").readText() shouldContain "SmokeFoo"
            } finally {
                dir.deleteRecursively()
            }
        }

        test("[$kind] export --format profile-uml writes a uml:Profile") {
            if (!enabled) return@test
            val dir = newDir()
            try {
                File(dir, "p.kuml.kts").writeText(
                    """
                    import dev.kuml.profile.autosar.autosarProfile
                    autosarProfile
                    """.trimIndent(),
                )
                val r = runKuml(dir, "export", "p.kuml.kts", "--format", "profile-uml", "--output", "out.profile.uml")
                r.exit shouldBe 0
                val out = File(dir, "out.profile.uml")
                out.exists() shouldBe true
                parseXml(out)
                out.readText() shouldContain "uml:Profile"
            } finally {
                dir.deleteRecursively()
            }
        }

        test("[$kind] export/import --format arxml and reverse --format arxml succeed") {
            if (!enabled) return@test
            val dir = newDir()
            try {
                File(dir, "a.kuml.kts").writeText(
                    """
                    componentDiagram("AUTOSAR Sensor Composition") {
                        val iSpeed = interfaceOf("ISpeed")
                        component("SpeedSensorSwc") {
                            provides(iSpeed)
                        }
                    }
                    """.trimIndent(),
                )
                val r = runKuml(dir, "export", "a.kuml.kts", "--format", "arxml", "--output", "out.arxml")
                r.exit shouldBe 0
                val arxml = File(dir, "out.arxml")
                parseXml(arxml).documentElement.localName shouldBe "AUTOSAR"
                arxml.readText() shouldContain "SpeedSensorSwc"

                val imp = runKuml(dir, "import", "out.arxml", "--format", "arxml", "--output", "imp.kuml.kts")
                imp.exit shouldBe 0
                File(dir, "imp.kuml.kts").exists() shouldBe true

                val arxmlDir = File(dir, "arxml-src").apply { mkdirs() }
                arxml.copyTo(File(arxmlDir, "one.arxml"))
                val rev = runKuml(dir, "reverse", arxmlDir.absolutePath, "--format", "arxml", "--output", "rev.kuml.kts")
                rev.exit shouldBe 0
                File(dir, "rev.kuml.kts").readText() shouldContain "SpeedSensorSwc"
            } finally {
                dir.deleteRecursively()
            }
        }

        // Wave B1 — first-use paths of the packaged CLI: stdout is the data channel, exit codes are the contract.
        test("[$kind] stdout carries only data: no kotlin-logging banner on validate or render") {
            if (!enabled) return@test
            val dir = newDir()
            try {
                File(dir, "ok.kuml.kts").writeText("classDiagram(name = \"Ok\") {\n    classOf(name = \"Foo\")\n}\n")
                val v = runKuml(dir, "validate", "ok.kuml.kts", "--output", "json", "--no-check-style")
                v.exit shouldBe 0
                v.stdout shouldNotContain "kotlin-logging"
                // exactly one JSON document
                Json.parseToJsonElement(v.stdout)

                val r = runKuml(dir, "render", "ok.kuml.kts", "--output", "ok.svg")
                r.exit shouldBe 0
                r.stdout shouldNotContain "kotlin-logging"
                r.stdout.trim().lines() shouldBe listOf("Wrote ok.svg")
                File(dir, "ok.svg").readText() shouldContain "<svg"
            } finally {
                dir.deleteRecursively()
            }
        }

        test("[$kind] exit codes: missing file 4, usage error 2, script error 3 (JSON on stdout), success 0") {
            if (!enabled) return@test
            val dir = newDir()
            try {
                runKuml(dir, "validate", "nonexistent.kuml.kts").exit shouldBe 4
                runKuml(dir, "validate", "--bogus").exit shouldBe 2
                runKuml(dir, "validate").exit shouldBe 2

                File(dir, "bad.kuml.kts").writeText("classDiagram(name = \"x\") { foo( }\n")
                val text = runKuml(dir, "validate", "bad.kuml.kts", "--no-check-style")
                text.exit shouldBe 3
                text.stderr shouldContain "Script error"

                val json = runKuml(dir, "validate", "bad.kuml.kts", "--output", "json", "--no-check-style")
                json.exit shouldBe 3
                val doc: JsonObject = Json.parseToJsonElement(json.stdout).jsonObject
                doc["valid"].toString() shouldBe "false"
                (doc["scriptError"] != null) shouldBe true

                File(dir, "ok.kuml.kts").writeText("classDiagram(name = \"Ok\") {\n    classOf(name = \"Foo\")\n}\n")
                runKuml(dir, "validate", "ok.kuml.kts", "--no-check-style").exit shouldBe 0
            } finally {
                dir.deleteRecursively()
            }
        }
    })
