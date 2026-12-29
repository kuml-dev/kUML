package dev.kuml.gradle

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import java.nio.file.Files
import kotlin.time.Duration.Companion.seconds

class KumlPluginTest :
    FunSpec({

        val sampleScript =
            """
            @file:Suppress("unused")

            classDiagram(name = "Demo") {
                classOf("Foo")
            }
            """.trimIndent()

        fun newProject(scripts: Map<String, String>): java.io.File {
            val dir = Files.createTempDirectory("kuml-gradle-").toFile()
            // settings.gradle.kts
            dir
                .resolve("settings.gradle.kts")
                .writeText("""rootProject.name = "kuml-gradle-test"""")
            // build.gradle.kts mit Plugin
            dir.resolve("build.gradle.kts").writeText(
                """
                plugins {
                    id("dev.kuml")
                }

                kuml {
                    sourceDir.set(file("kuml"))
                    outputDir.set(layout.buildDirectory.dir("kuml"))
                }
                """.trimIndent(),
            )
            val srcDir = dir.resolve("kuml").apply { mkdirs() }
            scripts.forEach { (name, body) -> srcDir.resolve(name).writeText(body) }
            return dir
        }

        test("plugin registers the four kuml tasks") {
            val project = newProject(emptyMap())
            try {
                val result =
                    GradleRunner
                        .create()
                        .withProjectDir(project)
                        .withPluginClasspath()
                        .withArguments("tasks", "--all")
                        .build()
                result.output shouldContain "kumlRender"
                result.output shouldContain "kumlGenerate"
                result.output shouldContain "kumlValidate"
                result.output shouldContain "kumlTransform"
            } finally {
                project.deleteRecursively()
            }
        }

        test("kumlRender renders *.kuml.kts to SVG under outputDir") {
            val project = newProject(mapOf("hello.kuml.kts" to sampleScript))
            try {
                val result =
                    GradleRunner
                        .create()
                        .withProjectDir(project)
                        .withPluginClasspath()
                        .withArguments("kumlRender", "--stacktrace")
                        .build()
                result.task(":kumlRender")?.outcome shouldBe TaskOutcome.SUCCESS
                val svg = project.resolve("build/kuml/hello.svg")
                svg.exists() shouldBe true
                svg.readText() shouldContain "<svg"
            } finally {
                project.deleteRecursively()
            }
        }

        test("kumlRender resolves applyProfile(namespace) for a profile on the plugin classpath") {
            val script =
                """
                diagram(name = "Profiled", type = DiagramType.CLASS) {
                    applyProfile(namespace = "dev.kuml.profiles.erm")
                    classOf(name = "Foo")
                }
                """.trimIndent()
            val project = newProject(mapOf("profiled.kuml.kts" to script))
            try {
                val result =
                    GradleRunner
                        .create()
                        .withProjectDir(project)
                        .withPluginClasspath()
                        .withArguments("kumlRender", "--stacktrace")
                        .build()
                result.task(":kumlRender")?.outcome shouldBe TaskOutcome.SUCCESS
            } finally {
                project.deleteRecursively()
            }
        }

        test("kumlRender is up-to-date on a second run with no changes") {
            val project = newProject(mapOf("hello.kuml.kts" to sampleScript))
            try {
                GradleRunner
                    .create()
                    .withProjectDir(project)
                    .withPluginClasspath()
                    .withArguments("kumlRender")
                    .build()
                val second =
                    GradleRunner
                        .create()
                        .withProjectDir(project)
                        .withPluginClasspath()
                        .withArguments("kumlRender")
                        .build()
                second.task(":kumlRender")?.outcome shouldBe TaskOutcome.UP_TO_DATE
            } finally {
                project.deleteRecursively()
            }
        }

        test("kumlValidate passes for a diagram without constraints") {
            val project = newProject(mapOf("hello.kuml.kts" to sampleScript))
            try {
                val result =
                    GradleRunner
                        .create()
                        .withProjectDir(project)
                        .withPluginClasspath()
                        .withArguments("kumlValidate")
                        .build()
                result.task(":kumlValidate")?.outcome shouldBe TaskOutcome.SUCCESS
                result.output shouldContain "no violations"
            } finally {
                project.deleteRecursively()
            }
        }

        // ── "Powered by kUML" branding — watermark default-off, opt-in via extension ──

        test("kumlRender does not render the visible watermark by default") {
            val project = newProject(mapOf("hello.kuml.kts" to sampleScript))
            try {
                GradleRunner
                    .create()
                    .withProjectDir(project)
                    .withPluginClasspath()
                    .withArguments("kumlRender", "--stacktrace")
                    .build()
                val svg = project.resolve("build/kuml/hello.svg")
                svg.readText() shouldContain "<!-- Generated by kUML v"
                svg.readText() shouldNotContain "Powered by kUML"
            } finally {
                project.deleteRecursively()
            }
        }

        test("kuml { watermark.set(true) } renders the visible 'Powered by kUML' label") {
            val dir = Files.createTempDirectory("kuml-gradle-watermark-").toFile()
            dir.resolve("settings.gradle.kts").writeText("""rootProject.name = "kuml-gradle-watermark-test"""")
            dir.resolve("build.gradle.kts").writeText(
                """
                plugins {
                    id("dev.kuml")
                }

                kuml {
                    sourceDir.set(file("kuml"))
                    outputDir.set(layout.buildDirectory.dir("kuml"))
                    watermark.set(true)
                }
                """.trimIndent(),
            )
            val srcDir = dir.resolve("kuml").apply { mkdirs() }
            srcDir.resolve("hello.kuml.kts").writeText(sampleScript)
            try {
                val result =
                    GradleRunner
                        .create()
                        .withProjectDir(dir)
                        .withPluginClasspath()
                        .withArguments("kumlRender", "--stacktrace")
                        .build()
                result.task(":kumlRender")?.outcome shouldBe TaskOutcome.SUCCESS
                val svg = dir.resolve("build/kuml/hello.svg")
                svg.readText() shouldContain "Powered by kUML"
            } finally {
                dir.deleteRecursively()
            }
        }

        test("kumlGenerate writes Kotlin files via the kotlin codegen") {
            val project = newProject(mapOf("hello.kuml.kts" to sampleScript))
            try {
                val result =
                    GradleRunner
                        .create()
                        .withProjectDir(project)
                        .withPluginClasspath()
                        .withArguments("kumlGenerate", "--stacktrace")
                        .build()
                result.task(":kumlGenerate")?.outcome shouldBe TaskOutcome.SUCCESS
                // Der Kotlin-Codegen erzeugt mindestens eine .kt-Datei für `class Foo`.
                val generated = project.resolve("build/kuml/generated")
                generated.exists() shouldBe true
                val anyKt =
                    generated.walkTopDown().any { it.isFile && it.name.endsWith(".kt") }
                anyKt shouldBe true
            } finally {
                project.deleteRecursively()
            }
        }

        val uiMulti =
            """
            ui(name = "Shop", lang = "en") {
                screen(title = "Home", id = "home") {
                    region(kind = RegionKind.Content) { action(label = "Buy", intent = ActionIntent.Primary) }
                }
                screen(title = "Cart", id = "cart") {
                    region(kind = RegionKind.Content) { action(label = "Pay", intent = ActionIntent.Primary) }
                }
            }
            """.trimIndent()

        val uiBroken =
            """
            ui(name = "Broken", lang = "en") {
                screen(title = "Tickets") {
                    region(kind = RegionKind.Content) { collection(title = "Tickets", presentation = CollectionView.Table) { } }
                }
            }
            """.trimIndent()

        test("kumlRender writes one file per UI screen").config(timeout = 240.seconds) {
            val project = newProject(mapOf("shop.kuml.kts" to uiMulti))
            try {
                val result =
                    GradleRunner
                        .create()
                        .withProjectDir(project)
                        .withPluginClasspath()
                        .withArguments("kumlRender", "--stacktrace")
                        .build()
                result.task(":kumlRender")?.outcome shouldBe TaskOutcome.SUCCESS
                project.resolve("build/kuml").list()!!.toSet() shouldBe setOf("shop.home.svg", "shop.cart.svg")
            } finally {
                project.deleteRecursively()
            }
        }

        test("kumlValidate fails for a UI model with an error and passes a clean one").config(timeout = 240.seconds) {
            val project = newProject(mapOf("broken.kuml.kts" to uiBroken))
            try {
                val result =
                    GradleRunner
                        .create()
                        .withProjectDir(project)
                        .withPluginClasspath()
                        .withArguments("kumlValidate")
                        .buildAndFail()
                result.output shouldContain "UI-VOC-001"
            } finally {
                project.deleteRecursively()
            }
            val ok = newProject(mapOf("shop.kuml.kts" to uiMulti))
            try {
                val result =
                    GradleRunner
                        .create()
                        .withProjectDir(ok)
                        .withPluginClasspath()
                        .withArguments("kumlValidate")
                        .build()
                result.task(":kumlValidate")?.outcome shouldBe TaskOutcome.SUCCESS
            } finally {
                ok.deleteRecursively()
            }
        }

        // Wave A1c: ERM and SysML 2 PNG output, with the configuration cache.
        test("kumlRender writes PNG for ERM and SysML 2 scripts with the configuration cache").config(timeout = 300.seconds) {
            val project =
                newProject(
                    mapOf(
                        "shop.kuml.kts" to
                            """
                            import dev.kuml.erm.dsl.ermModel
                            ermModel("S") {
                                entity("Customer") { id() }
                                diagram(name = "D")
                            }
                            """.trimIndent(),
                        "vehicle.kuml.kts" to
                            """
                            import dev.kuml.sysml2.dsl.sysml2Model
                            sysml2Model(name = "M") {
                                val vehicle = partDef(name = "Vehicle")
                                bdd(name = "D") { include(vehicle) }
                            }
                            """.trimIndent(),
                    ),
                )
            project.resolve("build.gradle.kts").appendText("\nkuml { format.set(\"png\") }\n")
            try {
                fun run() =
                    GradleRunner
                        .create()
                        .withProjectDir(project)
                        .withPluginClasspath()
                        .withArguments("kumlRender", "--configuration-cache", "--stacktrace")
                        .build()
                run().task(":kumlRender")?.outcome shouldBe TaskOutcome.SUCCESS
                project.resolve("build/kuml").list()!!.toSet() shouldBe setOf("shop.png", "vehicle.png")
                val magic = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte())
                listOf("shop.png", "vehicle.png").forEach { name ->
                    project
                        .resolve("build/kuml/$name")
                        .readBytes()
                        .take(4)
                        .toByteArray()
                        .contentEquals(magic) shouldBe true
                }
                run().task(":kumlRender")?.outcome shouldBe TaskOutcome.UP_TO_DATE
            } finally {
                project.deleteRecursively()
            }
        }
    })
